package edu.iu.terracotta.service.app.async.impl;

import static org.mockito.Mockito.verify;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import edu.iu.terracotta.dao.model.event.LmsGradeSyncEvent;

@ExtendWith(MockitoExtension.class)
class LmsGradeSyncEventListenerTest {

    @Mock private LmsGradeSyncCoalescer lmsGradeSyncCoalescer;

    private LmsGradeSyncEventListener listener;

    @BeforeEach
    void beforeEach() {
        listener = new LmsGradeSyncEventListener(lmsGradeSyncCoalescer);
    }

    @Test
    void testQueuesEachGrade() {
        LmsGradeSyncEvent.Grade first = new LmsGradeSyncEvent.Grade(1L, 10L, 7L);
        LmsGradeSyncEvent.Grade second = new LmsGradeSyncEvent.Grade(2L, 20L, 7L);

        listener.handle(new LmsGradeSyncEvent(List.of(first, second), true));

        verify(lmsGradeSyncCoalescer).queue(first, true);
        verify(lmsGradeSyncCoalescer).queue(second, true);
    }

}
