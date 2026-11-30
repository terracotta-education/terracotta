package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import edu.iu.terracotta.dao.model.event.LmsAssignmentDeletionEvent;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;

@ExtendWith(MockitoExtension.class)
class LmsAssignmentDeletionAsyncServiceImplTest {

    @Mock private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks private LmsAssignmentDeletionAsyncServiceImpl service;

    @Test
    void testPublishesTheDeletes() {
        LmsAssignmentDeletion deletion = new LmsAssignmentDeletion(7L, "course-1", "42", "Week 1", null);

        service.deleteLater(List.of(deletion));

        verify(applicationEventPublisher).publishEvent(new LmsAssignmentDeletionEvent(List.of(deletion)));
    }

    @Test
    void testPublishesNothingWithoutDeletes() {
        service.deleteLater(List.of());

        verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
    }

}
