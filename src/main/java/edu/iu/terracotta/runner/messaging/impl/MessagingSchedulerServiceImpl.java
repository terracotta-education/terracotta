package edu.iu.terracotta.runner.messaging.impl;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import edu.iu.terracotta.dao.entity.messaging.container.MessageContainer;
import edu.iu.terracotta.dao.entity.messaging.message.Message;
import edu.iu.terracotta.dao.model.enums.FeatureType;
import edu.iu.terracotta.dao.model.enums.messaging.MessageStatus;
import edu.iu.terracotta.dao.repository.messaging.container.MessageContainerRepository;
import edu.iu.terracotta.dao.repository.messaging.message.MessageConfigurationRepository;
import edu.iu.terracotta.dao.repository.messaging.message.MessageRepository;
import edu.iu.terracotta.runner.messaging.MessagingSchedulerService;
import edu.iu.terracotta.runner.messaging.model.MessagingScheduleMessage;
import edu.iu.terracotta.runner.messaging.model.MessagingScheduleResult;
import edu.iu.terracotta.service.app.FeatureService;
import edu.iu.terracotta.service.app.messaging.MessageConversationService;
import edu.iu.terracotta.service.app.messaging.MessageEmailService;
import edu.iu.terracotta.service.app.notification.LmsReauthorizationNotificationService;
import edu.iu.terracotta.utils.LmsAuthorizationUtils;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@SuppressWarnings({"PMD.GuardLogStatement"})
public class MessagingSchedulerServiceImpl implements MessagingSchedulerService {

    private final MessageContainerRepository messageContainerRepository;
    private final MessageConfigurationRepository messageConfigurationRepository;
    private final MessageRepository messageRepository;
    private final FeatureService featureService;
    private final MessageConversationService messageConversationService;
    private final MessageEmailService messageEmailService;
    private final LmsReauthorizationNotificationService lmsReauthorizationNotificationService;
    private final TransactionTemplate requiresNew;

