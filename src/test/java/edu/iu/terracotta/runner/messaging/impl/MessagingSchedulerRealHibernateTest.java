package edu.iu.terracotta.runner.messaging.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import edu.iu.Terracotta;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiContextEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.ToolDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.enums.LmsConnector;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiContextRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiUserRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.PlatformDeploymentRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.ToolDeploymentRepository;
import edu.iu.terracotta.dao.entity.Condition;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Group;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainer;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainerConfiguration;
import edu.iu.terracotta.dao.entity.messaging.log.MessageLog;
import edu.iu.terracotta.dao.entity.messaging.message.Message;
import edu.iu.terracotta.dao.entity.messaging.message.MessageConfiguration;
import edu.iu.terracotta.dao.model.enums.FeatureType;
import edu.iu.terracotta.dao.model.enums.messaging.MessageProcessingStatus;
import edu.iu.terracotta.dao.model.enums.messaging.MessageStatus;
import edu.iu.terracotta.dao.model.enums.messaging.MessageType;
import edu.iu.terracotta.dao.repository.ConditionRepository;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.ExposureRepository;
import edu.iu.terracotta.dao.repository.GroupRepository;
import edu.iu.terracotta.dao.repository.messaging.container.MessageContainerRepository;
import edu.iu.terracotta.dao.repository.messaging.log.MessageLogRepository;
import edu.iu.terracotta.dao.repository.messaging.message.MessageConfigurationRepository;
import edu.iu.terracotta.dao.repository.messaging.message.MessageRepository;
import edu.iu.terracotta.exceptions.messaging.MessageSendEmailException;
import edu.iu.terracotta.runner.messaging.MessagingSchedulerService;
import edu.iu.terracotta.runner.messaging.model.MessagingScheduleResult;
import edu.iu.terracotta.service.app.FeatureService;
import edu.iu.terracotta.service.app.messaging.MessageConversationService;
import edu.iu.terracotta.service.app.messaging.MessageEmailService;

/**
 * The scheduler's transactions against real Hibernate and H2. The sends themselves are mocked,
 * but each writes a message log the way the real ones do, and the failing one loses an optimistic
 * lock check on a student's lti_user row (a launch saved it meanwhile), which is what left the
 * whole run rollback-only before.
 */
