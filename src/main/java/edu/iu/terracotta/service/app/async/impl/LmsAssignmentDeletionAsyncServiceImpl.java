package edu.iu.terracotta.service.app.async.impl;

import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import edu.iu.terracotta.dao.model.event.LmsAssignmentDeletionEvent;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;
import edu.iu.terracotta.service.app.async.LmsAssignmentDeletionAsyncService;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class LmsAssignmentDeletionAsyncServiceImpl implements LmsAssignmentDeletionAsyncService {

    private final ApplicationEventPublisher applicationEventPublisher;

    @Override
    public void deleteLater(List<LmsAssignmentDeletion> deletions) {
        if (deletions.isEmpty()) {
            return;
        }

        applicationEventPublisher.publishEvent(new LmsAssignmentDeletionEvent(List.copyOf(deletions)));
    }

}
