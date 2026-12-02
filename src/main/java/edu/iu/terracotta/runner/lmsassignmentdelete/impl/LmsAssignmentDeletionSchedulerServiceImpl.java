package edu.iu.terracotta.runner.lmsassignmentdelete.impl;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.github.kagkarlsson.scheduler.SchedulerClient;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsAssignment;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiUserRepository;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiClient;
import edu.iu.terracotta.runner.lmsassignmentdelete.LmsAssignmentDeletionSchedulerService;
import edu.iu.terracotta.runner.lmsassignmentdelete.configuration.LmsAssignmentDeletionSchedulerRunner;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class LmsAssignmentDeletionSchedulerServiceImpl implements LmsAssignmentDeletionSchedulerService {

    private final ObjectProvider<SchedulerClient> schedulerClient;
    private final LtiUserRepository ltiUserRepository;
    private final ApiClient apiClient;
    // this bean's proxy, so delete() runs in its transaction when schedule() calls it: the
    // instructor's LMS connection details are loaded lazily, which fails outside one
    private final ObjectProvider<LmsAssignmentDeletionSchedulerService> self;

    @Value("${lms.assignment.delete.enabled:true}")
    private boolean enabled;

    @Override
    public void schedule(LmsAssignmentDeletion deletion) {
        SchedulerClient client = schedulerClient.getIfAvailable();

        if (enabled && client != null) {
            try {
                client.scheduleIfNotExists(
                    LmsAssignmentDeletionSchedulerRunner.LMS_ASSIGNMENT_DELETE_TASK
                        .instance(deletion.taskInstanceId())
                        .data(deletion)
                        .scheduledTo(Instant.now())
                );

                return;
            } catch (RuntimeException e) {
                // e.g. the task couldn't be stored: delete it now rather than leave it in the LMS
                log.error("Couldn't queue deleting the assignment [{}] (LMS ID: [{}]) in the LMS, deleting it now", deletion.title(), deletion.lmsAssignmentId(), e);
            }
        }

        try {
            self.getObject().delete(deletion);
        } catch (ApiException | IOException e) {
            log.warn("The assignment [{}] (LMS ID: [{}]) was not deleted in the LMS", deletion.title(), deletion.lmsAssignmentId(), e);
        }
    }

    @Override
    @Transactional
    public void delete(LmsAssignmentDeletion deletion) throws ApiException, IOException {
        Optional<LtiUserEntity> instructorUser = ltiUserRepository.findById(deletion.instructorUserId());

        if (instructorUser.isEmpty()) {
            log.warn("Not deleting the assignment [{}] (LMS ID: [{}]) in the LMS: user ID: [{}] no longer exists", deletion.title(), deletion.lmsAssignmentId(), deletion.instructorUserId());

            return;
        }

        try {
            Optional<LmsAssignment> lmsAssignment = apiClient.listAssignment(instructorUser.get(), deletion.lmsCourseId(), deletion.lmsAssignmentId());

            if (lmsAssignment.isEmpty()) {
                log.info("The assignment [{}] (LMS ID: [{}]) was already deleted in the LMS", deletion.title(), deletion.lmsAssignmentId());

                return;
            }

            lmsAssignment.get().setMetadata(deletion.metadata());
            apiClient.deleteAssignmentInLms(lmsAssignment.get(), deletion.lmsCourseId(), instructorUser.get());
            log.info("Deleted the assignment [{}] (LMS ID: [{}]) in the LMS", deletion.title(), deletion.lmsAssignmentId());
        } catch (TerracottaConnectorException e) {
            log.error("Can't delete the assignment [{}] (LMS ID: [{}]) in the LMS", deletion.title(), deletion.lmsAssignmentId(), e);
        }
    }

}