@SpringBootTest(
    classes = Terracotta.class,
    properties = {
        "aws.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:messaging-scheduler-it;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=sa",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
@ActiveProfiles("test")
class MessagingSchedulerRealHibernateTest {

    @Autowired private PlatformDeploymentRepository platformDeploymentRepository;
    @Autowired private ToolDeploymentRepository toolDeploymentRepository;
    @Autowired private LtiContextRepository ltiContextRepository;
    @Autowired private LtiUserRepository ltiUserRepository;
    @Autowired private ExperimentRepository experimentRepository;
    @Autowired private ExposureRepository exposureRepository;
    @Autowired private ConditionRepository conditionRepository;
    @Autowired private GroupRepository groupRepository;
    @Autowired private ExposureGroupConditionRepository exposureGroupConditionRepository;
    @Autowired private MessageContainerRepository messageContainerRepository;
    @Autowired private MessageRepository messageRepository;
    @Autowired private MessageConfigurationRepository messageConfigurationRepository;
    @Autowired private MessageLogRepository messageLogRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private MessagingSchedulerService messagingSchedulerService;

    @MockitoBean private FeatureService featureService;
    @MockitoBean private MessageConversationService messageConversationService;
    @MockitoBean private MessageEmailService messageEmailService;

    private long keyId;
    private long studentId;
    private long containerId;
    private long conversationMessageId;
    private long emailMessageId;

    @BeforeEach
    void seed() {
        PlatformDeployment platformDeployment = platformDeploymentRepository.saveAndFlush(
            PlatformDeployment.builder()
                .iss("https://issuer.example.org")
                .clientId(UUID.randomUUID().toString())
                .oidcEndpoint("https://issuer.example.org/oidc")
                .enableAutomaticDeployments(false)
                .lmsConnector(LmsConnector.CANVAS)
                .build()
        );
        ToolDeployment toolDeployment = toolDeploymentRepository.saveAndFlush(
            ToolDeployment.builder().ltiDeploymentId(UUID.randomUUID().toString()).platformDeployment(platformDeployment).build()
        );
        LtiContextEntity ltiContextEntity = ltiContextRepository.saveAndFlush(
            LtiContextEntity.builder().contextKey(UUID.randomUUID().toString()).toolDeployment(toolDeployment).build()
        );
        LtiUserEntity owner = ltiUserRepository.saveAndFlush(
            LtiUserEntity.builder().userKey(UUID.randomUUID().toString()).lmsUserId("owner-lms").platformDeployment(platformDeployment).build()
        );
        LtiUserEntity student = ltiUserRepository.saveAndFlush(
            LtiUserEntity.builder().userKey(UUID.randomUUID().toString()).platformDeployment(platformDeployment).build()
        );
        Experiment experiment = experimentRepository.saveAndFlush(
            Experiment.builder().platformDeployment(platformDeployment).ltiContextEntity(ltiContextEntity).title("Experiment").build()
        );
        Exposure exposure = exposureRepository.saveAndFlush(Exposure.builder().experiment(experiment).title("Exposure 1").build());
        Condition condition = conditionRepository.saveAndFlush(Condition.builder().experiment(experiment).name("Condition 1").defaultCondition(true).build());
        Group group = groupRepository.saveAndFlush(Group.builder().experiment(experiment).name("Group 1").build());
        ExposureGroupCondition exposureGroupCondition = exposureGroupConditionRepository.saveAndFlush(
            ExposureGroupCondition.builder().exposure(exposure).group(group).condition(condition).build()
        );

        MessageContainer container = MessageContainer.builder().exposure(exposure).owner(owner).build();
        container.setConfiguration(MessageContainerConfiguration.builder().container(container).status(MessageStatus.PUBLISHED).build());
        container = messageContainerRepository.saveAndFlush(container);

        keyId = platformDeployment.getKeyId();
        studentId = student.getUserId();
        containerId = container.getId();
        conversationMessageId = saveReadyMessage(container, exposureGroupCondition, MessageType.CONVERSATION);
        emailMessageId = saveReadyMessage(container, exposureGroupCondition, MessageType.EMAIL);

        // only for this seed's deployment, so READY messages other tests left behind stay out of the run
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, keyId)).thenReturn(true);
    }

    private long saveReadyMessage(MessageContainer container, ExposureGroupCondition exposureGroupCondition, MessageType type) {
        Message message = Message.builder().container(container).exposureGroupCondition(exposureGroupCondition).build();
        message.setConfiguration(
            MessageConfiguration.builder()
                .message(message)
                .type(type)
                .status(MessageStatus.READY)
                .sendAt(Timestamp.from(Instant.now().minusSeconds(600)))
                .build()
        );

        return messageRepository.saveAndFlush(message).getId();
    }

    private void logSent(Message message) {
        messageLogRepository.save(
            MessageLog.builder()
                .message(message)
                .recipient(ltiUserRepository.findById(studentId).orElseThrow())
                .status(MessageProcessingStatus.SENT)
                .build()
        );
    }

    private MessageStatus statusOf(long messageId) {
        return messageConfigurationRepository.findByMessage_Id(messageId).orElseThrow().getStatus();
    }

    @Test
    void aMessageWhoseSendFailsDoesNotRevertAnotherMessageAlreadySent() throws Exception {
        doAnswer(invocation -> {
            logSent(invocation.getArgument(0));

            return null;
        }).when(messageConversationService).send(any(Message.class));
        doAnswer(invocation -> {
            // the job's copy of the student goes stale: a launch saves the same row meanwhile
            LtiUserEntity jobCopy = ltiUserRepository.findById(studentId).orElseThrow();
            TransactionTemplate launch = new TransactionTemplate(transactionManager);
            launch.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            launch.executeWithoutResult(status -> {
                LtiUserEntity launchCopy = ltiUserRepository.findById(studentId).orElseThrow();
                launchCopy.setLoginAt(Timestamp.from(Instant.now()));
                ltiUserRepository.saveAndFlush(launchCopy);
            });
            logSent(invocation.getArgument(0));

            // so the job's own flush fails its version check, and the send's catch swallows it,
            // but the transaction it ran in is now rollback-only
            try {
                jobCopy.setLmsUserId("s1");
                ltiUserRepository.saveAndFlush(jobCopy);
            } catch (ObjectOptimisticLockingFailureException e) {
                throw new MessageSendEmailException("email boom", e);
            }

            return null;
        }).when(messageEmailService).send(any(Message.class));

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(2, result.get().getProcessed().size());
        // the conversation's SENT status and its log were committed on their own
        assertEquals(MessageStatus.SENT, statusOf(conversationMessageId));
        assertEquals(1, messageLogRepository.findAllByMessage_Id(conversationMessageId).size());
        // the failed email is ERROR, not READY, so the next run won't send it again
        assertEquals(MessageStatus.ERROR, statusOf(emailMessageId));
        assertEquals(MessageStatus.ERROR, messageContainerRepository.findById(containerId).orElseThrow().getConfiguration().getStatus());

        // and a second run finds nothing to send
        assertTrue(messagingSchedulerService.send().isEmpty());
    }

    @Test
    void theClaimOnlyTakesAMessageThatIsStillReady() {
        assertEquals(1, messageConfigurationRepository.updateStatusIfCurrent(conversationMessageId, MessageStatus.READY, MessageStatus.PROCESSING));
        // a second claimer, e.g. an overlapping run, gets nothing
        assertEquals(0, messageConfigurationRepository.updateStatusIfCurrent(conversationMessageId, MessageStatus.READY, MessageStatus.PROCESSING));
        assertEquals(MessageStatus.PROCESSING, statusOf(conversationMessageId));
    }

    @Test
    void settingTheLmsUserIdDoesNotFailALaunchSavingTheSameUser() {
        LtiUserEntity launchCopy = ltiUserRepository.findById(studentId).orElseThrow();
        int versionBefore = launchCopy.getVersion();

        assertEquals(1, ltiUserRepository.setLmsUserIdIfNull(studentId, "s1"));
        // only while it has none
        assertEquals(0, ltiUserRepository.setLmsUserIdIfNull(studentId, "s2"));

        LtiUserEntity updated = ltiUserRepository.findById(studentId).orElseThrow();
        assertEquals("s1", updated.getLmsUserId());
        assertEquals(versionBefore, updated.getVersion());

        // a launch holding a copy loaded before the update still saves without a version conflict
        launchCopy.setLoginAt(Timestamp.from(Instant.now()));
        launchCopy.setLmsUserId("s1");
        ltiUserRepository.saveAndFlush(launchCopy);
    }

    @Test
    void aStaleSaveOfTheUserIsWhatFailedBefore() {
        LtiUserEntity first = ltiUserRepository.findById(studentId).orElseThrow();
        LtiUserEntity second = ltiUserRepository.findById(studentId).orElseThrow();
        first.setLoginAt(Timestamp.from(Instant.now()));
        ltiUserRepository.saveAndFlush(first);

        second.setLmsUserId("s1");
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> ltiUserRepository.saveAndFlush(second));
        assertNull(ltiUserRepository.findById(studentId).orElseThrow().getLmsUserId());
    }

}
