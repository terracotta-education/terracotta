package edu.iu.terracotta.service.app.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.service.app.SubmissionService;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncSenderImplTest {

    @Mock private SubmissionRepository submissionRepository;
    @Mock private SubmissionService submissionService;

    private LmsGradeSyncSenderImpl sender;

    @BeforeEach
    void beforeEach() {
        sender = new LmsGradeSyncSenderImpl(submissionRepository, submissionService);
    }

    @Test
    void testSendsTheCurrentGrade() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);

        sender.send(42L, true);

        verify(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);
    }

    @Test
    void testSendsNothingForADeletedSubmission() throws Exception {
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(null);

        sender.send(42L, true);

        verify(submissionService, never()).sendSubmissionGradeToLmsWithLti(any(), anyBoolean());
    }

    @Test
    void testRethrowsAConnectionFailure() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new ConnectionException("Read timed out")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertThrows(ConnectionException.class, () -> sender.send(42L, true));
    }

    @Test
    void testRethrowsAnIoFailure() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new IOException("Connection reset")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertThrows(IOException.class, () -> sender.send(42L, true));
    }

    @Test
    void testOnlyLogsFailuresTryingAgainCantFix() throws Exception {
        Submission submission = mock(Submission.class);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);

        for (Exception failure : new Exception[] {
            new DataServiceException("Error 136: The assignment is not linked to any LMS assignment"),
            new ApiException("bad request"),
            new TerracottaConnectorException("no connector")
        }) {
            doThrow(failure).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

            assertDoesNotThrow(() -> sender.send(42L, true));
        }
    }

}
