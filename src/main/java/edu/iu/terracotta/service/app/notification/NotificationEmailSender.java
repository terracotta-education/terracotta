package edu.iu.terracotta.service.app.notification;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.model.enums.LmsConnector;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.RawMessage;
import software.amazon.awssdk.services.ses.model.SendRawEmailRequest;

/**
 * Sends Terracotta's own notices to a single user (not the messaging feature's emails) as HTML
 * through SES. Failures are logged, never thrown: a notice must not break the work it reports on.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@SuppressWarnings("PMD.GuardLogStatement")
public class NotificationEmailSender {

    public static final String SUPPORT_EMAIL = "info@terracotta.education";

    private final JavaMailSender javaMailSender;
    // the app's @Async pool, not the scheduler's (also an Executor)
    @Qualifier("taskExecutor")
    private final Executor taskExecutor;

    // one client for every email: it's thread safe, and keeps its connections between sends
    private volatile SesClient sesClient;

    @Value("${app.messaging.email.from:no-reply@mail.terracotta.education}")
    private String from;

    @Value("${aws.ses.region:us-east-2}")
    private String awsRegion;

    /**
     * @param purpose a few words for the log lines, e.g. "experiment copy failure"
     * @return whether the email was handed to SES
     */
    public boolean sendHtml(LtiUserEntity recipient, String subject, String htmlBody, String purpose) {
        if (recipient == null || StringUtils.isBlank(recipient.getEmail())) {
            log.warn("Not sending a {} email to user ID: [{}] - no email address", purpose, recipient != null ? recipient.getUserId() : null);
            return false;
        }

        return send(recipient.getUserId(), recipient.getEmail(), subject, htmlBody, purpose);
    }

    /**
     * Like sendHtml, but sends in the background so the caller doesn't wait on SES. The recipient
     * is read here, in the caller's thread, so no entity is used from another thread.
     *
     * @return completes with whether the email was handed to SES
     */
    public CompletableFuture<Boolean> sendHtmlLater(LtiUserEntity recipient, String subject, String htmlBody, String purpose) {
        if (recipient == null || StringUtils.isBlank(recipient.getEmail())) {
            log.warn("Not sending a {} email to user ID: [{}] - no email address", purpose, recipient != null ? recipient.getUserId() : null);
            return CompletableFuture.completedFuture(false);
        }

        Long userId = recipient.getUserId();
        String email = recipient.getEmail();

        try {
            return CompletableFuture.supplyAsync(() -> send(userId, email, subject, htmlBody, purpose), taskExecutor);
        } catch (RejectedExecutionException e) {
            log.error("Not sending a {} email to user ID: [{}] - the background pool is full", purpose, userId, e);

            return CompletableFuture.completedFuture(false);
        }
    }

    private boolean send(Long userId, String email, String subject, String htmlBody, String purpose) {
        try {
            String sender = String.format("Terracotta <%s>", from);

            MimeMessageHelper emailMessage = new MimeMessageHelper(javaMailSender.createMimeMessage(), false, "UTF-8");
            emailMessage.setFrom(sender);
            emailMessage.setTo(email);
            emailMessage.setSubject(subject);
            emailMessage.setText(htmlBody, true);
            emailMessage.getMimeMessage().saveChanges();

            ByteArrayOutputStream messageOutputStream = new ByteArrayOutputStream();
            emailMessage.getMimeMessage().writeTo(messageOutputStream);

            sesClient().sendRawEmail(
                SendRawEmailRequest.builder()
                    .destinations(List.of(email))
                    .rawMessage(
                        RawMessage.builder()
                            .data(SdkBytes.fromByteArray(messageOutputStream.toByteArray()))
                            .build()
                    )
                    .source(sender)
                    .build()
            );

            log.info("Sent a {} email to user ID: [{}]", purpose, userId);

            return true;
        } catch (Exception e) {
            log.error("Error sending a {} email to user ID: [{}]", purpose, userId, e);

            return false;
        }
    }

    private SesClient sesClient() {
        SesClient client = sesClient;

        if (client != null) {
            return client;
        }

        synchronized (this) {
            if (sesClient == null) {
                sesClient = SesClient.builder()
                    .region(Region.of(awsRegion))
                    .build();
            }

            return sesClient;
        }
    }

    @PreDestroy
    void closeSesClient() {
        if (sesClient != null) {
            sesClient.close();
        }
    }

    /** The recipient's display name, HTML-escaped for a greeting, or "Instructor" when unknown. */
    public static String greetingName(LtiUserEntity recipient) {
        return HtmlUtils.htmlEscape(StringUtils.defaultIfBlank(recipient != null ? recipient.getDisplayName() : null, "Instructor"));
    }

    /** The name of the recipient's LMS, e.g. "Canvas", or "LMS" when it has no name people would know. */
    public static String lmsName(LtiUserEntity recipient) {
        LmsConnector connector = recipient != null && recipient.getPlatformDeployment() != null ? recipient.getPlatformDeployment().getLmsConnector() : null;

        return connector != null && connector.isNamedLms() ? connector.title() : "LMS";
    }

    public static String supportLinkHtml() {
        return String.format("<a href=\"mailto:%s\">%s</a>", SUPPORT_EMAIL, SUPPORT_EMAIL);
    }

}
