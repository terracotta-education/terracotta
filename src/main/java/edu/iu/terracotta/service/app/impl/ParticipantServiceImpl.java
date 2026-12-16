package edu.iu.terracotta.service.app.impl;

import edu.iu.terracotta.connectors.generic.dao.entity.lms.LmsUserBatch;
import edu.iu.terracotta.connectors.generic.dao.entity.lms.LmsUserBatchProcessing;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiContextEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiMembershipEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsAssignment;
import edu.iu.terracotta.connectors.generic.dao.model.lti.LtiToken;
import edu.iu.terracotta.connectors.generic.dao.model.lti.ags.LineItem;
import edu.iu.terracotta.connectors.generic.dao.model.lti.ags.LineItems;
import edu.iu.terracotta.connectors.generic.dao.model.lti.ags.Score;
import edu.iu.terracotta.connectors.generic.dao.model.lti.enums.LtiAgsScope;
import edu.iu.terracotta.connectors.generic.dao.entity.lms.LmsUserBatchStatus;
import edu.iu.terracotta.connectors.generic.dao.repository.lms.LmsUserBatchProcessingRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lms.LmsUserBatchRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiContextRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiUserRepository;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiJwtService;
import edu.iu.terracotta.connectors.generic.service.lti.LtiDataService;
import edu.iu.terracotta.connectors.generic.service.lti.advantage.AdvantageAgsService;
import edu.iu.terracotta.connectors.generic.service.lti.advantage.AdvantageMembershipService;
import edu.iu.terracotta.connectors.generic.service.api.ApiClient;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Group;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.exceptions.AssignmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ExperimentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.GroupNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ParticipantNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ParticipantNotUpdatedException;
import edu.iu.terracotta.dao.model.dto.LmsUserBatchStatusDto;
import edu.iu.terracotta.dao.model.dto.ParticipantDto;
import edu.iu.terracotta.dao.model.dto.UserDto;
import edu.iu.terracotta.dao.model.enums.ParticipationTypes;
import edu.iu.terracotta.dao.model.enums.export.data.ExperimentDataExportStatus;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.ConsentDocumentRepository;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.dao.repository.GroupRepository;
import edu.iu.terracotta.dao.repository.ParticipantRepository;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.dao.repository.TreatmentRepository;
import edu.iu.terracotta.dao.repository.export.data.ExperimentDataExportRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.exceptions.IdInPostException;
import edu.iu.terracotta.exceptions.InvalidUserException;
import edu.iu.terracotta.exceptions.ParticipantAlreadyStartedException;
import edu.iu.terracotta.service.app.GroupParticipantService;
import edu.iu.terracotta.service.app.ParticipantRosterWriteService;
import edu.iu.terracotta.service.app.ParticipantService;
import edu.iu.terracotta.service.app.async.LmsUserBatchAsyncService;
import edu.iu.terracotta.utils.LtiStrings;
import edu.iu.terracotta.utils.ParticipantConsentUtils;
import edu.iu.terracotta.utils.TextConstants;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.util.UriComponentsBuilder;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.UselessParentheses", "PMD.GuardLogStatement", "PMD.PreserveStackTrace", "squid:S112", "squid:S1066"})
public class ParticipantServiceImpl implements ParticipantService {

    private static final String PUBLISHED_ASSIGNMENT_IDS_ATTRIBUTE = "terracotta.publishedAssignmentIds";

    // each consent assignment's LMS line item, by context and resource link: listing every line
    // item in the course to find it again on each consent answer is slow in a large course
    private final Map<String, String> consentLineItemIds = new ConcurrentHashMap<>();

    private final AssignmentRepository assignmentRepository;
    private final ConsentDocumentRepository consentDocumentRepository;
    private final ExperimentRepository experimentRepository;
    private final ExperimentDataExportRepository experimentDataExportRepository;
    private final GroupRepository groupRepository;
    private final LmsUserBatchRepository lmsUserBatchRepository;
    private final LtiUserRepository ltiUserRepository;
    private final ParticipantRepository participantRepository;
    private final SubmissionRepository submissionRepository;
    private final TreatmentRepository treatmentRepository;
    private final AdvantageAgsService advantageAgsService;
    private final AdvantageMembershipService advantageMembershipService;
    private final ApiJwtService apiJwtService;
    private final ApiClient apiClient;
    private final GroupParticipantService groupParticipantService;
    private final LmsUserBatchAsyncService lmsUserBatchAsyncService;
    private final LtiDataService ltiDataService;
    private final LtiContextRepository ltiContextRepository;
    private final LmsUserBatchProcessingRepository lmsUserBatchProcessingRepository;
    private final ParticipantRosterWriteService participantRosterWriteService;

    @PersistenceContext private EntityManager entityManager;

    @Value("${app.participant.batch.size:500}")
    private int batchSize;

    @Value("${app.participant.refresh.throttle.hours:168}")
    private long refreshThrottleHours;

    // a full roster sync is only expensive enough to be worth throttling for courses with a
    // large enough participant count - smaller courses just refresh every time (last_participant_sync
    // is left null, which isParticipantSyncFresh always treats as stale) since a fresh sync is
    // cheap for them and there's no accuracy benefit to skipping it
    @Value("${app.participant.refresh.throttle.min-participants:1000}")
    private long refreshThrottleMinParticipants;

    // last_participant_sync stays permanently null for courses at/below the min-participants
    // threshold, so isParticipantSyncFresh alone would always call them stale - meaning several
    // independent entry points hit while a user clicks through the participation-type wizard
    // (e.g. picking a type on SelectionMethod.vue, then landing on the manual-selection page,
    // which each check staleness separately) would each kick off their own full sync and its own
    // LmsUserBatchProcessing row. This is an always-on debounce against the most recently
    // attempted sync for the course, regardless of participant count, so those checks collapse
    // onto the one sync already under way or just finished, instead of each starting a fresh
    // one. 5 minutes rather than a handful of seconds - this needs to comfortably cover how long
    // a real user takes to read a page and click through, not just near-simultaneous requests
    @Value("${app.participant.refresh.debounce.seconds:300}")
    private long refreshDebounceSeconds;

    // how long to wait to acquire the per-context roster sync lock before giving up and skipping
    // this attempt (see acquireRosterSyncLock) - generous enough to cover a legitimately slow,
    // large-course sync already in progress rather than another caller
    @Value("${app.participant.refresh.lock.timeout.seconds:60}")
    private int rosterSyncLockTimeoutSeconds;

    @Override
    public List<Participant> findAllByExperimentId(long experimentId) {
        return participantRepository.findByExperiment_ExperimentId(experimentId);
    }

