package edu.iu.terracotta.service.app.async.impl;

import java.util.Collection;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;
import edu.iu.terracotta.service.app.async.LmsGradeSyncAsyncService;
import lombok.RequiredArgsConstructor;

/**
 * Only publishes the event: LmsGradeSyncEventListener sends the grades, so this service needs
 * nothing that depends on SubmissionService, which uses it.
 */
@Service
@RequiredArgsConstructor
public class LmsGradeSyncAsyncServiceImpl implements LmsGradeSyncAsyncService {

    private final ApplicationEventPublisher applicationEventPublisher;

    @Override
    public void sendLater(Submission submission, boolean student) {
        sendLater(List.of(submission), student);
    }

    @Override
    public void sendLater(Collection<Submission> submissions, boolean student) {
        List<LmsGradeSyncEvent.Grade> grades = submissions.stream()
            .map(submission -> new LmsGradeSyncEvent.Grade(
                submission.getSubmissionId(),
                submission.getParticipant().getParticipantId(),
                submission.getAssessment().getAssessmentId()
            ))
            .distinct()
            .toList();

        if (grades.isEmpty()) {
            return;
        }

        applicationEventPublisher.publishEvent(new LmsGradeSyncEvent(grades, student));
    }

}
