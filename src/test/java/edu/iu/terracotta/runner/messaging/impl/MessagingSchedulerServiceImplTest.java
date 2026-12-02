package edu.iu.terracotta.runner.messaging.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.UnexpectedRollbackException;

import edu.iu.terracotta.base.BaseTest;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainer;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainerConfiguration;
import edu.iu.terracotta.dao.entity.messaging.message.Message;
import edu.iu.terracotta.dao.entity.messaging.message.MessageConfiguration;
import edu.iu.terracotta.dao.model.enums.FeatureType;
import edu.iu.terracotta.dao.model.enums.messaging.MessageStatus;
import edu.iu.terracotta.dao.model.enums.messaging.MessageType;
import edu.iu.terracotta.dao.repository.messaging.container.MessageContainerRepository;
import edu.iu.terracotta.dao.repository.messaging.message.MessageConfigurationRepository;
import edu.iu.terracotta.dao.repository.messaging.message.MessageRepository;
import edu.iu.terracotta.exceptions.messaging.MessageSendConversationException;
import edu.iu.terracotta.exceptions.messaging.MessageSendEmailException;
import edu.iu.terracotta.runner.messaging.model.MessagingScheduleResult;
import edu.iu.terracotta.service.app.FeatureService;
import edu.iu.terracotta.service.app.messaging.MessageConversationService;
import edu.iu.terracotta.service.app.messaging.MessageEmailService;
import edu.iu.terracotta.service.app.notification.LmsReauthorizationNotificationService;
import edu.iu.terracotta.connectors.generic.exceptions.LmsOAuthException;

public class MessagingSchedulerServiceImplTest extends BaseTest {

    private static final long KEY_ID = 42L;

    @Mock private MessageContainerRepository messageContainerRepository;
    @Mock private MessageConfigurationRepository messageConfigurationRepository;
    @Mock private MessageRepository messageRepository;
    @Mock private FeatureService featureService;
    @Mock private MessageConversationService messageConversationService;
    @Mock private MessageEmailService messageEmailService;
    @Mock private LmsReauthorizationNotificationService lmsReauthorizationNotificationService;
    @Mock private PlatformTransactionManager transactionManager;

    private MessagingSchedulerServiceImpl messagingSchedulerService;
    private AtomicLong nextId;
    private Map<Long, Message> messagesById;
    private Map<Long, MessageContainer> containersById;
    private List<TransactionStatus> transactions;