    // READ_COMMITTED (rather than MySQL's default REPEATABLE READ): this call chain may lead
    // into refreshParticipants, which writes lms_user_batch via LmsUserBatchWriteService in a
    // REQUIRES_NEW sub-transaction so a huge sync doesn't hold one giant lock for its whole
    // duration. Under REPEATABLE READ, THIS transaction's consistent-read snapshot is fixed as of
    // its first read (here, the very first repository call below) - so a REQUIRES_NEW
    // sub-transaction that commits AFTER that point is invisible to this transaction's later
    // reads, even though the rows are genuinely there (findByBatchId would return nothing for a
    // batchId that demonstrably matches in the DB). READ_COMMITTED gives each statement in this
    // transaction a fresh view of whatever's committed at that moment instead of a frozen one.
    // Self-invocation within this class means only the actual entry point's isolation setting
    // takes effect for a whole call chain, so this same isolation is set on every public method
    // here that can be an entry point into refreshParticipants (see also refreshParticipants,
    // refreshParticipantsIfStale, ensureParticipantExists, prepareParticipation below).
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<ParticipantDto> getParticipants(long experimentId, String userId, boolean student, SecuredInfo securedInfo, boolean refresh) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);
        // retrieve published assignment IDs from LMS
        List<Long> publishedExperimentAssignmentIds = calculatedPublishedAssignmentIds(experimentId, securedInfo, experiment.getCreatedBy());

        if (!student) {
            if (refresh) {
                // throttled - the manual-participation selection page (the only caller that
                // passes refresh=true) was forcing a full synchronous LMS roster sync on every
                // instructor page load, blocking the request for however long that took (several
                // minutes for a large course) with no throttle at all
                refreshParticipantsIfStale(experimentId);
            }

            int page = 0;
            PageRequest pageRequest = PageRequest.of(page, batchSize);
            List<Participant> participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);

            List<ParticipantDto> participantDtos = new ArrayList<>();

            while (CollectionUtils.isNotEmpty(participants)) {
                participantDtos.addAll(
                    participants.stream()
                        .filter(participant -> !participant.isTestStudent())
                        .map(participant -> toDto(participant, publishedExperimentAssignmentIds, securedInfo))
                        .toList()
                );

                entityManager.flush();
                entityManager.clear();

                page++;
                pageRequest = PageRequest.of(page, batchSize);
                participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);
            }

            return participantDtos;
        }

        try {
            return Collections.singletonList(
                toDto(
                    participantRepository.findByExperiment_ExperimentIdAndLtiUserEntity_UserKey(experimentId, userId),
                    publishedExperimentAssignmentIds,
                    securedInfo
                )
            );
        } catch (NullPointerException ex) {
            // NPE == no participant for this experiment with that userId; return an empty list
            return Collections.emptyList();
        }
    }

    @Override
    public Participant getParticipant(long id, long experimentId, String userId, boolean student) throws InvalidUserException, ParticipantNotMatchingException {
        if (!student) {
            return participantRepository.findById(id)
                .orElseThrow(() -> new ParticipantNotMatchingException(TextConstants.PARTICIPANT_NOT_MATCHING));
        }

        Participant participant = participantRepository.findByExperiment_ExperimentIdAndLtiUserEntity_UserKey(experimentId, userId);

        if (!participant.getParticipantId().equals(id)) {
            throw new InvalidUserException("Error 146: Students are not authorized to view other participants.");
        }

        return participant;
    }

    @Override
    public Participant getParticipantByUuid(UUID uuid) throws ParticipantNotMatchingException {
        return participantRepository.findByUuid(uuid)
            .orElseThrow(() -> new ParticipantNotMatchingException(TextConstants.PARTICIPANT_NOT_MATCHING));
    }

    @Override
    public long getParticipantIdByUuid(UUID uuid) throws ParticipantNotMatchingException {
        return participantRepository.findIdByUuid(uuid)
            .orElseThrow(() -> new ParticipantNotMatchingException(TextConstants.PARTICIPANT_NOT_MATCHING));
    }

    @Override
    public ParticipantDto postParticipant(ParticipantDto participantDto, long experimentId, SecuredInfo securedInfo) throws IdInPostException, DataServiceException {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);
        List<Long> publishedExperimentAssignmentIds = calculatedPublishedAssignmentIds(experimentId, securedInfo, experiment.getCreatedBy());

        if (participantDto.getParticipantId() != null) {
            throw new IdInPostException(TextConstants.ID_IN_POST_ERROR);
        }

        Participant participant;
        participantDto.setExperimentId(experiment.getUuid());

        try {
            participant = fromDto(participantDto);
        } catch (DataServiceException e) {
            throw new DataServiceException("Error 105: Unable to create the participant:" + e.getMessage(), e);
        }

        return toDto(participantRepository.save(participant), publishedExperimentAssignmentIds, securedInfo);
    }

    @Override
    public ParticipantDto toDto(Participant participant, SecuredInfo securedInfo) {
        List<Long> publishedExperimentAssignmentIds = calculatedPublishedAssignmentIds(participant.getExperiment().getExperimentId(), securedInfo, participant.getExperiment().getCreatedBy());

        return toDto(participant, publishedExperimentAssignmentIds, securedInfo);
    }

    @Override
    public ParticipantDto toDto(Participant participant, List<Long> publishedExperimentAssignmentIds, SecuredInfo securedInfo) {
        ParticipantDto participantDto = ParticipantDto.builder()
            .consent(participant.getConsent())
            .createdAt(participant.getCreatedAt())
            .dateGiven(participant.getDateGiven())
            .dateRevoked(participant.getDateRevoked())
            .dropped(participant.getDropped())
            .experimentId(participant.getExperiment().getUuid())
            .source(participant.getSource().name())
            .started(hasParticipantSubmitted(participant, publishedExperimentAssignmentIds))
            .updatedAt(participant.getUpdatedAt())
            .user(userToDTO(participant.getLtiUserEntity()))
            .build();

        participantDto.setParticipantId(participant.getUuid());

        if (participant.getGroup() != null) {
            participantDto.setGroupId(participant.getGroup().getUuid());
        }

        return participantDto;
    }

    private UserDto userToDTO(LtiUserEntity user) {
        UserDto userDto = new UserDto();
        userDto.setUserId(user.getUserId());
        userDto.setUserKey(user.getUserKey());
        userDto.setDisplayName(user.getDisplayName());

        return userDto;
    }

    @Override
    public Participant fromDto(ParticipantDto participantDto) throws DataServiceException {
        Experiment experiment = participantDto.getExperimentId() != null ? experimentRepository.findByUuid(participantDto.getExperimentId()) : null;

        if (experiment == null) {
            throw new DataServiceException("The experiment for the participant does not exist");
        }

        Participant participant = Participant.builder()
            .consent(participantDto.getConsent())
            .dateGiven(participantDto.getDateGiven())
            .dateRevoked(participantDto.getDateRevoked())
            .dropped(participantDto.getDropped())
            .experiment(experiment)
            .source(ParticipationTypes.valueOf(participantDto.getSource()))
            .build();

        try {
            LtiUserEntity userEntity = ltiUserRepository.findById(participantDto.getUser().getUserId())
                .orElseThrow(() -> new DataServiceException("The user for the participant does not exist"));

            participant.setLtiUserEntity(userEntity);
        } catch (Exception e) {
            throw new DataServiceException("The user for the participant is not valid", e);
        }

        if (participantDto.getGroupId() != null) {
            Group group = groupRepository.findByUuid(participantDto.getGroupId());

            if (group != null && experiment.getExperimentId().equals(group.getExperiment().getExperimentId())) {
                participant.setGroup(group);
            }
        }

        return participant;
    }

    @Override
    public void saveAndFlush(Participant participantToChange) {
        participantRepository.saveAndFlush(participantToChange);
    }

    // see the READ_COMMITTED comment on getParticipants above - only relevant if this method is
    // ever an actual entry point (all current callers reach it via self-invocation from within
    // this same class, where this annotation is bypassed and the real entry point's isolation
    // governs instead)
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void refreshParticipants(long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        refreshParticipants(experimentId, UUID.randomUUID());
    }

    // batchId is a parameter (rather than always generated here) so callers that already have a
    // tracking batch ID for this operation (see startPrepareParticipation/prepareParticipation)
    // can reuse it instead of ending up with two separate LmsUserBatchProcessing rows for what is,
    // from the caller's perspective, a single logical refresh
    void refreshParticipants(long experimentId, UUID batchId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        Instant startTime = Instant.now();

        try {
            Optional<Experiment> experiment = experimentRepository.findById(experimentId);

            if (experiment.isEmpty()) {
                throw new ExperimentNotMatchingException(TextConstants.EXPERIMENT_NOT_MATCHING);
            }

            LtiToken ltiToken = advantageMembershipService.getToken(experiment.get().getPlatformDeployment());
            advantageMembershipService.callMembershipService(ltiToken, experiment.get().getLtiContextEntity(), batchId);

            int page = 0;
            PageRequest pageRequest = PageRequest.of(page, batchSize);
            List<LmsUserBatch> batchUsers = lmsUserBatchRepository.findByBatchId(batchId, pageRequest);

            // each page is synced (matched, created, saved) in its own transaction, independent
            // of this method's own - a huge course roster can take many pages/minutes to fully
            // sync, and holding every page's participant/lti-user writes uncommitted for that
            // whole duration is what previously risked "Lock wait timeout exceeded" against other
            // concurrent writers of those same tables (mirroring the equivalent lms_user_batch fix
            // in CanvasAdvantageMembershipServiceImpl)
            while (CollectionUtils.isNotEmpty(batchUsers)) {
                participantRosterWriteService.syncParticipantsPage(experiment.get(), batchUsers);

                page++;
                pageRequest = PageRequest.of(page, batchSize);
                batchUsers = lmsUserBatchRepository.findByBatchId(batchId, pageRequest);
            }

            lmsUserBatchAsyncService.success(batchId);
        } catch (ConnectionException | NoSuchElementException e) {
            lmsUserBatchAsyncService.fail(batchId, e.getMessage());
            throw new ParticipantNotUpdatedException(e.getMessage());
        }

        log.debug("Refreshing participants for experiment ID: [{}] took [{}s]", experimentId, String.format(Locale.ROOT, "%.1f", Duration.between(startTime, Instant.now()).toMillis() / 1000.0));
    }

    /**
     * Like refreshParticipants, but skips the LMS membership service sync entirely if this
     * experiment's LTI context (course) was already refreshed within the last
     * app.participant.refresh.throttle.hours. Tracked per LTI context, not per experiment,
     * since the LMS roster is a property of the course, and multiple experiments can share one.
     * Intended for callers that need the roster reasonably fresh (to reconcile external LMS
     * submitters against participants) but run repeatedly enough that syncing on every call is
     * wasteful - e.g. viewing a gradebook outcome, or repeated exports.
     *
     * @param experimentId
     */
    // see the READ_COMMITTED comment on getParticipants above - this is a real entry point
    // (OutcomeServiceImpl/ExportServiceImpl call it directly, and prepareParticipation below
    // reaches it via self-invocation)
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void refreshParticipantsIfStale(long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        refreshParticipantsIfStale(experimentId, UUID.randomUUID());
    }

    // see refreshParticipants(long, UUID) - batchId lets a caller that already has a tracking
    // batch ID for this operation reuse it instead of ending up with two rows
    void refreshParticipantsIfStale(long experimentId, UUID batchId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);

        if (experiment == null) {
            throw new ExperimentNotMatchingException(TextConstants.EXPERIMENT_NOT_MATCHING);
        }

        // the freshness checks below are keyed by LTI context (course), not experiment, since the
        // LMS roster itself is a property of the course - but Participant rows are created
        // per-experiment (see refreshParticipants -> syncParticipantsPage). A brand-new
        // experiment sharing a course with another, already-synced experiment must still get its
        // own first sync regardless of how "fresh" the course is, or it silently keeps zero
        // participants until the course-level throttle window happens to expire.
        boolean neverSyncedForThisExperiment = participantRepository.countByExperiment_ExperimentId(experimentId) == 0;

        if (!neverSyncedForThisExperiment && isParticipantSyncFresh(experiment.getLtiContextEntity(), batchId)) {
            return;
        }

        // a MySQL named lock (rather than a real DB row lock) so concurrent callers for the same
        // course (a double-click, a slow request the user retried, or - since this is a
        // session-scoped DB lock - a concurrent request handled by a different app instance
        // entirely) don't each fire a full roster sync at once. A PESSIMISTIC_WRITE row lock on
        // lti_context was used here previously, but syncParticipantsPage's REQUIRES_NEW page
        // transactions insert lti_membership/lti_user rows carrying a foreign key to this same
        // lti_context row - InnoDB takes a shared lock on the FK-referenced parent for every such
        // insert, which self-deadlocked against this method's own exclusive hold on that row
        // ("Lock wait timeout exceeded" was observed in production, on the lti_membership insert
        // itself). A named lock doesn't participate in row/FK locking at all, so it can't
        // self-block against the sub-transactions it spawns.
        long contextId = experiment.getLtiContextEntity().getContextId();

        if (!acquireRosterSyncLock(contextId)) {
            // another sync for this course is already in progress (this app instance or another)
            // - let it finish rather than duplicating its work
            log.info("Skipping participant roster sync for LTI context ID: [{}] - another sync is already in progress", contextId);
            return;
        }

        try {
            // the already-loaded entity may be stale if another caller just finished a sync and
            // released the lock we just acquired - refresh in place (rather than a fresh query)
            // since it's saved back below and callers may hold their own reference to it
            LtiContextEntity ltiContextEntity = experiment.getLtiContextEntity();
            entityManager.refresh(ltiContextEntity);

            if (!neverSyncedForThisExperiment && isParticipantSyncFresh(ltiContextEntity, batchId)) {
                return;
            }

            refreshParticipants(experimentId, batchId);

            // only worth throttling the next refresh if this one was actually expensive - a small
            // course stays perpetually "stale" (null) so it keeps refreshing every time, which is
            // cheap and keeps it maximally accurate
            long participantCount = participantRepository.countByExperiment_ExperimentId(experimentId);
            ltiContextEntity.setLastParticipantSync(participantCount > refreshThrottleMinParticipants ? Instant.now() : null);
            ltiContextRepository.save(ltiContextEntity);
        } finally {
            releaseRosterSyncLock(contextId);
        }
    }

    private boolean acquireRosterSyncLock(long contextId) {
        Number acquired = (Number) entityManager.createNativeQuery("SELECT GET_LOCK(:lockName, :timeoutSeconds)")
            .setParameter("lockName", rosterSyncLockName(contextId))
            .setParameter("timeoutSeconds", rosterSyncLockTimeoutSeconds)
            .getSingleResult();

        return acquired != null && acquired.intValue() == 1;
    }

    private void releaseRosterSyncLock(long contextId) {
        entityManager.createNativeQuery("SELECT RELEASE_LOCK(:lockName)")
            .setParameter("lockName", rosterSyncLockName(contextId))
            .getSingleResult();
    }

    private String rosterSyncLockName(long contextId) {
        return "terracotta_participant_roster_sync_context_" + contextId;
    }

    private boolean isParticipantSyncFresh(LtiContextEntity ltiContextEntity) {
        Instant lastSync = ltiContextEntity.getLastParticipantSync();

        // lastSync is null either because this course has never synced, or because it's at/below
        // the min-participants threshold and so never gets a real timestamp recorded - either
        // way, treat a just-attempted sync for this same course as "fresh enough" so a second,
        // independent staleness check moments later doesn't start a redundant one
        return (lastSync != null && lastSync.isAfter(Instant.now().minus(Duration.ofHours(refreshThrottleHours))))
            || lmsUserBatchProcessingRepository.findFirstByContextIdOrderByCreatedAtDesc(ltiContextEntity.getContextId())
                .map(LmsUserBatchProcessing::getCreatedAt)
                .map(createdAt -> createdAt.toInstant().isAfter(Instant.now().minus(Duration.ofSeconds(refreshDebounceSeconds))))
                .orElse(false);
    }

    // same as above, but excludes currentBatchId from the debounce lookup - a caller that reused
    // an already-created IN_PROGRESS row's batch ID (see startPrepareParticipation) would
    // otherwise find that very row (created moments ago, for this same operation) and conclude
    // the context was "already synced", skipping the sync it was actually supposed to perform
    private boolean isParticipantSyncFresh(LtiContextEntity ltiContextEntity, UUID currentBatchId) {
        Instant lastSync = ltiContextEntity.getLastParticipantSync();

        return (lastSync != null && lastSync.isAfter(Instant.now().minus(Duration.ofHours(refreshThrottleHours))))
            || lmsUserBatchProcessingRepository.findFirstByContextIdAndBatchIdNotOrderByCreatedAtDesc(ltiContextEntity.getContextId(), currentBatchId)
                .map(LmsUserBatchProcessing::getCreatedAt)
                .map(createdAt -> createdAt.toInstant().isAfter(Instant.now().minus(Duration.ofSeconds(refreshDebounceSeconds))))
                .orElse(false);
    }

    /**
     * If experiment hasn't started and participation type has changed, reset the
     * participant's consent.
     *
     * @param experiment
     * @param participant
     */
    public void resetParticipantConsentIfExperimentNotStarted(Experiment experiment, Participant participant) {
        ParticipantConsentUtils.resetConsentIfExperimentNotStarted(experiment, participant);
        participantRepository.save(participant);
    }

    /**
     * Creates a new participant for an LTI user who has already launched the tool (and so
     * already has an LtiUserEntity created by the LTI launch flow), without requiring a full
     * LMS membership service roster refresh. Returns null if the launch's LtiUserEntity can't
     * be resolved, so the caller can fall back to a full refresh.
     *
     * @param experiment
     * @param securedInfo
     * @return
     */
    private Participant createParticipantFromLaunch(Experiment experiment, SecuredInfo securedInfo) {
        LtiUserEntity ltiUserEntity = ltiDataService.findByUserKeyAndPlatformDeployment(securedInfo.getUserId(), experiment.getPlatformDeployment());

        if (ltiUserEntity == null) {
            return null;
        }

        return buildAndSaveParticipant(ltiUserEntity, experiment);
    }

    private Participant buildAndSaveParticipant(LtiUserEntity ltiUserEntity, Experiment experiment) {
        LtiMembershipEntity ltiMembershipEntity = ltiDataService.findByUserAndContext(ltiUserEntity, experiment.getLtiContextEntity());

        if (ltiMembershipEntity == null) {
            ltiMembershipEntity = new LtiMembershipEntity(experiment.getLtiContextEntity(), ltiUserEntity, LtiStrings.ROLE_STUDENT);
            ltiMembershipEntity = ltiDataService.saveLtiMembershipEntity(ltiMembershipEntity);
        }

        Participant newParticipant = Participant.builder()
            .experiment(experiment)
            .dropped(false)
            .ltiUserEntity(ltiUserEntity)
            .ltiMembershipEntity(ltiMembershipEntity)
            .source(experiment.getParticipationType())
            .build();

        switch (experiment.getParticipationType()) {
            case MANUAL:
                newParticipant.setConsent(null);
                break;
            case CONSENT:
                newParticipant.setConsent(false);
                break;
            case AUTO:
                newParticipant.setConsent(true);
                newParticipant.setDateGiven(Timestamp.from(Instant.now()));
                break;
            default:
        }

        return participantRepository.save(newParticipant);
    }

    // see the READ_COMMITTED comment on getParticipants above - a real entry point
    // (StepsController calls it directly), and its fallback path reaches refreshParticipants via
    // self-invocation
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void ensureParticipantExists(long experimentId, SecuredInfo securedInfo) throws ExperimentNotMatchingException, ParticipantNotUpdatedException, TerracottaConnectorException {
        Participant participant = participantRepository.findByExperiment_ExperimentIdAndLtiUserEntity_UserKey(experimentId, securedInfo.getUserId());

        if (participant != null) {
            return;
        }

        Experiment experiment = experimentRepository.findByExperimentId(experimentId);

        if (experiment == null) {
            throw new ExperimentNotMatchingException(TextConstants.EXPERIMENT_NOT_MATCHING);
        }

        // brand-new participant: create directly from the current LTI launch instead of
        // syncing the entire course roster just to add one record
        if (createParticipantFromLaunch(experiment, securedInfo) != null) {
            return;
        }

        // launch's LtiUserEntity couldn't be resolved (shouldn't normally happen): fall back
        // to a full roster refresh
        refreshParticipants(experimentId);
    }

    // see the READ_COMMITTED comment on getParticipants above - a real entry point
    // (ParticipantAsyncServiceImpl calls it directly), reaching refreshParticipantsIfStale
    // (and from there refreshParticipants) via self-invocation
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void prepareParticipation(Long experimentId, SecuredInfo securedInfo, UUID batchId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        // throttled, so picking/re-picking a participation type doesn't always force a full LMS
        // roster sync; still proactively populates the roster (rather than waiting for each
        // student's own lazy-create-on-launch) as long as the last sync isn't recent. batchId is
        // reused (rather than generated fresh) so this shares the same LmsUserBatchProcessing row
        // as the caller's own tracking record instead of creating a second one - see
        // startPrepareParticipation
        refreshParticipantsIfStale(experimentId, batchId);

        // reset consent for participants who already exist - covers both the case where the
        // above was skipped as not-yet-stale, and is a harmless no-op otherwise, since a
        // just-synced participant's source already matches the current participation type
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);

        if (experiment == null) {
            throw new ExperimentNotMatchingException(TextConstants.EXPERIMENT_NOT_MATCHING);
        }

        int page = 0;
        PageRequest pageRequest = PageRequest.of(page, batchSize);
        List<Participant> participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);

        while (CollectionUtils.isNotEmpty(participants)) {
            participants.forEach(participant -> resetParticipantConsentIfExperimentNotStarted(experiment, participant));

            entityManager.flush();
            entityManager.clear();

            page++;
            pageRequest = PageRequest.of(page, batchSize);
            participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);
        }
    }

    /**
     * If the LTI context's participant roster isn't due for a sync, prepareParticipation only
     * does a fast, local consent reset anyway (see refreshParticipantsIfStale) - so run it
     * synchronously and report COMPLETED immediately, instead of making the caller wait out a
     * full poll cycle for work that's already done by the time it would first check.
     *
     * Otherwise, creates a tracking record for an async prepareParticipation run and returns its
     * ID immediately, instead of the caller blocking on the LMS roster sync (which can take
     * several minutes for a large course, and would otherwise hold the HTTP request/DB
     * transaction open that whole time). The caller is responsible for actually invoking the
     * async work (see ParticipantAsyncService.prepareParticipationAsync) with the returned
     * batch ID.
     *
     * @param experimentId
     * @param securedInfo
     * @return
     */
    // READ_COMMITTED (see the comment on getParticipants) - a genuine entry point
    // (StepsController calls it directly). The row lock below only serializes execution order
    // against a concurrently-committing call; under the default REPEATABLE READ this method's own
    // consistent-read snapshot (fixed at ITS first query, before that other call may have
    // committed) would still be stale for the plain findFirstByContextIdAndStatus read that
    // follows it, missing a just-committed in-progress row and creating a second one anyway.
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LmsUserBatchStatusDto startPrepareParticipation(long experimentId, SecuredInfo securedInfo) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);
        Long contextId = experiment == null ? null : experiment.getLtiContextEntity().getContextId();

        // a MySQL named lock (see refreshParticipantsIfStale) so a rapid double-submit or a
        // second overlapping request for the same course serializes its "is this stale" decision
        // here, instead of each one independently deciding "stale" and creating its own
        // LmsUserBatchProcessing row before either async refresh has had a chance to mark the
        // roster fresh - reentrant (GET_LOCK reference-counts repeat acquisitions by the same
        // session) if this ends up calling refreshParticipantsIfStale below via self-invocation
        if (contextId != null && !acquireRosterSyncLock(contextId)) {
            throw new ParticipantNotUpdatedException(String.format("Timed out waiting to start participant preparation for LTI context ID: [%d]", contextId));
        }

        try {
            LtiContextEntity ltiContextEntity = contextId == null ? null : ltiContextRepository.findById(contextId).orElse(null);
            boolean fresh = ltiContextEntity == null ? !isParticipantSyncStale(experiment) : isParticipantSyncFresh(ltiContextEntity);

            if (fresh) {
                UUID batchId = UUID.randomUUID();
                prepareParticipation(experimentId, securedInfo, batchId);

                return LmsUserBatchStatusDto.builder()
                    .batchId(batchId)
                    .status(LmsUserBatchStatus.COMPLETED)
                    .build();
            }

            if (contextId != null) {
                // reuse whichever batch is already in flight for this LTI context instead of
                // creating a second, independently-tracked row for what is the same underlying
                // refresh
                Optional<LmsUserBatchProcessing> inProgress = lmsUserBatchProcessingRepository.findFirstByContextIdAndStatus(contextId, LmsUserBatchStatus.IN_PROGRESS);

                if (inProgress.isPresent()) {
                    return LmsUserBatchStatusDto.builder()
                        .batchId(inProgress.get().getBatchId())
                        .status(LmsUserBatchStatus.IN_PROGRESS)
                        .build();
                }
            }

            UUID batchId = UUID.randomUUID();

            lmsUserBatchProcessingRepository.save(
                LmsUserBatchProcessing.builder()
                    .batchId(batchId)
                    .contextId(contextId)
                    .status(LmsUserBatchStatus.IN_PROGRESS)
                    .build()
            );

            return LmsUserBatchStatusDto.builder()
                .batchId(batchId)
                .status(LmsUserBatchStatus.IN_PROGRESS)
                .build();
        } finally {
            if (contextId != null) {
                releaseRosterSyncLock(contextId);
            }
        }
    }

    private boolean isParticipantSyncStale(Experiment experiment) {
        return experiment == null || !isParticipantSyncFresh(experiment.getLtiContextEntity());
    }

    @Override
    public Optional<LmsUserBatchStatusDto> getPrepareParticipationStatus(UUID batchId) {
        return lmsUserBatchProcessingRepository.findByBatchId(batchId)
            .map(
                lmsUserBatchProcessing -> LmsUserBatchStatusDto.builder()
                    .batchId(lmsUserBatchProcessing.getBatchId())
                    .status(lmsUserBatchProcessing.getStatus())
                    .message(lmsUserBatchProcessing.getMessage())
                    .build()
            );
    }

    @Override
    @Transactional
    public List<Participant> changeParticipant(Map<Participant, ParticipantDto> map, Long experimentId, SecuredInfo securedInfo) {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);
        List<Long> publishedExperimentAssignmentIds = calculatedPublishedAssignmentIds(experimentId, securedInfo, experiment.getCreatedBy());
        List<Participant> participants = new ArrayList<>();
        boolean dataExportOutdated = false;

        for (Map.Entry<Participant, ParticipantDto> entry : map.entrySet()) {
            Participant participantToChange = entry.getKey();
            ParticipantDto participantDto = entry.getValue();

            // a participant who agreed and submitted work is in the latest data export; withdrawing
            // themselves, or being removed by the instructor, leaves it out of date
            if (!dataExportOutdated
                    && BooleanUtils.isTrue(participantToChange.getConsent())
                    && BooleanUtils.isNotTrue(participantDto.getConsent())
                    && submissionRepository.existsByParticipant_IdAndDateSubmittedNotNull(participantToChange.getParticipantId())) {
                dataExportOutdated = true;
            }

            // If they had consent, and now they don't have, we change the dateRevoked to now.
            // In any other case, we leave the date as it is. Ignoring any value in the PUT
            if (participantToChange.getConsent() != null
                    && (BooleanUtils.isTrue(participantToChange.getConsent()) || (BooleanUtils.isFalse(participantToChange.getConsent()) && participantToChange.getDateRevoked() == null))
                    && BooleanUtils.isNotTrue(participantDto.getConsent())) {
                participantToChange.setDateGiven(null);
                participantToChange.setDateRevoked(Timestamp.valueOf(LocalDateTime.now()));
                participantToChange.setSource(ParticipationTypes.REVOKED);
            }

            // update non-consented to consented; reset revoked date; set source to experiment type
            if (BooleanUtils.isNotTrue(participantToChange.getConsent()) && BooleanUtils.isTrue(participantDto.getConsent())) {
                participantToChange.setDateGiven(Timestamp.valueOf(LocalDateTime.now()));
                participantToChange.setDateRevoked(null);
                participantToChange.setSource(experiment.getParticipationType());
            }

            participantToChange.setConsent(participantDto.getConsent());

            // NOTE: we do this... but this will be updated in the next GET participants with the real data and dropped will be overwritten.
            if (participantDto.getDropped() != null) {
                participantToChange.setDropped(participantDto.getDropped());
            }

            // We don't allow changing the group (manually) once the participant has submitted -
            // including to a single-version assignment, unlike hasParticipantSubmitted's
            // "started" semantics (see hasAnyParticipantSubmission's own comment)
            if (!hasAnyParticipantSubmission(participantToChange, publishedExperimentAssignmentIds)) {
                Group group = participantDto.getGroupId() != null ? groupRepository.findByUuid(participantDto.getGroupId()) : null;

                if (group != null && experiment.getExperimentId().equals(group.getExperiment().getExperimentId())) {
                    participantToChange.setGroup(group);
                } else {
                    participantToChange.setGroup(null);
                }
            }

            if (participantToChange.getSource() == null) {
                participantToChange.setSource(experiment.getParticipationType());
            }

            participants.add(participantToChange);
        }

        if (dataExportOutdated) {
            markDataExportOutdated(experimentId);
        }

        return participantRepository.saveAll(participants);
    }

    @Override
    @Transactional
    public Participant changeConsent(ParticipantDto participantDto, SecuredInfo securedInfo, Long experimentId) throws ParticipantAlreadyStartedException, ExperimentNotMatchingException, ParticipantNotMatchingException {
        Participant participant = participantRepository.findByUuid(participantDto.getParticipantId())
            .orElseThrow(() -> new ParticipantNotMatchingException(TextConstants.PARTICIPANT_NOT_MATCHING));

        // a consent answer comes from the consent assignment's launch, or - only as a first answer -
        // from the consent form shown before an assignment launched while consent was still pending
        if (!Strings.CS.equals(participant.getLtiUserEntity().getUserKey(), securedInfo.getUserId())
                || (!BooleanUtils.isTrue(securedInfo.getConsent()) && !isConsentPending(participant.getExperiment(), participant))) {
            return participant;
        }

        if (BooleanUtils.isTrue(participant.getConsent()) && BooleanUtils.isFalse(participantDto.getConsent())) {
            // user is changing consent from true to false, set source = REVOKED
            participant.setSource(ParticipationTypes.REVOKED);
        }

        if (BooleanUtils.isFalse(participant.getConsent())
                && participant.getDateRevoked() != null
                && participant.getSource() != ParticipationTypes.REVOKED
                && BooleanUtils.isFalse(participantDto.getConsent())) {
            // the participant was left out for submitting before answering, which sets a revoked
            // date without an answer; declining now is their answer, so record it as one
            participant.setDateGiven(null);
            participant.setDateRevoked(Timestamp.valueOf(LocalDateTime.now()));
            participant.setSource(ParticipationTypes.REVOKED);
        }

        // Don't allow changing consent to true if participant has submitted a response and previously not consented
        if (hasParticipantSubmitted(participant, calculatedPublishedAssignmentIds(experimentId, securedInfo, participant.getExperiment().getCreatedBy()))
                && BooleanUtils.isFalse(participant.getConsent())
                && BooleanUtils.isTrue(participantDto.getConsent())) {
            throw new ParticipantAlreadyStartedException("Participant has already started experiment, consent cannot be changed to given");
        }

        // We only edit the consent here.
        participantDto.setDropped(participant.getDropped());

        if (participant.getGroup() == null) {
            participantDto.setGroupId(null);
        } else {
            participantDto.setGroupId(participant.getGroup().getUuid());
        }

        List<Participant> changedParticipants = changeParticipant(Collections.singletonMap(participant, participantDto), experimentId, securedInfo);

        // update experiment as started
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);

        if (experiment == null) {
            throw new ExperimentNotMatchingException(String.format("No experiment with ID: '%s' found.", experimentId));
        }

        // one statement, like a launch's start (see AssignmentServiceImpl.launchAssignment): when a
        // class consents as the experiment opens, saving the loaded experiment failed the version
        // check for every student but the first, and their consent with it
        if (!participant.isTestStudent() && !experiment.isStarted()) {
            experimentRepository.markStarted(experimentId, Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC)));

            if (entityManager.contains(experiment)) {
                entityManager.refresh(experiment);
            }
        }

        return changedParticipants.get(0);
    }

    /**
     * Marks the experiment's latest finished data export outdated, so it isn't downloaded as it is
     */
    private void markDataExportOutdated(Long experimentId) {
        experimentDataExportRepository.findTopByExperiment_ExperimentIdAndStatusInOrderByCreatedAtDesc(
                experimentId,
                List.of(ExperimentDataExportStatus.READY, ExperimentDataExportStatus.READY_ACKNOWLEDGED, ExperimentDataExportStatus.DOWNLOADED)
            )
            .ifPresent(experimentDataExport -> {
                experimentDataExport.setStatus(ExperimentDataExportStatus.OUTDATED);
                experimentDataExportRepository.save(experimentDataExport);
            });
    }

    @Override
    public Participant findParticipant(long experimentId, String userId) {
        int page = 0;
        PageRequest pageRequest = PageRequest.of(page, batchSize);
        List<Participant> participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);
        Participant found = null;

        while (CollectionUtils.isNotEmpty(participants) && found == null) {
            found = participants.stream()
                .filter(participant -> Strings.CS.equals(participant.getLtiUserEntity().getUserKey(), userId))
                .findFirst()
                .orElse(null);

            entityManager.flush();
            entityManager.clear();
            page++;
            pageRequest = PageRequest.of(page, batchSize);
            participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);
        }

        return found;
    }

    private List<Submission> findPublishedSubmissions(Participant participant, List<Long> publishedExperimentAssignmentIds) {
        return submissionRepository.findByParticipant_Id(participant.getParticipantId()).stream()
            .filter(submission -> publishedExperimentAssignmentIds.contains(submission.getAssessment().getTreatment().getAssignment().getAssignmentId()))
            .toList();
    }

    /**
     * Has the participant submitted a response to an assignment?
     *
     * true if:
     *
     * 1. has at least created a submission (viewed) a multi-version assignment
     *
     * false if none of the above and:
     *
     * 1. has only accessed and/or submitted to a single-version assignment
     *
     * @param participant
     * @param securedInfo
     * @return
     */
    // whether the participant has a submission on any assignment with more than one treatment,
    // published or not - hasParticipantSubmitted can only be true when this is
    private boolean hasMultiVersionSubmission(Participant participant) {
        return submissionRepository.findByParticipant_Id(participant.getParticipantId()).stream()
            .anyMatch(submission -> treatmentRepository.findByAssignment_AssignmentIdOrderByCondition_ConditionIdAsc(submission.getAssessment().getTreatment().getAssignment().getAssignmentId()).size() > 1);
    }

    private boolean hasParticipantSubmitted(Participant participant, List<Long> publishedExperimentAssignmentIds) {
        return
            // participant has at least viewed a multi-version assignment; consider it submitted
            CollectionUtils.isNotEmpty(
                findPublishedSubmissions(participant, publishedExperimentAssignmentIds).stream()
                    .filter(publishedSubmission -> treatmentRepository.findByAssignment_AssignmentIdOrderByCondition_ConditionIdAsc(publishedSubmission.getAssessment().getTreatment().getAssignment().getAssignmentId()).size() > 1)
                    .toList()
            );
    }

    // unlike hasParticipantSubmitted, this counts a submission to a single-version assignment too
    // (single-condition experiments only ever have single-version assignments, so that method
    // always returns false for them). Used to guard against ever reassigning/clearing a
    // participant's group once they have any recorded submission - doing so would silently
    // orphan that submission from the "expected" count, which is computed from current group
    // membership (see AssessmentServiceImpl.toDto), producing a nonsensical completed/expected
    // ratio like "1/0"
    private boolean hasAnyParticipantSubmission(Participant participant, List<Long> publishedExperimentAssignmentIds) {
        return CollectionUtils.isNotEmpty(findPublishedSubmissions(participant, publishedExperimentAssignmentIds));
    }

    @Override
    public List<Long> calculatedPublishedAssignmentIds(long experimentId, SecuredInfo securedInfo, LtiUserEntity createdBy) {
        LtiUserEntity apiUser = lmsApiUserFor(securedInfo, createdBy);

        // one request can ask several times (e.g. saving a consent answer checks whether the student
        // has started, updates the participant, then describes it): ask the LMS once per request
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        String requestKey = String.format("%s|%s|%s", PUBLISHED_ASSIGNMENT_IDS_ATTRIBUTE, experimentId, apiUser != null ? apiUser.getUserId() : null);

        if (request != null && request.getAttribute(requestKey, RequestAttributes.SCOPE_REQUEST) instanceof List<?> cached) {
            return cached.stream().map(Long.class::cast).collect(Collectors.toCollection(ArrayList::new));
        }

        List<Long> publishedAssignmentIds = lookUpPublishedAssignmentIds(experimentId, apiUser);

        if (request != null) {
            request.setAttribute(requestKey, List.copyOf(publishedAssignmentIds), RequestAttributes.SCOPE_REQUEST);
        }

        return publishedAssignmentIds;
    }

    // one listing of the course's LMS assignments, instead of a request per experiment assignment
    private List<Long> lookUpPublishedAssignmentIds(long experimentId, LtiUserEntity apiUser) {
        List<Assignment> assignments = assignmentRepository.findByExposure_Experiment_ExperimentId(experimentId);

        if (assignments.isEmpty()) {
            return new ArrayList<>();
        }

        Map<String, LmsAssignment> lmsAssignmentsById;

        try {
            Experiment experiment = assignments.get(0).getExposure().getExperiment();
            lmsAssignmentsById = CollectionUtils.emptyIfNull(apiClient.listAssignments(apiUser, experiment)).stream()
                .filter(lmsAssignment -> lmsAssignment.getId() != null)
                .collect(Collectors.toMap(LmsAssignment::getId, Function.identity(), (first, duplicate) -> first));
        } catch (Exception e) {
            // the LMS couldn't say: count them all as published, so the checks built on this list
            // (e.g. never regrouping a participant who has submitted) stay on the safe side
            log.warn(
                "Couldn't check in the LMS whether assignments in experiment ID: [{}] are published, as user ID: [{}]: {}. Treated all [{}] as published.",
                experimentId,
                apiUser != null ? apiUser.getUserId() : null,
                e.getMessage(),
                assignments.size()
            );

            return assignments.stream().map(Assignment::getAssignmentId).collect(Collectors.toCollection(ArrayList::new));
        }

        // not in the LMS any more: not published
        return assignments.stream()
            .filter(assignment -> {
                LmsAssignment lmsAssignment = lmsAssignmentsById.get(assignment.getLmsAssignmentId());

                return lmsAssignment != null && lmsAssignment.isPublished();
            })
            .map(Assignment::getAssignmentId)
            .collect(Collectors.toCollection(ArrayList::new));
    }

    // the experiment's creator may no longer have access to this course; an instructor working in
    // it right now does. Students have no LMS API token of their own, so their requests use the creator's.
    private LtiUserEntity lmsApiUserFor(SecuredInfo securedInfo, LtiUserEntity createdBy) {
        if (apiJwtService.isInstructorOrHigher(securedInfo)) {
            LtiUserEntity currentUser = ltiUserRepository.findFirstByUserKeyAndPlatformDeployment_KeyId(securedInfo.getUserId(), securedInfo.getPlatformDeploymentId());

            if (currentUser != null) {
                return currentUser;
            }
        }

        return createdBy;
    }

    @Override
    public HttpHeaders buildHeaders(UriComponentsBuilder ucBuilder, UUID experimentId, UUID participantId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(ucBuilder.path("/api/experiments/{experimentId}/participant/{participantId}")
                .buildAndExpand(experimentId, participantId).toUri());

        return headers;
    }

    private void setConsentToAll(Boolean consent, Long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        // apply to participants who already exist, instead of syncing the entire course
        // roster; a brand-new participant already gets the correct initial consent for the
        // current participation type at creation time (see buildAndSaveParticipant)
        int page = 0;
        PageRequest pageRequest = PageRequest.of(page, batchSize);
        List<Participant> participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);

        while (CollectionUtils.isNotEmpty(participants)) {
            for (Participant participant : participants) {
                // matches ParticipantConsentUtils.resetConsentIfExperimentNotStarted: only AUTO
                // (consent true) gets a date given; CONSENT (false) starts unanswered and MANUAL
                // (null) has no consent process, so neither has a date. A date given on an
                // unconsented participant read as an answered "do not agree" on the student's
                // consent page.
                participant.setConsent(consent);
                participant.setDateGiven(BooleanUtils.isTrue(consent) ? Timestamp.from(Instant.now()) : null);
                participant.setDateRevoked(null);
            }

            participantRepository.saveAll(participants);

            entityManager.flush();
            entityManager.clear();

            page++;
            pageRequest = PageRequest.of(page, batchSize);
            participants = participantRepository.findByExperiment_ExperimentId(experimentId, pageRequest);
        }
    }

    @Override
    @Transactional
    public void setAllToNull(Long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        setConsentToAll(null, experimentId);
    }

    @Override
    @Transactional
    public void setAllToTrue(Long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        setConsentToAll(true, experimentId);
    }

    @Override
    @Transactional
    public void setAllToFalse(Long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        setConsentToAll(false, experimentId);
    }

    @Override
    public boolean isConsentPending(long experimentId, SecuredInfo securedInfo) {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);
        Participant participant = participantRepository.findByExperiment_ExperimentIdAndLtiUserEntity_UserKey(experimentId, securedInfo.getUserId());

        if (!isConsentPending(experiment, participant)) {
            return false;
        }

        // the instructor chose not to show the form before assignments: a student answers it only
        // from the consent assignment
        if (!experiment.isShowConsentToPending()) {
            return false;
        }

        // only an experimentally manipulated assignment (more than one version) is held back for the
        // form: opening an "only one version" assignment, or any assignment of a single condition
        // experiment, doesn't make a student a non-participant, so they can still consent afterwards
        if (!isExperimentallyManipulated(experimentId, securedInfo.getLmsAssignmentId())) {
            return false;
        }

        // a student who has already opened an experimentally manipulated assignment went on without
        // the form, by skipping it or before it was asked for, and that launch left them out of the
        // study: the form isn't put before their assignments again (they can still open it
        // themselves, from the consent assignment)
        if (participant != null && hasMultiVersionSubmission(participant)) {
            return false;
        }

        // the form is only put before assignments once the instructor has published it in the LMS
        return isConsentAssignmentPublished(experiment, securedInfo);
    }

    private boolean isExperimentallyManipulated(long experimentId, String lmsAssignmentId) {
        if (lmsAssignmentId == null) {
            return false;
        }

        return assignmentRepository.findByExposure_Experiment_ExperimentIdAndLmsAssignmentId(experimentId, lmsAssignmentId)
            .map(assignment -> treatmentRepository.findByAssignment_AssignmentIdOrderByCondition_ConditionIdAsc(assignment.getAssignmentId()).size() > 1)
            .orElse(false);
    }

    private boolean isConsentAssignmentPublished(Experiment experiment, SecuredInfo securedInfo) {
        String lmsAssignmentId = experiment.getConsentDocument().getLmsAssignmentId();

        if (lmsAssignmentId == null) {
            // never created in the LMS, so students can't see it there
            return false;
        }

        try {
            return apiClient.listAssignment(lmsApiUserFor(securedInfo, experiment.getCreatedBy()), securedInfo.getLmsCourseId(), lmsAssignmentId)
                .map(LmsAssignment::isPublished)
                .orElse(false);
        } catch (Exception e) {
            // the LMS couldn't say: show the form, so a student isn't left out of the study
            // because of an LMS hiccup
            log.warn(
                "Couldn't check in the LMS whether the consent assignment of experiment ID: [{}] is published: {}. Treated it as published.",
                experiment.getExperimentId(),
                e.getMessage()
            );

            return true;
        }
    }

    // participant is null for a student with no participant record yet, who hasn't answered either
    private boolean isConsentPending(Experiment experiment, Participant participant) {
        if (experiment == null || experiment.getParticipationType() != ParticipationTypes.CONSENT || experiment.getConsentDocument() == null) {
            return false;
        }

        return participant == null || !hasAnsweredConsent(participant);
    }

    @Override
    public boolean hasAnsweredConsent(Participant participant) {
        if (participant.getConsent() == null) {
            return false;
        }

        return BooleanUtils.isTrue(participant.getConsent())
            ? participant.getDateGiven() != null && participant.getSource() == ParticipationTypes.CONSENT
            : participant.getDateRevoked() != null && participant.getSource() == ParticipationTypes.REVOKED;
    }

    @Override
    public void postConsentSubmission(Participant participant, SecuredInfo securedInfo) throws ConnectionException, DataServiceException, TerracottaConnectorException {
        // need the assignment and the iss configuration
        PlatformDeployment platformDeployment = participant.getExperiment().getPlatformDeployment();
        Experiment experiment = participant.getExperiment();
        LtiToken ltiTokenScore = advantageAgsService.getToken(LtiAgsScope.SCORES, platformDeployment);
        LtiToken ltiTokenResults = advantageAgsService.getToken(LtiAgsScope.RESULTS, platformDeployment);
        Score score = consentScore(participant);
        String lineItemKey = experiment.getLtiContextEntity().getContextId() + "|" + experiment.getConsentDocument().getResourceLinkId();
        String knownLineItemId = consentLineItemIds.get(lineItemKey);

        if (knownLineItemId != null) {
            try {
                advantageAgsService.postScore(ltiTokenScore, ltiTokenResults, experiment.getLtiContextEntity(), knownLineItemId, score);
                return;
            } catch (ConnectionException e) {
                // the line item may have been replaced in the LMS: look it up again below
                consentLineItemIds.remove(lineItemKey);
                log.info("Posting the consent score to the remembered line item failed for experiment ID: [{}]; looking the line item up again", experiment.getExperimentId());
            }
        }

        // find the right id to pass based on the assignment
        LtiToken ltiToken = advantageAgsService.getToken(LtiAgsScope.LINEITEMS, experiment.getPlatformDeployment());
        // find the right id to pass based on the assignment
        LineItems lineItems = advantageAgsService.getLineItems(ltiToken, experiment.getLtiContextEntity());

        Optional<LineItem> lineItem = lineItems.getLineItemList().stream()
            .filter(li -> Strings.CS.equals(li.getResourceLinkId(), participant.getExperiment().getConsentDocument().getResourceLinkId()))
            .findFirst();

        if (lineItem.isEmpty()) {
            // if we couldn't find lineitem, try to get the resource link id anew
            // (This is needed because the resourceLinkId for a consent assignment
            // wasn't accurately assigned previously. Eventually this can be removed.)
            lineItem = fixConsentAssignmentResourceLinkId(securedInfo, experiment, lineItems, lineItem);
        }

        if (lineItem.isEmpty()) {
            throw new DataServiceException("Error 136: The assignment is not linked to any LMS assignment");
        }

        advantageAgsService.postScore(ltiTokenScore, ltiTokenResults, experiment.getLtiContextEntity(), lineItem.get().getId(), score);
        // keyed by the resource link the line item was found by (fixConsentAssignmentResourceLinkId may have just corrected it)
        consentLineItemIds.put(experiment.getLtiContextEntity().getContextId() + "|" + experiment.getConsentDocument().getResourceLinkId(), lineItem.get().getId());
    }

    private Score consentScore(Participant participant) {
        Score score = new Score();
        score.setUserId(participant.getLtiUserEntity().getUserKey());
        // Score the consent submission as 100% and let the platform scale the grade to the max number of points.
        score.setScoreGiven(1F);
        score.setScoreMaximum(1F);
        score.setActivityProgress("Completed");
        score.setGradingProgress("FullyGraded");
        score.setTimestamp(new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").format(new Date()));

        return score;
    }

    /**
     * This is needed because the resourceLinkId for a consent assignment wasn't
     * accurately assigned previous to the fix in TCOTA-430. Eventually this can be
     * removed.
     *
     * @param securedInfo
     * @param platformDeployment
     * @param experiment
     * @param lineItems
     * @param lineItem
     * @return
     * @throws DataServiceException
          * @throws TerracottaConnectorException
          */
         private Optional<LineItem> fixConsentAssignmentResourceLinkId(SecuredInfo securedInfo, Experiment experiment, LineItems lineItems, Optional<LineItem> lineItem)
                 throws DataServiceException, TerracottaConnectorException {

        try {
            log.warn(
                    "Could not find line item for experiment {} consent assignment. Going to use "
                            + "LMS API to try to figure out the right resourceLinkId. This is only "
                            + "for an older issue with setting the resourceLinkId correctly so this "
                            + "should NEVER happen with new experiments.",
                    experiment.getExperimentId());
            LtiUserEntity instructorUser = experiment.getCreatedBy();
            Optional<? extends LmsAssignment> consentAssignment = apiClient.listAssignment(instructorUser, securedInfo.getLmsCourseId(), experiment.getConsentDocument().getLmsAssignmentId());

            if (consentAssignment.isPresent()) {
                String jwtTokenAssignment = consentAssignment.get().getSecureParams();
                String resourceLinkId = apiJwtService.unsecureToken(jwtTokenAssignment, experiment.getPlatformDeployment()).get("lti_assignment_id").toString();
                lineItem = lineItems.getLineItemList().stream()
                    .filter(li -> li.getResourceLinkId()
                    .equals(resourceLinkId))
                    .findFirst();

                // If we now have a lineitem, save it with the consent document
                if (lineItem.isPresent()) {
                    log.info("Updating the resourceLinkId to {} for the consent assignment of experiment {}", resourceLinkId, experiment.getExperimentId());
                    experiment.getConsentDocument().setResourceLinkId(resourceLinkId);
                    consentDocumentRepository.save(experiment.getConsentDocument());
                }
            }
        } catch (ApiException e) {
            throw new DataServiceException("Error 136: The assignment is not linked to any LMS assignment");
        }

        return lineItem;
    }

    @Override
    @Transactional
    public Participant handleExperimentParticipant(Experiment experiment, SecuredInfo securedInfo)
            throws GroupNotMatchingException, ParticipantNotMatchingException, ParticipantNotUpdatedException, AssignmentNotMatchingException,
                    ExperimentNotMatchingException, TerracottaConnectorException {
        Participant participant = participantRepository.findByExperiment_ExperimentIdAndLtiUserEntity_UserKey(experiment.getExperimentId(), securedInfo.getUserId());

        if (participant == null) {
            // brand-new participant: create directly from the current LTI launch instead of
            // syncing the entire course roster just to add one record
            participant = createParticipantFromLaunch(experiment, securedInfo);

            if (participant == null) {
                // launch's LtiUserEntity couldn't be resolved (shouldn't normally happen):
                // fall back to a full roster refresh
                refreshParticipants(experiment.getExperimentId());
                participant = findParticipant(experiment.getExperimentId(), securedInfo.getUserId());

                if (participant == null) {
                    throw new ParticipantNotMatchingException(TextConstants.PARTICIPANT_NOT_MATCHING);
                }

                // get managed entity
                participant = participantRepository.findById(participant.getId()).get();
            }
        } else if ((BooleanUtils.isTrue(participant.getConsent()) && participant.getGroup() == null)
                || BooleanUtils.isTrue(participant.getDropped())) {
            // an active LTI launch already proves the participant is currently enrolled, so
            // repair their state directly instead of syncing the entire course roster
            resetParticipantConsentIfExperimentNotStarted(experiment, participant);
        }

        if (BooleanUtils.isTrue(participant.getDropped())) {
            participant.setDropped(false);
        }

        // 1. Check if the student has the consent signed. If not, set it as no participant
        handleInitialConsent(experiment, participant, securedInfo);

        // 2. Check if the student is in a group (and if not assign it to the right one if consent is true)
        if (BooleanUtils.isTrue(participant.getConsent()) && participant.getGroup() == null) {
            participant.setGroup(groupParticipantService.nextGroup(experiment));
        }

        return participantRepository.save(participant);
    }

    /**
     * Sets participant consent if any of the following are true:
     *
     * 1. Particpation type is "auto"
     * 2. Experiment is not a single condition
     * 3. Participant has not submitted to an assignment (per conditions in hasParticipantSubmitted method)
     *
     * @param experiment
     * @param participant
     */
    private void handleInitialConsent(Experiment experiment, Participant participant, SecuredInfo securedInfo) {
        if (participant.getConsent() == null || (!participant.getConsent() && participant.getDateRevoked() == null)) {
            if (ParticipationTypes.AUTO.equals(experiment.getParticipationType())) {
                participant.setConsent(true);
                participant.setDateGiven(Timestamp.from(Instant.now()));

                return;
            }

            // asking the LMS which assignments are published costs one API call per assignment,
            // and only matters for a participant who has viewed a multi-version assignment - check
            // that from the database first (this runs on every student launch and view)
            if (!hasMultiVersionSubmission(participant)) {
                return;
            }

            List<Long> publishedExperimentAssignmentIds = calculatedPublishedAssignmentIds(experiment.getExperimentId(), securedInfo, experiment.getCreatedBy());

            if (!hasParticipantSubmitted(participant, publishedExperimentAssignmentIds)) {
                // participant has no submissions
                return;
            }

            participant.setConsent(false);
            participant.setDateRevoked(Timestamp.from(Instant.now()));
        }
    }

}
