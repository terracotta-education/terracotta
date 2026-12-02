package edu.iu.terracotta.dao.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import edu.iu.terracotta.dao.entity.QuestionSubmission;
import jakarta.persistence.LockModeType;

import java.util.UUID;
import java.util.List;
import java.util.Optional;

@SuppressWarnings({"PMD.MethodNamingConventions"})
public interface QuestionSubmissionRepository extends JpaRepository<QuestionSubmission, Long> {

    QuestionSubmission findByUuid(UUID uuid);


    @Query("select e.questionSubmissionId from QuestionSubmission e where e.uuid = ?1")

    Optional<Long> findIdByUuid(UUID uuid);

    @Query("select e.uuid from QuestionSubmission e where e.questionSubmissionId = ?1")
    Optional<UUID> findUuidByQuestionSubmissionId(long questionSubmissionId);

    List<QuestionSubmission> findBySubmission_SubmissionId(Long submissionId);
    @Query("SELECT qs FROM QuestionSubmission qs WHERE qs.submission.participant.experiment.experimentId = :experimentId")
    List<QuestionSubmission> findBySubmission_Participant_Experiment_ExperimentId(@Param("experimentId") Long experimentId);
    Page<QuestionSubmission> findBySubmission_Participant_Experiment_ExperimentId(Long experimentId, Pageable pageable);
    QuestionSubmission findByQuestionSubmissionId(Long questionSubmissionId);
    Optional<QuestionSubmission> findByQuestion_QuestionIdAndSubmission_SubmissionId(long questionId, long submissionId);
    boolean existsBySubmission_Assessment_AssessmentIdAndQuestion_QuestionId(Long assessmentId, Long questionId);
    boolean existsBySubmission_Assessment_AssessmentIdAndSubmission_SubmissionIdAndQuestion_QuestionId(Long assessmentId, Long submissionId, Long questionId);
    boolean existsBySubmission_Assessment_AssessmentIdAndSubmission_SubmissionIdAndQuestionSubmissionId(Long assessmentId, Long submissionId, Long questionSubmissionId);

    @Modifying
    @Transactional
    @Query("delete from QuestionSubmission s where s.questionSubmissionId = ?1")
    void deleteByQuestionSubmissionId(Long questionSubmissionId);

    // holds the question submission's row until the transaction ends, without reloading it or
    // checking its version, so overlapping answers to it take turns (see
    // AnswerSubmissionServiceImpl.postAnswerSubmissions)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional
    @Query("SELECT qs.questionSubmissionId FROM QuestionSubmission qs WHERE qs.questionSubmissionId = ?1")
    Optional<Long> lockByQuestionSubmissionId(long questionSubmissionId);

}
