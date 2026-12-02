package edu.iu.terracotta.dao.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import edu.iu.terracotta.dao.entity.Assignment;
import jakarta.persistence.LockModeType;

import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@SuppressWarnings({"PMD.MethodNamingConventions"})
public interface AssignmentRepository extends JpaRepository<Assignment, Long> {

    Assignment findByUuid(UUID uuid);


    @Query("select e.assignmentId from Assignment e where e.uuid = ?1")

    Optional<Long> findIdByUuid(UUID uuid);

    Optional<Assignment> findByExposure_Experiment_ExperimentIdAndLmsAssignmentId(long experimentId, String lmsAssignmentId);
    Optional<Assignment> findByExposure_Experiment_ExperimentIdAndAssignmentId(long experimentId, long assignmentId);
    Optional<Assignment> findByExposure_Experiment_ExperimentIdAndExposure_ExposureIdAndAssignmentId(long experimentId, long exposureId, long assignmentId);
    Assignment findByAssignmentId(long assignmentId);
    List<Assignment> findByExposure_ExposureIdAndSoftDeletedOrderByAssignmentOrderAsc(long exposureId, boolean softDeleted);
    List<Assignment> findByExposure_ExposureIdAndSoftDeletedOrderByAssignmentOrderDesc(long exposureId, boolean softDeleted);
    List<Assignment> findByExposure_Experiment_ExperimentId(long experimentId);
    boolean existsByExposure_Experiment_ExperimentIdAndExposure_ExposureIdAndAssignmentId(long experimentId, long exposureId, long assignmentId);
    boolean existsByExposure_Experiment_ExperimentIdAndAssignmentId(long experimentId, long assignmentId);
    Page<Assignment> findAll(Pageable pageable);
    List<Assignment> findAllByExposure_Experiment_PlatformDeployment_KeyId(long depoymentId);

    @Transactional
    void deleteByAssignmentId(long submissionId);

    @Query("SELECT a FROM Assignment a WHERE a.exposure.experiment.platformDeployment.keyId = ?1 AND a.exposure.experiment.closed IS NULL AND a.assignmentId NOT IN (SELECT a2.assignmentId FROM Assignment a2 WHERE a2.softDeleted = true)")
    List<Assignment> findAssignmentsToCheckByPlatform(long keyId);

    @Query("SELECT a FROM Assignment a WHERE a.exposure.experiment.ltiContextEntity.contextId = ?1 AND a.exposure.experiment.closed IS NULL AND a.assignmentId NOT IN (SELECT a2.assignmentId FROM Assignment a2 WHERE a2.softDeleted = true)")
    List<Assignment> findAssignmentsToCheckByContext(long contextId);


    // one atomic statement, so concurrent first launches can't race each other to set it -
    // returns 1 for the launch that actually started the assignment, 0 for any other
    @Modifying
    @Query("UPDATE Assignment a SET a.started = ?2, a.updatedAt = ?2, a.version = a.version + 1 WHERE a.assignmentId = ?1 AND a.started IS NULL")
    int markStarted(long assignmentId, Timestamp started);

    // the AGS line item an assignment's grades go to, found by listing the course's line items.
    // One statement, not a load-modify-save: grades for several students of one assignment are
    // sent at once on different threads, and each that finds the line item saves it, so a
    // versioned save of the whole assignment failed for all but the first. It's a saved lookup,
    // not part of the assignment anyone edits, so it doesn't change the version either: an
    // instructor's edit that started before it is still saved
    @Modifying
    @Transactional
    @Query("UPDATE Assignment a SET a.lmsLineItemId = ?2, a.lmsLineItemResourceLinkId = ?3 WHERE a.assignmentId = ?1")
    int saveLmsLineItem(long assignmentId, String lmsLineItemId, String lmsLineItemResourceLinkId);

    // forgets the saved line item only if it's still the one that failed, so a send that already
    // looked up and saved a newer one keeps it
    @Modifying
    @Transactional
    @Query("UPDATE Assignment a SET a.lmsLineItemId = NULL, a.lmsLineItemResourceLinkId = NULL WHERE a.assignmentId = ?1 AND a.lmsLineItemId = ?2")
    int forgetLmsLineItem(long assignmentId, String lmsLineItemId);

    // holds the assignment's row until the transaction ends, without reloading it or checking its
    // version, so overlapping requests that create its treatments take turns (see TreatmentServiceImpl.postTreatment)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional
    @Query("SELECT a.assignmentId FROM Assignment a WHERE a.assignmentId = ?1")
    Optional<Long> lockByAssignmentId(long assignmentId);

}
