package edu.iu.terracotta.service.app.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import edu.iu.Terracotta;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiContextEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.ToolDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.enums.LmsConnector;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiContextRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.PlatformDeploymentRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.ToolDeploymentRepository;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.dao.repository.ExposureRepository;
import edu.iu.terracotta.dao.repository.ParticipantRepository;
import edu.iu.terracotta.dao.repository.QuestionSubmissionRepository;
import edu.iu.terracotta.dao.repository.SubmissionRepository;

/**
 * The row locks that make overlapping creates take turns (a double click on "add treatment", two
 * launches at once): while one transaction holds a row's lock, a second one asking for it waits
 * until the first commits, and then sees what the first committed.
 */
@SpringBootTest(
    classes = Terracotta.class,
    properties = {
        "aws.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:row-lock-it;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=sa",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
@ActiveProfiles("test")
class RowLockRealHibernateTest {

    @Autowired private PlatformDeploymentRepository platformDeploymentRepository;
    @Autowired private ToolDeploymentRepository toolDeploymentRepository;
    @Autowired private LtiContextRepository ltiContextRepository;
    @Autowired private ExperimentRepository experimentRepository;
    @Autowired private ExposureRepository exposureRepository;
    @Autowired private AssignmentRepository assignmentRepository;
    @Autowired private ParticipantRepository participantRepository;
    @Autowired private SubmissionRepository submissionRepository;
    @Autowired private QuestionSubmissionRepository questionSubmissionRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private long experimentId;
    private long assignmentId;

    @BeforeEach
    void seed() {
        PlatformDeployment platformDeployment = platformDeploymentRepository.saveAndFlush(
            PlatformDeployment.builder()
                .iss("https://issuer.example.org")
                .clientId(UUID.randomUUID().toString())
                .oidcEndpoint("https://issuer.example.org/oidc")
                .enableAutomaticDeployments(false)
                .lmsConnector(LmsConnector.CANVAS)
                .build()
        );
        ToolDeployment toolDeployment = toolDeploymentRepository.saveAndFlush(
            ToolDeployment.builder().ltiDeploymentId(UUID.randomUUID().toString()).platformDeployment(platformDeployment).build()
        );
        LtiContextEntity ltiContextEntity = ltiContextRepository.saveAndFlush(
            LtiContextEntity.builder().contextKey(UUID.randomUUID().toString()).toolDeployment(toolDeployment).build()
        );
        Experiment experiment = experimentRepository.saveAndFlush(
            Experiment.builder().platformDeployment(platformDeployment).ltiContextEntity(ltiContextEntity).title("Experiment").build()
        );
        Exposure exposure = exposureRepository.saveAndFlush(Exposure.builder().experiment(experiment).title("Exposure 1").build());
        Assignment assignment = assignmentRepository.saveAndFlush(Assignment.builder().exposure(exposure).title("Assignment 1").build());

        experimentId = experiment.getExperimentId();
        assignmentId = assignment.getAssignmentId();
    }

    @Test
    void aSecondRequestWaitsForTheFirstToCommitThenSeesItsChange() throws Exception {
        CountDownLatch firstHoldsTheLock = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assignmentRepository.lockByAssignmentId(assignmentId);
            Assignment assignment = assignmentRepository.findById(assignmentId).orElseThrow();
            assignment.setTitle("Saved by the first request");
            assignmentRepository.saveAndFlush(assignment);
            firstHoldsTheLock.countDown();
            await(releaseFirst);
        }));

        assertTrue(firstHoldsTheLock.await(10, TimeUnit.SECONDS));

        CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> new TransactionTemplate(transactionManager).execute(status -> {
            assignmentRepository.lockByAssignmentId(assignmentId);

            return assignmentRepository.findById(assignmentId).orElseThrow().getTitle();
        }));

        // still waiting on the first request's lock
        Thread.sleep(500);
        assertFalse(second.isDone());

        releaseFirst.countDown();
        first.get(10, TimeUnit.SECONDS);

        assertEquals("Saved by the first request", second.get(10, TimeUnit.SECONDS));
    }

    @Test
    void eachLockReturnsTheIdAndAMissingRowLocksNothing() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        assertEquals(experimentId, transactionTemplate.execute(status -> experimentRepository.lockByExperimentId(experimentId)).orElseThrow());
        assertTrue(transactionTemplate.execute(status -> experimentRepository.lockByExperimentId(-1L)).isEmpty());
        assertEquals(assignmentId, transactionTemplate.execute(status -> assignmentRepository.lockByAssignmentId(assignmentId)).orElseThrow());
        // the other lock queries resolve against the real entities (a wrong attribute name fails startup)
        assertTrue(transactionTemplate.execute(status -> participantRepository.lockByParticipantId(-1L)).isEmpty());
        assertTrue(transactionTemplate.execute(status -> submissionRepository.lockBySubmissionId(-1L)).isEmpty());
        assertTrue(transactionTemplate.execute(status -> questionSubmissionRepository.lockByQuestionSubmissionId(-1L)).isEmpty());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
