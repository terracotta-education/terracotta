package edu.iu.terracotta.service.caliper.impl;

import edu.iu.terracotta.connectors.caliper.dao.model.Envelope;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.Attempt;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.CourseSection;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.LtiSession;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.MediaLocation;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.Membership;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.Person;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.Result;
import edu.iu.terracotta.connectors.caliper.dao.model.entities.SoftwareApplication;
import edu.iu.terracotta.connectors.caliper.dao.model.enums.Action;
import edu.iu.terracotta.connectors.caliper.dao.model.enums.EntityType;
import edu.iu.terracotta.connectors.caliper.dao.model.enums.EventType;
import edu.iu.terracotta.connectors.caliper.dao.model.enums.Role;
import edu.iu.terracotta.connectors.caliper.dao.model.enums.Status;
import edu.iu.terracotta.connectors.caliper.dao.model.events.AssessmentEvent;
import edu.iu.terracotta.connectors.caliper.dao.model.events.CaliperEvent;
import edu.iu.terracotta.connectors.caliper.dao.model.events.MediaEvent;
import edu.iu.terracotta.connectors.caliper.dao.model.events.ToolUseEvent;
import edu.iu.terracotta.connectors.caliper.dao.model.events.ViewEvent;
import edu.iu.terracotta.connectors.caliper.service.CaliperJsonSerializer;
import edu.iu.terracotta.connectors.caliper.service.CaliperSensor;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiMembershipEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.entity.SubmissionComment;
import edu.iu.terracotta.dao.entity.events.Event;
import edu.iu.terracotta.dao.model.dto.media.MediaEventDto;
import edu.iu.terracotta.dao.model.dto.media.MediaLocationDto;
import edu.iu.terracotta.dao.model.dto.media.MediaObjectDto;
import edu.iu.terracotta.dao.model.enums.integrations.IntegrationLaunchParameter;
import edu.iu.terracotta.dao.repository.EventRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.service.app.AssessmentSubmissionService;
import edu.iu.terracotta.service.caliper.CaliperService;
import edu.iu.terracotta.utils.CaliperUtils;
import edu.iu.terracotta.utils.LtiStrings;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("PMD.GuardLogStatement")
public class CaliperServiceImpl implements CaliperService {

    public static final String DATA_VERSION = "http://purl.imsglobal.org/ctx/caliper/v1p2";

    private final EventRepository eventRepository;
    private final ExposureGroupConditionRepository exposureGroupConditionRepository;
    private final SubmissionRepository submissionRepository;
    private final AssessmentSubmissionService assessmentSubmissionService;

    @Value("${caliper.sensor-id:1}") private String sensorId;
    @Value("${caliper.api-key:1}") private String apiKey;
    @Value("${caliper.connection-timeout:10000}") private int connectionTimeout;
    @Value("${caliper.content-type:application/json}") private String contentType;
    @Value("${caliper.host:nohost}") private String host;
    @Value("${caliper.socket-timeout:10000}") private int socketTimeOut;
    @Value("${caliper.send:false}") private boolean caliperSend;
    @Value("${caliper.store-db:false}") private boolean caliperDB;
    @Value("${application.name}") private String applicationName;
    @Value("${application.url}") private String applicationUrl;
    @Value("${caliper.pool-size:4}") private int caliperPoolSize = 4;
    @Value("${caliper.queue-capacity:1000}") private int caliperQueueCapacity = 1000;

    private volatile ThreadPoolTaskExecutor caliperExecutor;

    private SoftwareApplication softwareApplication;
    private CaliperSensor defaultSensor;

    @PostConstruct
    public void init() {
        softwareApplication = prepareSoftwareApplication();

        if (!caliperSend) {
            return;
        }

        defaultSensor = CaliperSensor.builder()
            .id(sensorId)
            .apiKey(apiKey)
            .connectionTimeout(connectionTimeout)
            .contentType(contentType)
            .host(host)
            .socketTimeout(socketTimeOut)
            .build();
    }

    @Override
    public void send(Envelope envelope, PlatformDeployment platformDeployment) {
        caliperExecutor().execute(() -> {
            try {
                CaliperSensor sensor = getSensor(platformDeployment);

                if (sensor == null) {
                    log.error("No sensor configured for deployment ID: '{}'", platformDeployment.getKeyId());
                    return;
                }

                sensor.send(envelope);
            } catch (InterruptedException e) {
                log.error("Interrupted sending event data to caliper: '{}' for deployment ID: '{}'", platformDeployment.getCaliperHost(), platformDeployment.getKeyId());
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.error("Failed to send event data to caliper: '{}' for deployment ID: '{}' with error: '{}'", platformDeployment.getCaliperHost(), platformDeployment.getKeyId(), e.getMessage());
            }
        });
    }