    @BeforeEach
    public void beforeEach() {
        MockitoAnnotations.openMocks(this);

        setup();

        messagingSchedulerService = new MessagingSchedulerServiceImpl(
            messageContainerRepository,
            messageConfigurationRepository,
            messageRepository,
            featureService,
            messageConversationService,
            messageEmailService,
            lmsReauthorizationNotificationService,
            transactionManager
        );

        nextId = new AtomicLong(1L);
        messagesById = new HashMap<>();
        containersById = new HashMap<>();
        transactions = new ArrayList<>();

        // each transaction the service starts gets its own status, so a test can tell them apart
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> {
            TransactionStatus transaction = mock(TransactionStatus.class);
            transactions.add(transaction);

            return transaction;
        });
        when(messageContainerRepository.save(any(MessageContainer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(messageContainerRepository.findById(anyLong())).thenAnswer(invocation -> Optional.ofNullable(containersById.get(invocation.<Long>getArgument(0))));
        when(messageRepository.findById(anyLong())).thenAnswer(invocation -> Optional.ofNullable(messagesById.get(invocation.<Long>getArgument(0))));
        // the status updates write straight to the row; apply them to the test's entity the same way
        when(messageConfigurationRepository.updateStatusIfCurrent(anyLong(), any(MessageStatus.class), any(MessageStatus.class))).thenAnswer(invocation -> {
            Message message = messagesById.get(invocation.<Long>getArgument(0));

            if (message == null || message.getStatus() != invocation.getArgument(1)) {
                return 0;
            }

            message.getConfiguration().setStatus(invocation.getArgument(2));

            return 1;
        });
        when(messageConfigurationRepository.updateStatus(anyLong(), any(MessageStatus.class))).thenAnswer(invocation -> {
            Message message = messagesById.get(invocation.<Long>getArgument(0));

            if (message == null) {
                return 0;
            }

            message.getConfiguration().setStatus(invocation.getArgument(1));

            return 1;
        });
    }

    private MessageContainer buildContainer(MessageStatus status) {
        MessageContainer container = MessageContainer.builder()
            .configuration(MessageContainerConfiguration.builder().status(status).build())
            .build();
        container.setId(nextId.getAndIncrement());
        containersById.put(container.getId(), container);

        return container;
    }

    /**
     * Builds a real Message/MessageConfiguration graph (so status mutations made by production code
     * are visible through the entity's own transient getters), spying only getPlatformDeployment()
     * since exercising the real exposureGroupCondition -> condition -> experiment chain isn't needed here.
     */
    private Message buildMessage(MessageContainer container, MessageStatus status, MessageType type, Timestamp sendAt, int offsetMinutes, long keyId) {
        MessageConfiguration configuration = MessageConfiguration.builder()
            .status(status)
            .type(type)
            .sendAt(sendAt)
            .sendAtTimezoneOffset(offsetMinutes)
            .build();

        Message message = Message.builder()
            .configuration(configuration)
            .container(container)
            .build();
        message.setId(nextId.getAndIncrement());

        Message spyMessage = spy(message);
        doReturn(PlatformDeployment.builder().keyId(keyId).build()).when(spyMessage).getPlatformDeployment();

        container.getMessages().add(spyMessage);
        messagesById.put(spyMessage.getId(), spyMessage);

        return spyMessage;
    }

    @Test
    public void testSendReturnsEmptyWhenFeatureDisabled() {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(false);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isEmpty());
        assertEquals(MessageStatus.READY, message.getConfiguration().getStatus());
        verify(messageConfigurationRepository, never()).updateStatusIfCurrent(anyLong(), any(), any());
        verify(messageContainerRepository, never()).save(any());
        verifyNoInteractions(messageConversationService, messageEmailService);
    }

    @Test
    public void testSendReturnsEmptyWhenOutsideTimeWindow() {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        // sendAt in the future; not yet due to be sent
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().plusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isEmpty());
        assertEquals(MessageStatus.READY, message.getConfiguration().getStatus());
        verify(messageConfigurationRepository, never()).updateStatusIfCurrent(anyLong(), any(), any());
        verify(messageContainerRepository, never()).save(any());
    }