    public MessagingSchedulerServiceImpl(MessageContainerRepository messageContainerRepository, MessageConfigurationRepository messageConfigurationRepository,
            MessageRepository messageRepository, FeatureService featureService, MessageConversationService messageConversationService,
            MessageEmailService messageEmailService, LmsReauthorizationNotificationService lmsReauthorizationNotificationService,
            PlatformTransactionManager transactionManager) {
        this.messageContainerRepository = messageContainerRepository;
        this.messageConfigurationRepository = messageConfigurationRepository;
        this.messageRepository = messageRepository;
        this.featureService = featureService;
        this.messageConversationService = messageConversationService;
        this.messageEmailService = messageEmailService;
        this.lmsReauthorizationNotificationService = lmsReauthorizationNotificationService;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNew.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * Deliberately not one transaction. Sending a message can take minutes, and one transaction
     * around the whole run held every lock it took (lti_user rows included) until the last message
     * was sent. A failure that rolled it back also put every message it had already sent back to
     * READY, so the next run sent them again. Claiming, each message's send, and each container's
     * status commit on their own instead.
     */
    @Override
    public Optional<MessagingScheduleResult> send() {
        List<ClaimedMessage> claimedMessages = requiresNew.execute(status -> claimDueMessages());

        if (CollectionUtils.isEmpty(claimedMessages)) {
            return Optional.empty();
        }

        List<MessagingScheduleMessage> processed = new ArrayList<>();
        Set<Long> containerIds = new LinkedHashSet<>();

        for (ClaimedMessage claimedMessage : claimedMessages) {
            MessagingScheduleMessage processedMessage = process(claimedMessage.messageId());

            if (processedMessage != null) {
                processed.add(processedMessage);
            }

            containerIds.add(claimedMessage.containerId());
        }

        processContainerStatuses(containerIds);

        return Optional.of(MessagingScheduleResult.builder().processed(processed).build());
    }

    /**
     * Marks each due READY message PROCESSING, committed before any of them is sent, so nothing
     * that fails later can put a message back to READY to be sent again. A claim only succeeds
     * while the message is still READY, so two runs can't both take the same message.
     */
    private List<ClaimedMessage> claimDueMessages() {
        List<Message> messagesMarkedReadyToSend = messageRepository.findAllByContainer_Configuration_StatusAndConfiguration_Status(
            MessageStatus.PUBLISHED,
            MessageStatus.READY
        );

        return CollectionUtils.emptyIfNull(messagesMarkedReadyToSend).stream()
            .filter(messageReadyToSend -> featureService.isFeatureEnabled(FeatureType.MESSAGING, messageReadyToSend.getPlatformDeployment().getKeyId()))
            .filter(
                messageMarkedReadyToSend -> {
                    // get the current time for the given offset
                    Instant now = Instant.now().minus(messageMarkedReadyToSend.getSendAtTimestampOffset(), ChronoUnit.MINUTES);

                    // adjust UTC sendAt time by timezone offset to get correct time for comparison
                    Instant adjustedSendAt = messageMarkedReadyToSend.getConfiguration()
                        .getSendAt()
                        .toInstant()
                        .minus(messageMarkedReadyToSend.getSendAtTimestampOffset(), ChronoUnit.MINUTES);

                    return adjustedSendAt.isBefore(now) || adjustedSendAt.equals(now);
                }
            )
            .filter(messageReadyToSend -> messageConfigurationRepository.updateStatusIfCurrent(messageReadyToSend.getId(), MessageStatus.READY, MessageStatus.PROCESSING) == 1)
            .map(messageReadyToSend -> new ClaimedMessage(messageReadyToSend.getId(), messageReadyToSend.getContainer().getId()))
            .toList();
    }

    /**
     * Sends one claimed message in its own transaction, so its locks are held only while it sends,
     * and its failure or rollback leaves the other messages' outcomes committed.
     *
     * @return null when the message was not sent because messaging is no longer enabled
     */
    private MessagingScheduleMessage process(long messageId) {
        MessagingScheduleMessage processedMessage = MessagingScheduleMessage.builder()
            .beginAt(Timestamp.valueOf(LocalDateTime.now()))
            .messageId(messageId)
            .build();

        try {
            return Boolean.TRUE.equals(requiresNew.execute(status -> sendClaimed(messageId, processedMessage))) ? processedMessage : null;
        } catch (RuntimeException e) {
            // the send's transaction didn't commit (e.g. a failed flush left it rollback-only), which
            // undid its outcome; it may have reached students already, so mark it ERROR rather than
            // leave it PROCESSING
            log.error("Messaging scheduler processing message ID: [{}] could not save its outcome", messageId, e);
            processedMessage.addError(e.getMessage());
            processedMessage.setFinishedAt(Timestamp.valueOf(LocalDateTime.now()));

            try {
                requiresNew.executeWithoutResult(status -> messageConfigurationRepository.updateStatus(messageId, MessageStatus.ERROR));
            } catch (RuntimeException statusException) {
                log.error("Messaging scheduler could not mark message ID: [{}] as ERROR", messageId, statusException);
            }

            return processedMessage;
        }
    }

    private boolean sendClaimed(long messageId, MessagingScheduleMessage processedMessage) {
        Optional<Message> claimedMessage = messageRepository.findById(messageId);

        if (claimedMessage.isEmpty()) {
            log.warn("Messaging scheduler message ID: [{}] no longer exists; it will not be sent", messageId);

            return false;
        }

        Message messageReadyToSend = claimedMessage.get();
        log.info("Messaging scheduler processing [{}] message ID: [{}]", messageReadyToSend.getConfiguration().getType(), messageId);

        if (!featureService.isFeatureEnabled(FeatureType.MESSAGING, messageReadyToSend.getPlatformDeployment().getKeyId())) {
            // messaging feature is not enabled for this organization; mark container as unpublished and do not process message
            log.warn("Messaging feature is not enabled for platform deployment key ID: [{}]; message ID: [{}] will not be sent",
                messageReadyToSend.getPlatformDeployment().getKeyId(),
                messageId
            );
            messageReadyToSend.getConfiguration().setStatus(MessageStatus.UNPUBLISHED);
            messageReadyToSend.getContainer().getConfiguration().setStatus(MessageStatus.UNPUBLISHED);
            messageContainerRepository.save(messageReadyToSend.getContainer());

            return false;
        }

        processedMessage.setSendAt(messageReadyToSend.getConfiguration().getSendAt());
        MessageStatus outcome;

        switch (messageReadyToSend.getConfiguration().getType()) {
            case CONVERSATION:
                try {
                    messageConversationService.send(messageReadyToSend);
                    outcome = MessageStatus.SENT;
                } catch (Exception e) {
                    processedMessage.addError(e.getMessage());
                    outcome = MessageStatus.ERROR;
                    log.error("Messaging scheduler processing conversation message ID: [{}] encountered an error", messageId, e);
                    notifyIfReauthorizationNeeded(messageReadyToSend, e);
                }

                break;
            case EMAIL:
                try {
                    // deepcode ignore Ssrf: MessageEmailServiceImpl only fetches attachment URLs on the platform LMS host, other sends go to SES
                    messageEmailService.send(messageReadyToSend);
                    outcome = MessageStatus.SENT;
                } catch (Exception e) {
                    processedMessage.addError(e.getMessage());
                    outcome = MessageStatus.ERROR;
                    log.error("Messaging scheduler processing email message ID: [{}] encountered an error", messageId, e);
                    notifyIfReauthorizationNeeded(messageReadyToSend, e);
                }

                break;
            default:
                String error = String.format("Messaging scheduler processing email message ID: [%s] encountered an error: Invalid message type: [%s]",
                        messageId,
                        messageReadyToSend.getConfiguration().getType());
                log.error(error);

                processedMessage.addError(error);
                outcome = MessageStatus.ERROR;
        }

        // updated by ID: the send flushes and clears the persistence context between recipient
        // batches (see MessageSendServiceImpl.getRecipients), which detaches messageReadyToSend
        messageConfigurationRepository.updateStatus(messageId, outcome);

        processedMessage.setFinishedAt(Timestamp.valueOf(LocalDateTime.now()));
        log.info("Messaging scheduler processing message ID: [{}] complete.", messageId);

        return true;
    }

    // each container in its own transaction, read fresh so it sees every message's committed status
    private void processContainerStatuses(Set<Long> containerIds) {
        containerIds.forEach(
            containerId -> {
                try {
                    requiresNew.executeWithoutResult(
                        status -> messageContainerRepository.findById(containerId)
                            .filter(messageContainer -> MessageStatus.PUBLISHED == messageContainer.getConfiguration().getStatus())
                            .ifPresent(this::processContainerStatus)
                    );
                } catch (RuntimeException e) {
                    log.error("Messaging scheduler could not update the status of message container ID: [{}]", containerId, e);
                }
            }
        );
    }

    private void processContainerStatus(MessageContainer messageContainer) {
        // a DISABLED message ("include a message for this treatment" turned off) will
        // never be sent; it shouldn't block the container from being marked SENT
        boolean isAllSent = messageContainer.getMessages().stream()
            .allMatch(message -> message.getStatus() == MessageStatus.SENT || message.getStatus() == MessageStatus.DISABLED);

        if (isAllSent) {
            // all messages sent successfully; update group to SENT status
            messageContainer.getConfiguration().setStatus(MessageStatus.SENT);
            messageContainerRepository.save(messageContainer);

            return;
        }

        boolean isAnyError = messageContainer.getMessages().stream()
            .anyMatch(message -> message.getStatus() == MessageStatus.ERROR);

        if (isAnyError) {
            // a messages send error occurred; update group to ERROR status
            messageContainer.getConfiguration().setStatus(MessageStatus.ERROR);
            messageContainerRepository.save(messageContainer);
        }
    }

    // a scheduled send runs with nobody watching, and a dead LMS token fails every send as this
    // owner until they relaunch Terracotta - so tell them rather than only logging it
    private void notifyIfReauthorizationNeeded(Message message, Exception e) {
        if (!LmsAuthorizationUtils.isAuthorizationFailure(e)) {
            return;
        }

        String subject = message.getConfiguration() != null ? message.getConfiguration().getSubject() : null;
        String failedWork = StringUtils.isBlank(subject)
            ? "a scheduled Terracotta message could not be sent"
            : String.format("your scheduled Terracotta message \"%s\" could not be sent", subject);

        lmsReauthorizationNotificationService.notifyReauthorizationNeeded(message.getOwner(), failedWork);
    }

    private record ClaimedMessage(long messageId, long containerId) { }

}
