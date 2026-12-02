package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncAsyncServiceImplTest {

    @Mock private ApplicationEventPublisher applicationEventPublisher;

    private LmsGradeSyncAsyncServiceImpl service;

    @BeforeEach
    void beforeEach() {
        service = new LmsGradeSyncAsyncServiceImpl(applicationEventPublisher);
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
    void testPublishesOneSubmission() {
        service.sendLater(submission(42L), true);

        verify(applicationEventPublisher).publishEvent(new LmsGradeSyncEvent(List.of(new LmsGradeSyncEvent.Grade(42L, 42L, 7L)), true));
    }

    @Test
    void testPublishesEachSubmissionOnce() {
        Submission first = submission(1L);

        service.sendLater(List.of(first, submission(2L), first), false);

        verify(applicationEventPublisher).publishEvent(new LmsGradeSyncEvent(List.of(new LmsGradeSyncEvent.Grade(1L, 1L, 7L), new LmsGradeSyncEvent.Grade(2L, 2L, 7L)), false));
    }

    @Test
    void testPublishesNothingWithoutSubmissions() {
        service.sendLater(List.of(), false);

        verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
    }

}
