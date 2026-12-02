package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import edu.iu.Terracotta;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.service.app.LmsGradeSyncSender;
import edu.iu.terracotta.service.app.async.LmsGradeSyncAsyncService;

/**
 * The real event wiring: a grade queued in a transaction is sent in the background once it
 * commits, and never when it rolls back.
 */
@SpringBootTest(
    classes = Terracotta.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
        "server.ssl.enabled=false",
        "aws.enabled=false",
        "lti13.demoMode=false",
        // an isolated in-memory database - this test must never touch a real one
        "spring.datasource.url=jdbc:h2:mem:lms-grade-sync-after-commit-test;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=sa",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
@ActiveProfiles("test")
class LmsGradeSyncAfterCommitTest {

    private static KeyPair keyPair;

    @Autowired private LmsGradeSyncAsyncService lmsGradeSyncAsyncService;
    @Autowired private PlatformTransactionManager transactionManager;

    @MockitoBean private LmsGradeSyncSender lmsGradeSyncSender;

    @BeforeAll
    static void generateKeyPair() throws GeneralSecurityException {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(2048);
        keyPair = keyPairGenerator.generateKeyPair();
    }

    @DynamicPropertySource
    static void registerSigningKeys(DynamicPropertyRegistry registry) {
        registry.add("oicd.privatekey", () -> pem("PRIVATE KEY", keyPair.getPrivate().getEncoded()));
        registry.add("oicd.publickey", () -> pem("PUBLIC KEY", keyPair.getPublic().getEncoded()));
    }

    private static String pem(String type, byte[] der) {
        String base64 = Base64.getEncoder().encodeToString(der);
        StringBuilder pem = new StringBuilder("-----BEGIN ").append(type).append("-----\n");

        for (int i = 0; i < base64.length(); i += 64) {
            pem.append(base64, i, Math.min(i + 64, base64.length())).append('\n');
        }

        return pem.append("-----END ").append(type).append("-----\n").toString();
    }

    @BeforeEach
    void beforeEach() {
        reset(lmsGradeSyncSender);
    }

    private static Submission submission(long id) {
        return submission(id, id);
    }

    // one of a student's attempts: the participant's ID, with assessment 7
    private static Submission submission(long id, long participantId) {
        Submission submission = mock(Submission.class);
        Participant participant = mock(Participant.class);
        Assessment assessment = mock(Assessment.class);
        when(submission.getSubmissionId()).thenReturn(id);
        when(submission.getParticipant()).thenReturn(participant);
        when(submission.getAssessment()).thenReturn(assessment);
        when(participant.getParticipantId()).thenReturn(participantId);
        when(assessment.getAssessmentId()).thenReturn(7L);

        return submission;
    }

    @Test
    void testSendsOnceTheTransactionCommits() throws Exception {
        Submission submission = submission(42L);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {
            lmsGradeSyncAsyncService.sendLater(submission, true);

            // still inside the transaction: nothing is sent yet
            try {
                verify(lmsGradeSyncSender, after(300).never()).send(anyLong(), anyBoolean());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        verify(lmsGradeSyncSender, timeout(5000)).send(42L, true);
    }

    @Test
    void testDoesntSendWhenTheTransactionRollsBack() throws Exception {
        Submission submission = submission(43L);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {
            lmsGradeSyncAsyncService.sendLater(submission, true);
            status.setRollbackOnly();
        });

        verify(lmsGradeSyncSender, after(1000).never()).send(anyLong(), anyBoolean());
    }

    // saving one student on the grading page: the submissions update and each attempt's report
    // all queue a send, and the student's grade goes to the LMS once
    @Test
    void testSendsAStudentsGradeOnceForChangesInSeparateTransactions() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> lmsGradeSyncAsyncService.sendLater(submission(358L, 1347L), false));
        transaction.executeWithoutResult(status -> lmsGradeSyncAsyncService.sendLater(submission(358L, 1347L), false));
        transaction.executeWithoutResult(status -> lmsGradeSyncAsyncService.sendLater(submission(326L, 1347L), false));

        verify(lmsGradeSyncSender, timeout(5000)).send(anyLong(), eq(false));
        verify(lmsGradeSyncSender, after(3000).times(1)).send(anyLong(), anyBoolean());
    }

    @Test
    void testSendsRightAwayWithoutATransaction() throws Exception {
        lmsGradeSyncAsyncService.sendLater(submission(44L), false);

        verify(lmsGradeSyncSender, timeout(5000)).send(44L, false);
    }

}
