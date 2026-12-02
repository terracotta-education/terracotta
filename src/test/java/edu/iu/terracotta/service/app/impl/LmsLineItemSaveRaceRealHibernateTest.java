package edu.iu.terracotta.service.app.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

/**
 * Grades for several students of one assignment sent at once, each on its own thread with its own
 * Hibernate session: each loads the assignment before any of them has saved the AGS line item it
 * found, then each saves it.
 */
@SpringBootTest(
    classes = Terracotta.class,
    properties = {
        "aws.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:lms-line-item-race-it;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=sa",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
    }
)
@ActiveProfiles("test")
class LmsLineItemSaveRaceRealHibernateTest {

    private static final String LINE_ITEM_ID = "https://canvas.example.com/api/lti/courses/1/line_items/7";
    private static final String RESOURCE_LINK_ID = "resource-link-1";

    @Autowired private PlatformDeploymentRepository platformDeploymentRepository;
    @Autowired private ToolDeploymentRepository toolDeploymentRepository;
    @Autowired private LtiContextRepository ltiContextRepository;
    @Autowired private ExperimentRepository experimentRepository;
    @Autowired private ExposureRepository exposureRepository;
    @Autowired private AssignmentRepository assignmentRepository;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private PlatformTransactionManager transactionManager;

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

        assignmentId = assignment.getAssignmentId();
    }

    // what sending did before: set the line item on the loaded assignment and save it - the
    // second send's save fails its version check with the "Unexpected row count (expected row
    // count 1 but was 0)" seen in the logs
    @Test
    void loadModifySaveFailsTheLaterOfTwoOverlappingSends() {
        Send first = new Send();
        Send second = new Send();
        Assignment firstCopy = first.run(() -> assignmentRepository.findById(assignmentId).orElseThrow());
        Assignment secondCopy = second.run(() -> assignmentRepository.findById(assignmentId).orElseThrow());

        first.run(() -> {
            firstCopy.setLmsLineItemId(LINE_ITEM_ID);
            return assignmentRepository.saveAndFlush(firstCopy);
        });

        assertThrows(ObjectOptimisticLockingFailureException.class, () -> second.run(() -> {
            secondCopy.setLmsLineItemId(LINE_ITEM_ID);
            return assignmentRepository.saveAndFlush(secondCopy);
        }));

        first.close();
        second.close();
    }

    @Test
    void saveLmsLineItemLetsOverlappingSendsAndAnEditAllSucceed() {
        Send first = new Send();
        Send second = new Send();
        Send edit = new Send();
        first.run(() -> assignmentRepository.findById(assignmentId).orElseThrow());
        second.run(() -> assignmentRepository.findById(assignmentId).orElseThrow());
        // an instructor's edit that loaded the assignment before either send saved anything
        Assignment editedCopy = edit.run(() -> assignmentRepository.findById(assignmentId).orElseThrow());
        int versionBefore = editedCopy.getVersion();

        assertEquals(1, first.run(() -> assignmentRepository.saveLmsLineItem(assignmentId, LINE_ITEM_ID, RESOURCE_LINK_ID)));
        assertEquals(1, second.run(() -> assignmentRepository.saveLmsLineItem(assignmentId, LINE_ITEM_ID, RESOURCE_LINK_ID)));

        Assignment saved = reload();
        assertEquals(LINE_ITEM_ID, saved.getLmsLineItemId());
        assertEquals(RESOURCE_LINK_ID, saved.getLmsLineItemResourceLinkId());
        assertEquals(versionBefore, saved.getVersion());

        // the version didn't change, so the edit is still saved
        edit.run(() -> {
            editedCopy.setTitle("Assignment 1 (renamed)");
            return assignmentRepository.saveAndFlush(editedCopy);
        });

        first.close();
        second.close();
        edit.close();
    }

    @Test
    void forgetLmsLineItemKeepsANewerLineItemAnotherSendSaved() {
        assignmentRepository.saveLmsLineItem(assignmentId, "https://canvas.example.com/api/lti/courses/1/line_items/8", RESOURCE_LINK_ID);

        assertEquals(0, assignmentRepository.forgetLmsLineItem(assignmentId, LINE_ITEM_ID));
        assertEquals("https://canvas.example.com/api/lti/courses/1/line_items/8", reload().getLmsLineItemId());

        assertEquals(1, assignmentRepository.forgetLmsLineItem(assignmentId, "https://canvas.example.com/api/lti/courses/1/line_items/8"));
        Assignment forgotten = reload();
        assertNull(forgotten.getLmsLineItemId());
        assertNull(forgotten.getLmsLineItemResourceLinkId());
    }

    private Assignment reload() {
        Send send = new Send();

        try {
            return send.run(() -> assignmentRepository.findById(assignmentId).orElseThrow());
        } finally {
            send.close();
        }
    }

    // one grade send: its own session, bound to the thread only while it runs
    private class Send {

        private final EntityManager entityManager = entityManagerFactory.createEntityManager();

        <T> T run(Supplier<T> work) {
            TransactionSynchronizationManager.bindResource(entityManagerFactory, new EntityManagerHolder(entityManager));

            try {
                return new TransactionTemplate(transactionManager).execute(status -> work.get());
            } finally {
                TransactionSynchronizationManager.unbindResource(entityManagerFactory);
            }
        }

        void close() {
            entityManager.close();
        }

    }

}