    /**
     * Events are sent on a small pool of their own instead of a new thread each: media events come
     * every time a student plays, pauses or seeks, so a busy class could start hundreds of threads.
     * It's separate from the app's taskExecutor so a burst of events can't hold up grade syncs or
     * exports. When its queue is full, an event is dropped with a warning rather than blocking or
     * failing the request that raised it.
     */
    private ThreadPoolTaskExecutor caliperExecutor() {
        ThreadPoolTaskExecutor executor = caliperExecutor;

        if (executor != null) {
            return executor;
        }

        synchronized (this) {
            if (caliperExecutor == null) {
                ThreadPoolTaskExecutor created = new ThreadPoolTaskExecutor();
                created.setThreadNamePrefix("terracotta-caliper-");
                created.setCorePoolSize(caliperPoolSize);
                created.setMaxPoolSize(caliperPoolSize);
                created.setQueueCapacity(caliperQueueCapacity);
                created.setRejectedExecutionHandler((runnable, pool) -> log.warn("Dropped a Caliper event: [{}] are already waiting to be sent", pool.getQueue().size()));
                created.setWaitForTasksToCompleteOnShutdown(true);
                created.setAwaitTerminationSeconds(30);
                created.initialize();
                caliperExecutor = created;
            }

            return caliperExecutor;
        }
    }

    @PreDestroy
    void shutdownCaliperExecutor() {
        if (caliperExecutor != null) {
            caliperExecutor.shutdown();
        }
    }