    @Test
    public void testSendIncludesMessageWhenAdjustedSendAtExactlyEqualsNow() throws Exception {
        Instant fixedNow = Instant.parse("2026-01-01T00:00:00Z");

        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(fixedNow), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result;

        try (MockedStatic<Instant> instantMock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            instantMock.when(Instant::now).thenReturn(fixedNow);

            result = messagingSchedulerService.send();
        }

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().size());
        assertEquals(MessageStatus.SENT, message.getConfiguration().getStatus());
        verify(messageConversationService, times(1)).send(message);
    }

    @Test
    public void testSendHappyPathConversationMarksContainerSent() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().size());
        assertTrue(result.get().getProcessed().get(0).getErrors() == null || result.get().getProcessed().get(0).getErrors().isEmpty());
        assertEquals(MessageStatus.SENT, message.getConfiguration().getStatus());
        assertEquals(MessageStatus.SENT, container.getConfiguration().getStatus());
        verify(messageConversationService, times(1)).send(message);
        verifyNoInteractions(messageEmailService);
        verify(messageContainerRepository, times(1)).save(container);
    }

    @Test
    public void testSendHappyPathEmailMarksContainerSent() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().size());
        assertEquals(MessageStatus.SENT, message.getConfiguration().getStatus());
        assertEquals(MessageStatus.SENT, container.getConfiguration().getStatus());
        verify(messageEmailService, times(1)).send(message);
        verifyNoInteractions(messageConversationService);
        verify(messageContainerRepository, times(1)).save(container);
    }

    @Test
    public void testSendConversationThrowsSetsErrorStatusAndErrorContainer() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        doThrow(new MessageSendConversationException("conversation boom", null)).when(messageConversationService).send(message);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().size());
        assertEquals(1, result.get().getProcessed().get(0).getErrors().size());
        assertEquals("conversation boom", result.get().getProcessed().get(0).getErrors().get(0));
        assertEquals(MessageStatus.ERROR, message.getConfiguration().getStatus());
        assertEquals(MessageStatus.ERROR, container.getConfiguration().getStatus());
        verify(messageContainerRepository, times(1)).save(container);
    }

    @Test
    public void testSendEmailThrowsSetsErrorStatusAndErrorContainer() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        doThrow(new MessageSendEmailException("email boom", null)).when(messageEmailService).send(message);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().get(0).getErrors().size());
        assertEquals("email boom", result.get().getProcessed().get(0).getErrors().get(0));
        assertEquals(MessageStatus.ERROR, message.getConfiguration().getStatus());
        assertEquals(MessageStatus.ERROR, container.getConfiguration().getStatus());
    }

    // a scheduled send runs with nobody watching - a dead LMS token must reach the owner somehow
    @Test
    public void testSendTellsTheOwnerWhenTheirLmsTokenNoLongerWorks() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        message.getConfiguration().setSubject("Week 3 reminder");
        doReturn(ltiUserEntity).when(message).getOwner();

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        doThrow(new MessageSendConversationException("conversation boom", new LmsOAuthException("invalid_grant"))).when(messageConversationService).send(message);

        messagingSchedulerService.send();

        assertEquals(MessageStatus.ERROR, message.getConfiguration().getStatus());
        verify(lmsReauthorizationNotificationService).notifyReauthorizationNeeded(ltiUserEntity, "your scheduled Terracotta message \"Week 3 reminder\" could not be sent");
    }

    @Test
    public void testSendDoesNotTellTheOwnerAboutOtherFailures() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        doThrow(new MessageSendEmailException("email boom", null)).when(messageEmailService).send(message);

        messagingSchedulerService.send();

        verifyNoInteractions(lmsReauthorizationNotificationService);
    }

    @Test
    public void testSendUnknownMessageTypeSetsErrorStatus() {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        // MessageType.NONE is the default configuration type and falls through to the switch's default branch
        Message message = buildMessage(container, MessageStatus.READY, MessageType.NONE, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().get(0).getErrors().size());
        assertTrue(result.get().getProcessed().get(0).getErrors().get(0).contains("Invalid message type"));
        assertEquals(MessageStatus.ERROR, message.getConfiguration().getStatus());
        assertEquals(MessageStatus.ERROR, container.getConfiguration().getStatus());
        verifyNoInteractions(messageConversationService, messageEmailService);
    }

    @Test
    public void testSendFeatureDisabledOnRecheckExcludesMessageAndUnpublishesContainer() {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        // first call (pre-filter) enabled, second call (defense-in-depth recheck) disabled
        when(featureService.isFeatureEnabled(eq(FeatureType.MESSAGING), eq(KEY_ID))).thenReturn(true, false);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertTrue(result.get().getProcessed().isEmpty());
        assertEquals(MessageStatus.UNPUBLISHED, message.getConfiguration().getStatus());
        assertEquals(MessageStatus.UNPUBLISHED, container.getConfiguration().getStatus());
        verify(messageContainerRepository, times(1)).save(container);
        verifyNoInteractions(messageConversationService, messageEmailService);
    }

    @Test
    public void testSendUsesTheMessageLoadedInItsOwnTransaction() throws Exception {
        // the copy from the claim's query belongs to a transaction that has already committed;
        // the send must use the one loaded in the message's own transaction
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message1 = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        Message message2 = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        Message freshMessage1 = spy(Message.builder().configuration(message1.getConfiguration()).container(container).build());
        Message freshMessage2 = spy(Message.builder().configuration(message2.getConfiguration()).container(container).build());
        doReturn(PlatformDeployment.builder().keyId(KEY_ID).build()).when(freshMessage1).getPlatformDeployment();
        doReturn(PlatformDeployment.builder().keyId(KEY_ID).build()).when(freshMessage2).getPlatformDeployment();

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message1, message2));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        when(messageRepository.findById(message1.getId())).thenReturn(Optional.of(freshMessage1));
        when(messageRepository.findById(message2.getId())).thenReturn(Optional.of(freshMessage2));

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(2, result.get().getProcessed().size());
        verify(messageConversationService, times(1)).send(freshMessage1);
        verify(messageConversationService, never()).send(message1);
        verify(messageEmailService, times(1)).send(freshMessage2);
        verify(messageEmailService, never()).send(message2);
        verify(messageConfigurationRepository).updateStatus(message1.getId(), MessageStatus.SENT);
        verify(messageConfigurationRepository).updateStatus(message2.getId(), MessageStatus.SENT);
    }

    @Test
    public void testSendSkipsAMessageDeletedAfterItWasClaimed() {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        when(messageRepository.findById(message.getId())).thenReturn(Optional.empty());

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertTrue(result.get().getProcessed().isEmpty());
        verifyNoInteractions(messageConversationService, messageEmailService);
    }

    @Test
    public void testSendClaimsOnlyMessagesStillReady() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        // read as READY, but another run claims it before this run's claim reaches the row
        Message takenByAnotherRun = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message, takenByAnotherRun));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        when(messageConfigurationRepository.updateStatusIfCurrent(takenByAnotherRun.getId(), MessageStatus.READY, MessageStatus.PROCESSING)).thenReturn(0);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().size());
        assertEquals(message.getId(), result.get().getProcessed().get(0).getMessageId());
        verify(messageConfigurationRepository).updateStatusIfCurrent(message.getId(), MessageStatus.READY, MessageStatus.PROCESSING);
        verify(messageConversationService).send(message);
        verifyNoInteractions(messageEmailService);
        verify(messageConfigurationRepository, never()).updateStatus(eq(takenByAnotherRun.getId()), any());
    }

    @Test
    public void testSendCommitsTheClaimBeforeSendingAndEachMessageSeparately() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message message1 = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        Message message2 = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message1, message2));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        messagingSchedulerService.send();

        // the claim, each message, and the container
        assertEquals(4, transactions.size());
        InOrder inOrder = inOrder(transactionManager, messageConfigurationRepository, messageConversationService, messageEmailService);
        inOrder.verify(messageConfigurationRepository).updateStatusIfCurrent(message1.getId(), MessageStatus.READY, MessageStatus.PROCESSING);
        inOrder.verify(messageConfigurationRepository).updateStatusIfCurrent(message2.getId(), MessageStatus.READY, MessageStatus.PROCESSING);
        inOrder.verify(transactionManager).commit(transactions.get(0));
        inOrder.verify(messageConversationService).send(message1);
        inOrder.verify(messageConfigurationRepository).updateStatus(message1.getId(), MessageStatus.SENT);
        inOrder.verify(transactionManager).commit(transactions.get(1));
        inOrder.verify(messageEmailService).send(message2);
        inOrder.verify(messageConfigurationRepository).updateStatus(message2.getId(), MessageStatus.SENT);
        inOrder.verify(transactionManager).commit(transactions.get(2));
    }

    @Test
    public void testSendFailingToCommitOneMessageKeepsAnotherMessageSent() throws Exception {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message sentMessage = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        Message failedMessage = buildMessage(container, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        List<TransactionStatus> failedTransaction = new ArrayList<>();

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(sentMessage, failedMessage));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        // the email send fails in a way that leaves its transaction rollback-only (e.g. a failed
        // flush), so that transaction's commit fails even though the error was caught
        doAnswer(invocation -> {
            failedTransaction.add(transactions.get(transactions.size() - 1));
            throw new MessageSendEmailException("email boom", null);
        }).when(messageEmailService).send(failedMessage);
        doAnswer(invocation -> {
            if (failedTransaction.contains(invocation.getArgument(0))) {
                // nothing written in it is kept
                failedMessage.getConfiguration().setStatus(MessageStatus.PROCESSING);
                throw new UnexpectedRollbackException("Transaction silently rolled back because it has been marked as rollback-only");
            }

            return null;
        }).when(transactionManager).commit(any());

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(2, result.get().getProcessed().size());
        // the message sent before the failure stays sent, so the next run won't send it again
        assertEquals(MessageStatus.SENT, sentMessage.getConfiguration().getStatus());
        verify(transactionManager).commit(transactions.get(1));
        verify(messageConfigurationRepository, never()).updateStatus(sentMessage.getId(), MessageStatus.READY);
        // and the failed one is marked ERROR, not left PROCESSING or put back to READY
        assertEquals(MessageStatus.ERROR, failedMessage.getConfiguration().getStatus());
        assertFalse(result.get().getProcessed().get(1).getErrors().isEmpty());
        assertEquals(MessageStatus.ERROR, container.getConfiguration().getStatus());
    }

    @Test
    public void testProcessContainerStatusesMixedStatusDoesNotSaveContainer() {
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message sentMessage = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        // second message in the same container is not due yet (never returned by the repository query);
        // it stays attached to the container with a non-terminal status
        buildMessage(container, MessageStatus.PROCESSING, MessageType.CONVERSATION, Timestamp.from(Instant.now().plusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(sentMessage));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(1, result.get().getProcessed().size());
        assertEquals(MessageStatus.SENT, sentMessage.getConfiguration().getStatus());
        assertEquals(MessageStatus.PUBLISHED, container.getConfiguration().getStatus());
        assertFalse(container.getMessages().stream().allMatch(m -> m.getStatus() == MessageStatus.SENT));
        verify(messageContainerRepository, never()).save(any());
    }

    @Test
    public void testProcessContainerStatusesDisabledSiblingDoesNotBlockSentStatus() {
        // a DISABLED sibling ("include a message for this treatment" turned off) never gets
        // sent and never returned by the repository query; it must not block the container
        // from being marked SENT once every other message in it has actually sent
        MessageContainer container = buildContainer(MessageStatus.PUBLISHED);
        Message sentMessage = buildMessage(container, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        buildMessage(container, MessageStatus.DISABLED, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(sentMessage));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(MessageStatus.SENT, sentMessage.getConfiguration().getStatus());
        assertEquals(MessageStatus.SENT, container.getConfiguration().getStatus());
        verify(messageContainerRepository, times(1)).save(container);
    }

    @Test
    public void testSendKeepsGoingWhenMarkingAnUncommittedMessageErrorAlsoFails() throws Exception {
        MessageContainer failedContainer = buildContainer(MessageStatus.PUBLISHED);
        MessageContainer sentContainer = buildContainer(MessageStatus.PUBLISHED);
        Message failedMessage = buildMessage(failedContainer, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        Message sentMessage = buildMessage(sentContainer, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        List<TransactionStatus> failedTransaction = new ArrayList<>();

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(failedMessage, sentMessage));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        // the email send leaves its transaction rollback-only, so its commit fails
        doAnswer(invocation -> {
            failedTransaction.add(transactions.get(transactions.size() - 1));
            throw new MessageSendEmailException("email boom", null);
        }).when(messageEmailService).send(failedMessage);
        doAnswer(invocation -> {
            if (failedTransaction.contains(invocation.getArgument(0))) {
                failedMessage.getConfiguration().setStatus(MessageStatus.PROCESSING);
                throw new UnexpectedRollbackException("Transaction silently rolled back because it has been marked as rollback-only");
            }

            return null;
        }).when(transactionManager).commit(any());
        // the ERROR outcome written inside the failed send's transaction is undone by its rollback,
        // and the follow-up write marking it ERROR in a new transaction fails too (e.g. the database
        // is unreachable)
        long failedMessageId = failedMessage.getId();
        doAnswer(invocation -> {
            if (!failedTransaction.isEmpty() && transactions.get(transactions.size() - 1) != failedTransaction.get(0)) {
                throw new IllegalStateException("database down");
            }

            failedMessage.getConfiguration().setStatus(MessageStatus.ERROR);

            return 1;
        }).when(messageConfigurationRepository).updateStatus(failedMessageId, MessageStatus.ERROR);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(2, result.get().getProcessed().size());
        // the failed message is still reported, with the commit failure as its error
        assertEquals(failedMessage.getId(), result.get().getProcessed().get(0).getMessageId());
        assertEquals(List.of("email boom", "Transaction silently rolled back because it has been marked as rollback-only"), result.get().getProcessed().get(0).getErrors());
        assertTrue(result.get().getProcessed().get(0).getFinishedAt() != null);
        // once in the failed send's transaction, once more in its own
        verify(messageConfigurationRepository, times(2)).updateStatus(failedMessageId, MessageStatus.ERROR);
        // neither write stuck, so it is left PROCESSING (never back to READY to be sent again)
        assertEquals(MessageStatus.PROCESSING, failedMessage.getConfiguration().getStatus());
        // the claim, the failed send, the ERROR update, the other send, and two containers; the ERROR
        // update's transaction is rolled back and its failure doesn't escape the job
        assertEquals(6, transactions.size());
        verify(transactionManager).rollback(transactions.get(2));
        verify(transactionManager, never()).commit(transactions.get(2));
        // the message after it is still sent, and its container still updated
        assertEquals(sentMessage.getId(), result.get().getProcessed().get(1).getMessageId());
        verify(messageConversationService).send(sentMessage);
        assertEquals(MessageStatus.SENT, sentMessage.getConfiguration().getStatus());
        assertEquals(MessageStatus.SENT, sentContainer.getConfiguration().getStatus());
        verify(messageContainerRepository).save(sentContainer);
        // a container with a message still PROCESSING is neither SENT nor ERROR
        assertEquals(MessageStatus.PUBLISHED, failedContainer.getConfiguration().getStatus());
        verify(messageContainerRepository, never()).save(failedContainer);
    }

    @Test
    public void testSendKeepsUpdatingContainersWhenOneContainerUpdateFails() throws Exception {
        MessageContainer failingContainer = buildContainer(MessageStatus.PUBLISHED);
        MessageContainer otherContainer = buildContainer(MessageStatus.PUBLISHED);
        Message message1 = buildMessage(failingContainer, MessageStatus.READY, MessageType.CONVERSATION, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);
        Message message2 = buildMessage(otherContainer, MessageStatus.READY, MessageType.EMAIL, Timestamp.from(Instant.now().minusSeconds(600)), 0, KEY_ID);

        when(messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(MessageStatus.PUBLISHED, MessageStatus.READY))
            .thenReturn(List.of(message1, message2));
        when(featureService.isFeatureEnabled(FeatureType.MESSAGING, KEY_ID)).thenReturn(true);
        doThrow(new IllegalStateException("container save boom")).when(messageContainerRepository).save(failingContainer);

        Optional<MessagingScheduleResult> result = messagingSchedulerService.send();

        assertTrue(result.isPresent());
        assertEquals(2, result.get().getProcessed().size());
        assertTrue(result.get().getProcessed().stream().allMatch(processed -> processed.getErrors() == null || processed.getErrors().isEmpty()));
        assertEquals(MessageStatus.SENT, message1.getConfiguration().getStatus());
        assertEquals(MessageStatus.SENT, message2.getConfiguration().getStatus());
        // the claim, two messages, and two containers; the failing container's transaction is rolled back
        assertEquals(5, transactions.size());
        verify(messageContainerRepository).save(failingContainer);
        verify(transactionManager).rollback(transactions.get(3));
        verify(transactionManager, never()).commit(transactions.get(3));
        // the next container is still updated and committed
        verify(messageContainerRepository).save(otherContainer);
        assertEquals(MessageStatus.SENT, otherContainer.getConfiguration().getStatus());
        verify(transactionManager).commit(transactions.get(4));
    }

}
