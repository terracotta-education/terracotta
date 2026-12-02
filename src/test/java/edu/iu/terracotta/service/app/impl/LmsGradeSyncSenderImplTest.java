package edu.iu.terracotta.service.app.impl;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Participant;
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

    // one of participant 1347's attempts at assessment 7
    private static Submission attempt(long id) {
        Submission submission = mock(Submission.class);
        Participant participant = mock(Participant.class);
        Assessment assessment = mock(Assessment.class);
        lenient().when(submission.getSubmissionId()).thenReturn(id);
        lenient().when(submission.getParticipant()).thenReturn(participant);
        lenient().when(submission.getAssessment()).thenReturn(assessment);
        lenient().when(participant.getParticipantId()).thenReturn(1347L);
        lenient().when(assessment.getAssessmentId()).thenReturn(7L);

        return submission;
    }

    // the LMS keeps one grade per student, worked out across their attempts: it goes with their
    // latest submitted attempt, whichever attempt changed
    @Test
    void testSendsTheStudentsLatestSubmittedAttempt() throws Exception {
        Submission changedAttempt = attempt(326L);
        Submission latestAttempt = attempt(358L);
        when(submissionRepository.findBySubmissionId(326L)).thenReturn(changedAttempt);
        when(submissionRepository.findByParticipant_IdAndAssessment_AssessmentIdAndDateSubmittedNotNullOrderByDateSubmitted(1347L, 7L))
            .thenReturn(List.of(changedAttempt, latestAttempt));

        sender.send(326L, false);

        verify(submissionService).sendSubmissionGradeToLmsWithLti(latestAttempt, false);
        verify(submissionService, never()).sendSubmissionGradeToLmsWithLti(changedAttempt, false);
    }

    @Test
    void testSendsAnAttemptThatWasNeverSubmittedAsItIs() throws Exception {
        Submission openAttempt = attempt(400L);
        when(submissionRepository.findBySubmissionId(400L)).thenReturn(openAttempt);
        when(submissionRepository.findByParticipant_IdAndAssessment_AssessmentIdAndDateSubmittedNotNullOrderByDateSubmitted(1347L, 7L))
            .thenReturn(List.of());

        sender.send(400L, false);

        verify(submissionService).sendSubmissionGradeToLmsWithLti(openAttempt, false);
    }

    @Test
    void testSendsTheCurrentGrade() throws Exception {
        Submission submission = attempt(42L);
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
        Submission submission = attempt(42L);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new ConnectionException("Read timed out")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertThrows(ConnectionException.class, () -> sender.send(42L, true));
    }

    @Test
    void testRethrowsAnIoFailure() throws Exception {
        Submission submission = attempt(42L);
        when(submissionRepository.findBySubmissionId(42L)).thenReturn(submission);
        doThrow(new IOException("Connection reset")).when(submissionService).sendSubmissionGradeToLmsWithLti(submission, true);

        assertThrows(IOException.class, () -> sender.send(42L, true));
    }

    @Test
    void testOnlyLogsFailuresTryingAgainCantFix() throws Exception {
        Submission submission = attempt(42L);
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