    @Override
    public void sendAssignmentStarted(Submission submission, SecuredInfo securedInfo) {
        LtiSession ltiSession = prepareLtiSession(securedInfo, submission.getParticipant().getLtiMembershipEntity());
        Person actor = prepareActor(submission.getParticipant(), securedInfo.getLmsUserGlobalId());
        CourseSection group = prepareGroup(submission.getParticipant().getLtiMembershipEntity(), securedInfo);
        edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment assessment = prepareAssessment(submission, securedInfo);
        Attempt attempt = prepareAttempt(submission, actor, assessment, securedInfo);
        String uuid = "urn:uuid:" + UUID.randomUUID();

        Map<String, Object> extenstions = getTerracottaInternalIDs(submission,submission.getParticipant());
        assessment.getExtensions().putAll(extenstions);

        AssessmentEvent assessmentEvent = AssessmentEvent.builder()
            .id(uuid)
            .actor(actor)
            .action(Action.STARTED)
            .edApp(softwareApplication)
            .context(DATA_VERSION)
            .eventTime(Instant.now())
            .membership(prepareMembership(submission.getParticipant(), securedInfo))
            .object(assessment)
            .referrer(prepareReferrer(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()))
            .federatedSession(ltiSession)
            .generated(attempt)
            .group(group)
            .build();
        Envelope envelope = null;

        if (sendEnabled(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment())) {
            envelope = new Envelope(getSensor(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()).getId(), Instant.now(), DATA_VERSION, List.of(assessmentEvent));
            send(envelope, submission.getParticipant().getLtiUserEntity().getPlatformDeployment());
        }

        if (!caliperDB) {
            return;
        }

        Event event = new Event();
        event.setCaliperId(uuid);
        event.setEventTime(Timestamp.from(Instant.now()));
        event.setActorId(actor.getId());
        event.setActorType(actor.getType().value());
        event.setPlatform_deployment(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setType(EventType.ASSESSMENT.value());
        event.setProfile("AssessmentProfile");
        event.setAction(Action.STARTED.value());
        event.setGroup(group.getId());
        event.setObjectId(assessment.getId());
        event.setObjectType(EntityType.ASSESSMENT.value());
        event.setReferrerId(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setReferredType(EntityType.SOFTWARE_APPLICATION.value());
        event.setGeneratedId(attempt.getId());
        event.setGeneratedType(EntityType.ATTEMPT.value());
        event.setMembershipId(submission.getParticipant().getLtiMembershipEntity().getUser().getUserKey());
        event.setMembershipRoles(roleToString(submission.getParticipant().getLtiMembershipEntity().getRole()));
        event.setFederatedSession(ltiSession.getId());
        event.setLtiContextId(submission.getParticipant().getLtiMembershipEntity().getContext().getContextKey());
        event.setParticipant(submission.getParticipant());
        populateJSONColumn(event, envelope, assessmentEvent);
        saveEvent(event);
    }

    @Override
    public void sendAssignmentSubmitted(Submission submission, SecuredInfo securedInfo) {
        Person actor = prepareActor(submission.getParticipant(), securedInfo.getLmsUserGlobalId());
        LtiSession ltiSession = prepareLtiSession(securedInfo, submission.getParticipant().getLtiMembershipEntity());
        CourseSection group = prepareGroup(submission.getParticipant().getLtiMembershipEntity(), securedInfo);
        edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment assessment = prepareAssessment(submission, securedInfo);
        Attempt attempt = prepareAttempt(submission, actor, assessment, securedInfo);
        String uuid = "urn:uuid:" + UUID.randomUUID();
        Map<String, Object> extensions = getTerracottaInternalIDs(submission, submission.getParticipant());

        assessment.getExtensions().putAll(extensions);

        AssessmentEvent assessmentEvent = AssessmentEvent.builder()
            .id(uuid)
            .actor(actor)
            .action(Action.SUBMITTED)
            .edApp(softwareApplication)
            .context(DATA_VERSION)
            .eventTime(Instant.now())
            .membership(prepareMembership(submission.getParticipant(), securedInfo))
            .object(assessment)
            .referrer(prepareReferrer(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()))
            .federatedSession(ltiSession)
            .generated(attempt)
            .group(group)
            .build();
        Envelope envelope = null;

        if (sendEnabled(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment())) {
            envelope = new Envelope(getSensor(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()).getId(), Instant.now(), DATA_VERSION, Collections.singletonList(assessmentEvent));
            send(envelope, submission.getParticipant().getLtiUserEntity().getPlatformDeployment());
        }

        if (!caliperDB) {
            return;
        }

        Event event = new Event();
        event.setCaliperId(uuid);
        event.setEventTime(Timestamp.from(Instant.now()));
        event.setActorId(actor.getId());
        event.setActorType(actor.getType().value());
        event.setPlatform_deployment(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setType(EventType.ASSESSMENT.value());
        event.setProfile("AssessmentProfile");
        event.setAction(Action.SUBMITTED.value());
        event.setGroup(group.getId());
        event.setObjectId(assessment.getId());
        event.setObjectType(EntityType.ASSESSMENT.value());
        event.setReferrerId(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setReferredType(EntityType.SOFTWARE_APPLICATION.value());
        event.setGeneratedId(attempt.getId());
        event.setGeneratedType(EntityType.ATTEMPT.value());
        event.setMembershipId(submission.getParticipant().getLtiMembershipEntity().getUser().getUserKey());
        event.setMembershipRoles(roleToString(submission.getParticipant().getLtiMembershipEntity().getRole()));
        event.setFederatedSession(ltiSession.getId());
        event.setLtiContextId(submission.getParticipant().getLtiMembershipEntity().getContext().getContextKey());
        event.setParticipant(submission.getParticipant());
        populateJSONColumn(event, envelope, assessmentEvent);
        saveEvent(event);
    }

    @Override
    public void sendAssignmentRestarted(Submission submission, SecuredInfo securedInfo) {
        Person actor = prepareActor(submission.getParticipant(), securedInfo.getLmsUserGlobalId());
        LtiSession ltiSession = prepareLtiSession(securedInfo, submission.getParticipant().getLtiMembershipEntity());
        CourseSection group = prepareGroup(submission.getParticipant().getLtiMembershipEntity(), securedInfo);
        edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment assessment = prepareAssessment(submission, securedInfo);
        Attempt attempt = prepareAttempt(submission, actor, assessment, securedInfo);
        String uuid = "urn:uuid:" + UUID.randomUUID();
        Map<String, Object> extensions = getTerracottaInternalIDs(submission, submission.getParticipant());
        assessment.getExtensions().putAll(extensions);

        AssessmentEvent assessmentEvent = AssessmentEvent.builder()
            .id(uuid)
            .actor(actor)
            .action(Action.RESTARTED)
            .edApp(softwareApplication)
            .context(DATA_VERSION)
            .eventTime(Instant.now())
            .membership(prepareMembership(submission.getParticipant(), securedInfo))
            .object(assessment)
            .generated(attempt)
            .referrer(prepareReferrer(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()))
            .federatedSession(ltiSession)
            .group(group)
            .build();
        Envelope envelope = null;

        if (sendEnabled(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment())) {
            envelope = new Envelope(getSensor(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()).getId(), Instant.now(), DATA_VERSION, Collections.singletonList(assessmentEvent));
            send(envelope, submission.getParticipant().getLtiUserEntity().getPlatformDeployment());
        }

        if (!caliperDB) {
            return;
        }

        Event event = new Event();
        event.setCaliperId(uuid);
        event.setEventTime(Timestamp.from(Instant.now()));
        event.setActorId(actor.getId());
        event.setActorType(actor.getType().value());
        event.setPlatform_deployment(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setType(EventType.ASSESSMENT.value());
        event.setProfile("AssessmentProfile");
        event.setAction(Action.RESTARTED.value());
        event.setGroup(group.getId());
        event.setObjectId(assessment.getId());
        event.setObjectType(EntityType.ASSESSMENT.value());
        event.setReferrerId(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setReferredType(EntityType.SOFTWARE_APPLICATION.value());
        event.setGeneratedId(attempt.getId());
        event.setGeneratedType(EntityType.ATTEMPT.value());
        event.setMembershipId(submission.getParticipant().getLtiMembershipEntity().getUser().getUserKey());
        event.setMembershipRoles(roleToString(submission.getParticipant().getLtiMembershipEntity().getRole()));
        event.setFederatedSession(ltiSession.getId());
        event.setLtiContextId(submission.getParticipant().getLtiMembershipEntity().getContext().getContextKey());
        event.setParticipant(submission.getParticipant());
        populateJSONColumn(event, envelope, assessmentEvent);
        saveEvent(event);
    }

    @Override
    public void sendMediaEvent(MediaEventDto mediaEventDto, Participant participant, SecuredInfo securedInfo, Submission submission, Long questionId) {
        // the action comes from the browser
        MediaEvent.checkAction(mediaEventDto.getAction());

        Person actor = prepareActor(participant, securedInfo.getLmsUserGlobalId());
        LtiSession ltiSession = prepareLtiSession(securedInfo, participant.getLtiMembershipEntity());
        CourseSection group = prepareGroup(participant.getLtiMembershipEntity(), securedInfo);
        edu.iu.terracotta.connectors.caliper.dao.model.entities.MediaObject mediaObject = prepareMediaObject(mediaEventDto.getObject(), submission, questionId);
        MediaLocation mediaLocation = prepareMediaLocation(mediaEventDto.getTarget());
        String uuid = "urn:uuid:" + UUID.randomUUID();
        Map<String, Object> extensions = getTerracottaInternalIDs(submission,participant);
        mediaObject.getExtensions().putAll(extensions);

        MediaEvent.MediaEventBuilder<?, ?> builder = MediaEvent.builder()
            .id(uuid)
            .actor(actor)
            .action(mediaEventDto.getAction())
            .edApp(softwareApplication)
            .context(DATA_VERSION)
            // a missing time is now, as it was with caliper-java's Joda DateTime
            .eventTime(mediaEventDto.getEventTime() != null ? Instant.ofEpochMilli(mediaEventDto.getEventTime().getTime()) : Instant.now())
            .membership(prepareMembership(participant, securedInfo))
            .object(mediaObject);

        if (mediaEventDto.getExtensions() != null) {
            builder.extensions(mediaEventDto.getExtensions());
        }

        MediaEvent mediaEvent = builder
            .target(mediaLocation)
            .referrer(prepareReferrer(participant.getLtiMembershipEntity().getUser().getPlatformDeployment()))
            .federatedSession(ltiSession)
            .group(group)
            .build();
        Envelope envelope = null;

        if (sendEnabled(participant.getLtiMembershipEntity().getUser().getPlatformDeployment())) {
            envelope = new Envelope(getSensor(participant.getLtiMembershipEntity().getUser().getPlatformDeployment()).getId(), Instant.now(), DATA_VERSION, Collections.singletonList(mediaEvent));
            send(envelope, submission.getParticipant().getLtiUserEntity().getPlatformDeployment());
        }

        if (!caliperDB) {
            return;
        }

        Event event = new Event();
        event.setCaliperId(uuid);
        event.setEventTime(mediaEventDto.getEventTime());
        event.setActorId(actor.getId());
        event.setActorType(actor.getType().value());
        event.setPlatform_deployment(participant.getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setType(mediaEventDto.getType().value());
        event.setProfile(mediaEventDto.getProfile());
        event.setAction(mediaEventDto.getAction().value());
        event.setGroup(group.getId());
        event.setObjectId(mediaEventDto.getObject().getId());
        event.setObjectType(mediaEventDto.getObject().getType().value());
        event.setReferrerId(participant.getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setReferredType(EntityType.SOFTWARE_APPLICATION.value());
        event.setTargetId(mediaEventDto.getTarget().getId());
        event.setTargetType(mediaEventDto.getTarget().getType().value());
        event.setMembershipId(participant.getLtiMembershipEntity().getUser().getUserKey());
        event.setMembershipRoles(CaliperUtils.roleToString(participant.getLtiMembershipEntity().getRole()));
        event.setFederatedSession(ltiSession.getId());
        event.setLtiContextId(participant.getLtiMembershipEntity().getContext().getContextKey());
        event.setParticipant(submission.getParticipant());
        populateJSONColumn(event, envelope, mediaEvent);
        saveEvent(event);
    }

    @Override
    public void sendNavigationEvent(Participant participant, String whereTo, SecuredInfo securedInfo) {
        // NO POC, we don't have navigation for the student in the POC
    }

    @Override
    public void sendFeedbackEvent(Participant participant, Assessment assessment, SecuredInfo securedInfo) {
        // NO POC, we don't have navigation for the student in the POC
    }

    // TODO, Think if we want to add the events for each question in the test. (NO POC)

    @Override
    public void sendViewGradeEvent(Submission submission, SecuredInfo securedInfo) {
        Person actor = prepareActor(submission.getParticipant(), securedInfo.getLmsUserGlobalId());
        LtiSession ltiSession = prepareLtiSession(securedInfo, submission.getParticipant().getLtiMembershipEntity());
        CourseSection group = prepareGroup(submission.getParticipant().getLtiMembershipEntity(), securedInfo);
        edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment assessment = prepareAssessment(submission, securedInfo);
        Attempt attempt = prepareAttempt(submission, actor, assessment, securedInfo);
        Result result = prepareResult(submission, attempt, assessment);
        String uuid = "urn:uuid:" + UUID.randomUUID();
        Map<String, Object> extenstions = getTerracottaInternalIDs(submission, submission.getParticipant());
        result.getExtensions().putAll(extenstions);

        ViewEvent assessmentEvent = ViewEvent.builder()
            .id(uuid)
            .actor(actor)
            .action(Action.VIEWED)
            .edApp(softwareApplication)
            .context(DATA_VERSION)
            .eventTime(Instant.now())
            .membership(prepareMembership(submission.getParticipant(), securedInfo))
            .object(result)
            .referrer(prepareReferrer(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()))
            .federatedSession(ltiSession)
            .group(group)
            .extensions(extenstions)
            .build();
        Envelope envelope = null;

        if (sendEnabled(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment())) {
            envelope = new Envelope(getSensor(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment()).getId(), Instant.now(), DATA_VERSION, Collections.singletonList(assessmentEvent));
            send(envelope, submission.getParticipant().getLtiUserEntity().getPlatformDeployment());
        }

        if (!caliperDB) {
            return;
        }

        Event event = new Event();
        event.setCaliperId(uuid);
        event.setEventTime(Timestamp.from(Instant.now()));
        event.setActorId(actor.getId());
        event.setActorType(actor.getType().value());
        event.setPlatform_deployment(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setType(EventType.VIEW.value());
        event.setProfile("GradingProfile");
        event.setAction(Action.VIEWED.value());
        event.setGroup(group.getId());
        event.setObjectId(result.getId());
        event.setObjectType(EntityType.RESULT.value());
        event.setReferrerId(submission.getParticipant().getLtiMembershipEntity().getUser().getPlatformDeployment().getBaseUrl());
        event.setReferredType(EntityType.SOFTWARE_APPLICATION.value());
        event.setMembershipId(submission.getParticipant().getLtiMembershipEntity().getUser().getUserKey());
        event.setMembershipRoles(roleToString(submission.getParticipant().getLtiMembershipEntity().getRole()));
        event.setFederatedSession(ltiSession.getId());
        event.setLtiContextId(submission.getParticipant().getLtiMembershipEntity().getContext().getContextKey());
        event.setParticipant(submission.getParticipant());
        populateJSONColumn(event, envelope, assessmentEvent);
        saveEvent(event);
    }

    @Override
    public void sendToolUseEvent(LtiMembershipEntity membershipEntity, String lmsUserGlobalId, String lmsCourseId, String lmsUserId, String lmsLoginId, List<String> lmsRoles, String lmsUserName) {
        Person actor = prepareActor(membershipEntity, lmsUserGlobalId);
        SecuredInfo securedInfo = new SecuredInfo();
        securedInfo.setLmsUserGlobalId(lmsUserGlobalId);
        securedInfo.setLmsCourseId(lmsCourseId);
        securedInfo.setLmsUserId(lmsUserId);
        securedInfo.setLmsLoginId(lmsLoginId);
        securedInfo.setRoles(lmsRoles);
        securedInfo.setLmsUserName(lmsUserName);
        LtiSession ltiSession = prepareLtiSession(securedInfo, membershipEntity);
        CourseSection group = prepareGroup(membershipEntity, securedInfo);
        String uuid = "urn:uuid:" + UUID.randomUUID();
        ToolUseEvent toolUseEvent = ToolUseEvent.builder()
            .id(uuid)
            .actor(actor)
            .action(Action.USED)
            .edApp(softwareApplication)
            .context(DATA_VERSION)
            .eventTime(Instant.now())
            .object(softwareApplication)
            .referrer(prepareReferrer(membershipEntity.getUser().getPlatformDeployment()))
            .federatedSession(ltiSession)
            .group(group)
            .build();
        Envelope envelope = null;

        if (sendEnabled(membershipEntity.getUser().getPlatformDeployment())) {
            envelope = new Envelope(getSensor(membershipEntity.getUser().getPlatformDeployment()).getId(), Instant.now(), DATA_VERSION, Collections.singletonList(toolUseEvent));
            send(envelope, membershipEntity.getUser().getPlatformDeployment());
        }

        if (!caliperDB) {
            return;
        }

        Event event = new Event();
        event.setCaliperId(uuid);
        event.setEventTime(Timestamp.from(Instant.now()));
        event.setActorId(actor.getId());
        event.setActorType(actor.getType().value());
        event.setPlatform_deployment(membershipEntity.getUser().getPlatformDeployment().getBaseUrl());
        event.setType(EventType.TOOL_USE.value());
        event.setProfile("ToolUseProfile");
        event.setAction(Action.USED.value());
        event.setGroup(group.getId());
        event.setObjectId(softwareApplication.getId());
        event.setObjectType(softwareApplication.getType().value());
        event.setReferrerId(membershipEntity.getUser().getPlatformDeployment().getBaseUrl());
        event.setReferredType(EntityType.SOFTWARE_APPLICATION.value());
        event.setMembershipId(membershipEntity.getUser().getUserKey());
        event.setMembershipRoles(roleToString(membershipEntity.getRole()));
        event.setFederatedSession(ltiSession.getId());
        event.setLtiContextId(membershipEntity.getContext().getContextKey());
        populateJSONColumn(event, envelope, toolUseEvent);
        saveEvent(event);
    }

    private void saveEvent(Event event) {
        eventRepository.save(event);
    }

    private Person prepareActor(LtiMembershipEntity ltiMembershipEntity, String lmsGlobalId) {
        return buildActor(ltiMembershipEntity, getExtensions(ltiMembershipEntity, lmsGlobalId));
    }

    private Person prepareActor(Participant participant, String lmsGlobalId) {
        return buildActor(participant.getLtiMembershipEntity(), getExtensions(participant, lmsGlobalId));
    }

    private Map<String, Object> getExtensions(LtiMembershipEntity ltiMembershipEntity, String lmsGlobalId) {
        Map<String, Object> extensions = new HashMap<>();
        extensions.put("lms_global_id", lmsGlobalId);
        extensions.put("lti_id", ltiMembershipEntity.getUser().getUserKey());
        extensions.put("lti_tenant", ltiMembershipEntity.getUser().getPlatformDeployment().getBaseUrl());

        return extensions;
    }

    private Map<String, Object> getExtensions(Participant participant, String lmsGlobalId) {
        Map<String, Object> extensions = new HashMap<>();
        extensions.putAll(getExtensions(participant.getLtiMembershipEntity(), lmsGlobalId));
        extensions.put("terracotta_participant_id", participant.getParticipantId());

        return extensions;
    }

    private Person buildActor(LtiMembershipEntity ltiMembershipEntity, Map<String, Object> extensions) {
        return Person.builder()
            .id(ltiMembershipEntity.getUser().getPlatformDeployment().getLocalUrl() + "/users/" + ltiMembershipEntity.getUser().getUserId())
            .extensions(extensions)
            .type(EntityType.PERSON)
            .build();
    }

    private SoftwareApplication prepareSoftwareApplication() {
        return SoftwareApplication.builder()
            .name(applicationName)
            .id(applicationUrl)
            .build();
    }

    private SoftwareApplication prepareReferrer(PlatformDeployment platformDeployment) {
        return SoftwareApplication.builder()
            .id(platformDeployment.getBaseUrl())
            .type(EntityType.SOFTWARE_APPLICATION)
            .build();
    }

    private edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment prepareAssessment(Submission submission, SecuredInfo securedInfo) {
        Map<String, Object> extensions = new HashMap<>();
        extensions.put("lms_assessment", submission.getParticipant().getLtiUserEntity().getPlatformDeployment().getBaseUrl() + "/courses/" + securedInfo.getLmsCourseId() + "/assignments/" + securedInfo.getLmsAssignmentId());

        int maxAttempts = 0;

        try {
            maxAttempts = submission.getAssessment().getNumOfSubmissions() != null ? submission.getAssessment().getNumOfSubmissions() : 0;
        } catch (Exception ex) {
            log.warn(ex.getMessage());
        }

        return edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment.builder()
            .name(submission.getAssessment().getTitle())
            .id(buildTerracottaAssessmentId(submission))
            .extensions(extensions)
            .type(EntityType.ASSESSMENT)
            .maxAttempts(maxAttempts)
            .maxScore(assessmentSubmissionService.calculateMaxScore(submission.getAssessment()))
            .version(String.valueOf(submission.getAssessment().getVersion()))
            .build();
    }

    private String buildTerracottaAssessmentId(Submission submission) {
        return submission.getParticipant().getLtiUserEntity().getPlatformDeployment().getLocalUrl() + "/api/experiments/" + submission.getAssessment().getTreatment().getCondition().getExperiment().getExperimentId()
                + "/conditions/" + submission.getAssessment().getTreatment().getCondition().getConditionId()
                + "/treatments/" + submission.getAssessment().getTreatment().getTreatmentId()
                + "/assessments/" + submission.getAssessment().getAssessmentId();
    }

    private edu.iu.terracotta.connectors.caliper.dao.model.entities.MediaObject prepareMediaObject(MediaObjectDto mediaObjectDto, Submission submission, Long questionId) {
        String terracottaAssessmentId = buildTerracottaAssessmentId(submission);
        Map<String, Object> extensions = new HashMap<>();
        extensions.put("terracotta_submission_id", terracottaAssessmentId + "/submissions/" + submission.getSubmissionId());
        extensions.put("terracotta_question_id", terracottaAssessmentId + "/questions/" + questionId);

        return edu.iu.terracotta.connectors.caliper.dao.model.entities.MediaObject.builder()
            .name(mediaObjectDto.getName())
            .id(mediaObjectDto.getId())
            .extensions(extensions)
            .type(mediaObjectDto.getType())
            .mediaType(mediaObjectDto.getMediaType())
            .duration(mediaObjectDto.getDuration())
            .build();
    }

    private MediaLocation prepareMediaLocation(MediaLocationDto target) {
        return MediaLocation.builder()
            .id(target.getId())
            .type(target.getType())
            .currentTime(target.getCurrentTime())
            .build();
    }

    private Attempt prepareAttempt(Submission submission, Person actor, edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment assessment, SecuredInfo securedInfo) {
        edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment attemptAssessment;

        if (submission.isIntegration() && submission.getIntegrationToken() != null) {
            attemptAssessment = prepareAssessment(submission, securedInfo);
            // is an integration assignment, add the terracotta_launch_token value
            if (attemptAssessment.getExtensions() != null) {
                attemptAssessment.getExtensions().put(
                    IntegrationLaunchParameter.EVENT_JSON_KEY.key(),
                    submission.getIntegrationToken().getToken()
                );
            }
        } else {
            attemptAssessment = assessment;
        }

        return Attempt.builder()
            .id(assessment.getId() + "/submissions/" + submission.getSubmissionId())
            .type(EntityType.ATTEMPT)
            .assignee(actor)
            .assignable(attemptAssessment)
            .count(submissionRepository.findByParticipant_IdAndAssessment_AssessmentId(submission.getParticipant().getParticipantId(), submission.getAssessment().getAssessmentId()).size())
            .dateCreated(convertTimestamp(submission.getCreatedAt(), false))
            .startedAtTime(convertTimestamp(submission.getCreatedAt(), false))
            .endedAtTime(convertTimestamp(submission.getDateSubmitted(), true)) //To avoid the error if they submit instantaneously for some reason.
            .build();
    }

    private Result prepareResult(Submission submission, Attempt attempt, edu.iu.terracotta.connectors.caliper.dao.model.entities.Assessment assessment) {
        String comment = null;
        boolean firstComment = true;

        for (SubmissionComment submissionComment : submission.getSubmissionComments()) {
            if (firstComment) {
                comment = submissionComment.getComment() + ":[" + submissionComment.getCreator();
                firstComment = false;
            } else {
                comment = "\n" + submissionComment.getComment() + ":[" + submissionComment.getCreator();
            }
        }

        return Result.builder()
            .id(assessment.getId() + "/submissions/" + submission.getSubmissionId())
            .type(EntityType.RESULT)
            .attempt(attempt)
            .maxResultScore(assessmentSubmissionService.calculateMaxScore(submission.getAssessment()))
            .resultScore(submission.getTotalAlteredGrade())
            .dateCreated(convertTimestamp(submission.getCreatedAt(), false))
            .comment(comment)
            .extensions(new HashMap<>())
            .build();
    }

    private CourseSection prepareGroup(LtiMembershipEntity participant, SecuredInfo securedInfo) {
        return CourseSection.builder()
            .name(participant.getContext().getTitle())
            .id(participant.getUser().getPlatformDeployment().getBaseUrl() + "/courses/" + securedInfo.getLmsCourseId())
            .type(EntityType.COURSE_OFFERING)
            .build();
    }

    private Membership prepareMembership(Participant participant, SecuredInfo securedInfo) {
        // roleToCaliperRole returns null for unrecognized role codes; Caliper's roles list rejects nulls,
        // so fall back to an empty list rather than a singleton list wrapping a null
        Role caliperRole = roleToCaliperRole(participant.getLtiMembershipEntity().getRole());
        List<Role> roles = caliperRole == null ? Collections.emptyList() : Collections.singletonList(caliperRole);

        return Membership.builder()
            .id(participant.getLtiUserEntity().getPlatformDeployment().getBaseUrl() + "/courses/" + securedInfo.getLmsCourseId())
            .type(EntityType.MEMBERSHIP)
            .member(prepareActor(participant, securedInfo.getLmsUserGlobalId()))
            .organization(prepareGroup(participant.getLtiMembershipEntity(), securedInfo))
            .status(getStatus(participant.getDropped(), participant.getExperiment().getClosed() != null))
            .roles(roles)
            .build();
    }

    private LtiSession prepareLtiSession(SecuredInfo securedInfo, LtiMembershipEntity ltiMembershipEntity) {
        Map<String, Object> messageParameters = new HashMap<>();
        messageParameters.put("lms_course_id", securedInfo.getLmsCourseId());

        if (!Strings.CS.startsWith(securedInfo.getLmsAssignmentId(), "$")) {
            messageParameters.put("lms_assignment_id", securedInfo.getLmsAssignmentId());
        }

        messageParameters.put("lms_user_id", securedInfo.getLmsUserId());
        messageParameters.put("lms_login_id", securedInfo.getLmsLoginId());
        messageParameters.put("lms_user_global_id", securedInfo.getLmsUserGlobalId());
        messageParameters.put("lms_roles", securedInfo.getRoles());
        messageParameters.put("lms_user_name", securedInfo.getLmsUserName());
        messageParameters.put("lti_context_id", ltiMembershipEntity.getContext().getContextKey());

        return LtiSession.builder()
            .id("urn:session_id_localized:" + ltiMembershipEntity.getUser().getPlatformDeployment().getLocalUrl() + "/lti/oauth_nonce/" + securedInfo.getNonce())
            .type(EntityType.LTI_SESSION)
            .messageParameters(messageParameters)
            .build();
    }

    private Status getStatus(boolean dropped, boolean closed) {
        if (closed || dropped) {
            return Status.INACTIVE;
        }

        return Status.ACTIVE;
    }

    private boolean sendEnabled(PlatformDeployment platformDeployment) {
        return BooleanUtils.isTrue(platformDeployment.getCaliperConfiguration()) || caliperSend;
    }

    private Role roleToCaliperRole(int role) {
        switch (role) {
            case 2:
                return Role.ADMINISTRATOR;
            case LtiStrings.ROLE_INSTRUCTOR:
                return Role.INSTRUCTOR;
            case LtiStrings.ROLE_STUDENT:
                return Role.LEARNER;
            default:
                return null;
        }
    }

    private String roleToString(int role) {
        switch (role) {
            case 2:
                return LtiStrings.LTI_ROLE_MEMBERSHIP_ADMIN;
            case LtiStrings.ROLE_INSTRUCTOR:
                return LtiStrings.LTI_ROLE_MEMBERSHIP_INSTRUCTOR;
            case LtiStrings.ROLE_STUDENT:
                return LtiStrings.LTI_ROLE_LEARNER;
            default:
                return null;
        }
    }

    // Caliper times are to the millisecond
    private Instant convertTimestamp(Timestamp timestamp, boolean plusOne) {
        if (timestamp == null) {
            return null;
        }

        return Instant.ofEpochMilli(timestamp.getTime() + (plusOne ? 1 : 0));
    }

    public CaliperSensor getSensor(PlatformDeployment platformDeployment) {
        if (BooleanUtils.isNotTrue(platformDeployment.getCaliperConfiguration())) {
            return defaultSensor;
        }

        return CaliperSensor.builder()
            .id(platformDeployment.getCaliperSensorId())
            .apiKey(platformDeployment.getCaliperApiKey())
            .connectionTimeout(platformDeployment.getCaliperConnectionTimeout())
            .contentType(platformDeployment.getCaliperContentType())
            .host(platformDeployment.getCaliperHost())
            .socketTimeout(platformDeployment.getCaliperSocketTimeout())
            .build();
    }

    private void populateJSONColumn(Event event, Envelope envelope, CaliperEvent caliperEvent) {
        if (envelope == null) {
            // If event wasn't sent and we're only saving to the database, just create an envelope when an empty sensor id
            envelope = new Envelope("", Instant.now(), DATA_VERSION, Collections.singletonList(caliperEvent));
        }

        event.setJson(CaliperJsonSerializer.serialize(envelope));
    }

    private Map<String, Object> getTerracottaInternalIDs(Submission submission, Participant participant) {
        Map<String, Object> extensions = new HashMap<>();

        if (participant.getGroup() != null) {
            extensions.put("terracotta_condition_id", submission.getAssessment().getTreatment().getCondition().getConditionId());

            Optional<ExposureGroupCondition> groupCondition = exposureGroupConditionRepository.getByGroup_GroupIdAndCondition_ConditionId(participant.getGroup().getGroupId(), submission.getAssessment().getTreatment().getCondition().getConditionId());

            if (groupCondition.isPresent()) {
                extensions.put("terracotta_exposure_id", groupCondition.get().getExposure().getExposureId());
            }
        }

        extensions.put("terracotta_assignment_id", submission.getAssessment().getTreatment().getAssignment().getAssignmentId());
        extensions.put("terracotta_assessment_id", submission.getAssessment().getAssessmentId());
        extensions.put("terracotta_treatment_id", submission.getAssessment().getTreatment().getTreatmentId());

        return extensions;
    }

}
