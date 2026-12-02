package edu.iu.terracotta.service.app.dashboard.results.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;

import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsAssignment;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.entity.Treatment;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.ResultsOverviewDto;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.OverviewAssignment;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.OverviewAssignment.OverviewAssignmentBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.OverviewAssignments;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.treatment.OverviewTreatment;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.treatment.OverviewTreatment.OverviewTreatmentBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.treatment.OverviewTreatments;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewCondition;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewCondition.OverviewConditionBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewConditionSingle;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewConditions;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewConditions.OverviewConditionsBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.grade.Grade;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.participant.OverviewParticipant;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.participant.OverviewParticipant.OverviewParticipantBuilder;
import edu.iu.terracotta.dao.model.enums.QuestionTypes;
import edu.iu.terracotta.dao.repository.AssessmentRepository;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.ParticipantRepository;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.dao.repository.TreatmentRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.service.app.AssessmentSubmissionService;
import edu.iu.terracotta.service.app.AssignmentService;
import edu.iu.terracotta.service.app.SubmissionService;
import edu.iu.terracotta.service.app.dashboard.results.ResultsOverviewService;
import edu.iu.terracotta.service.app.dashboard.results.util.StatisticsUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.countTreatmentsByAssignmentId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findAssessmentsByConditionId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findAssessmentsByTreatmentId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findLmsAssignmentByLmsAssignmentId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findExposureGroupsByConditionId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findParticipantsByGroupId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findSubmissionsByAssignmentId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findSubmissionsByTreatmentId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findTreatmentsByAssignmentId;
import static edu.iu.terracotta.service.app.dashboard.results.util.StatisticsUtils.calculateStatistics;
import static edu.iu.terracotta.dao.model.dto.dashboard.results.overview.assignment.OverviewAssignmentOverall.ASSIGNMENT_OVERALL_TITLE;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"rawtypes", "PMD.GuardLogStatement"})
public class ResultsOverviewServiceImpl implements ResultsOverviewService {

    private final AssessmentRepository assessmentRepository;
    private final AssignmentRepository assignmentRepository;
    private final ExposureGroupConditionRepository exposureGroupConditionRepository;
    private final ParticipantRepository participantRepository;
    private final SubmissionRepository submissionRepository;
    private final TreatmentRepository treatmentRepository;
    private final AssessmentSubmissionService assessmentSubmissionService;
    private final AssignmentService assignmentService;
    private final SubmissionService submissionService;

    /**
     * One request's results data for an experiment. This service is a shared singleton and
     * instructors can load dashboards at the same time, so the data lives in a per-call holder
     * instead of instance fields, where concurrent requests would overwrite each other's.
     */
    private record OverviewData(
        Map<Long, List<Assessment>> allAssessmentsByAssignment,
        Map<Long, List<Treatment>> allTreatmentsByAssignment,
        List<Assignment> experimentAssignments,
        List<LmsAssignment> experimentLmsAssignments,
        List<Participant> experimentConsentedParticipants,
        List<ExposureGroupCondition> experimentExposureGroupConditions,
        List<Participant> experimentParticipants,
        List<Submission> experimentSubmissions,
        List<Treatment> experimentTreatments
    ) {}

    @Override
    public ResultsOverviewDto overview(Experiment experiment, SecuredInfo securedInfo) {
        // retrieve all results data for the experiment
        OverviewData data = prepareData(experiment, securedInfo);

        return ResultsOverviewDto.builder()
            .assignments(assignments(data))
            .conditions(conditions(experiment, data))
            .participants(participants(data))
            .build();
    }

    /**
     * Create the "Assignments" overview data area
     *
     * @return
     */
    private OverviewAssignments assignments(OverviewData data) {
        if (CollectionUtils.isEmpty(data.experimentAssignments())) {
            return OverviewAssignments.builder().build();
        }

        // create assignment summaries
        List<OverviewAssignment> overviewAssignments = data.experimentAssignments().stream()
            .map(
                experimentAssignment -> {
                    OverviewAssignmentBuilder overviewAssignment = OverviewAssignment.builder()
                        .title(experimentAssignment.getTitle());

                    int submissionCount = findSubmissionsByAssignmentId(experimentAssignment.getAssignmentId(), data.experimentSubmissions()).size();

                    Grade grade = grades(data.allAssessmentsByAssignment().get(experimentAssignment.getAssignmentId()), data);
                    overviewAssignment
                        .open(calculateOpenAssignment(experimentAssignment, data))
                        .id(experimentAssignment.getAssignmentId())
                        .submissionCount(submissionCount)
                        .averageGrade(grade.getAverage())
                        .standardDeviation(grade.getStandardDeviation());

                    if (CollectionUtils.isEmpty(data.experimentConsentedParticipants())) {
                        overviewAssignment.submissionRate(0f);
                    } else {
                        overviewAssignment.submissionRate((double) submissionCount / (double) data.experimentConsentedParticipants().size());
                    }

                    overviewAssignment.treatments(treatments(experimentAssignment, data));

                    return overviewAssignment.build();
                }
            )
            .collect(Collectors.toList()); // need mutable list

        // create assignment overall overview
        overallAssignment(overviewAssignments, data);

        return OverviewAssignments.builder()
            .rows(overviewAssignments)
            .build();
    }

    private boolean calculateOpenAssignment(Assignment experimentAssignment, OverviewData data) {
        Optional<LmsAssignment> lmsAssignment = findLmsAssignmentByLmsAssignmentId(experimentAssignment.getLmsAssignmentId(), data.experimentLmsAssignments());

        if (lmsAssignment.isEmpty()) {
            return true;
        }

        Date now = new Date();

        if (lmsAssignment.get().getUnlockAt() == null && lmsAssignment.get().getLockAt() == null) {
            // both unlock and lock are null; assignment open
            return true;
        }

        if (lmsAssignment.get().getUnlockAt() != null && lmsAssignment.get().getLockAt() == null) {
            // unlock set and lock is null; check now is after unlock
            return now.after(lmsAssignment.get().getUnlockAt());
        }

        if (lmsAssignment.get().getUnlockAt() == null && lmsAssignment.get().getLockAt() != null) {
            // lock set and unlock is null; check now is before lock
            return now.before(lmsAssignment.get().getLockAt());
        }

        return lmsAssignment.get().getUnlockAt() != null && lmsAssignment.get().getLockAt() != null &&
            now.after(lmsAssignment.get().getUnlockAt()) && now.before(lmsAssignment.get().getLockAt());
    }

    /**
     * Create the "Assignments" Treatment overview data area
     *
     * @return
     */
    private OverviewTreatments treatments(Assignment assignment, OverviewData data) {
        return OverviewTreatments.builder()
            .rows(
                CollectionUtils.emptyIfNull(findTreatmentsByAssignmentId(assignment.getAssignmentId(), data.experimentTreatments())).stream()
                    .map(treatment -> {
                        OverviewTreatmentBuilder overviewTreatment = OverviewTreatment.builder();

                        int submissionCount = findSubmissionsByTreatmentId(treatment.getTreatmentId(), data.experimentSubmissions()).size();

                        Grade grade = grades(findAssessmentsByTreatmentId(treatment.getTreatmentId(), data.allAssessmentsByAssignment(), data.experimentTreatments()), data);
                        overviewTreatment
                            .assignmentId(assignment.getUuid())
                            .conditionId(treatment.getCondition().getUuid())
                            .averageGrade(grade.getAverage())
                            .id(treatment.getTreatmentId())
                            .standardDeviation(grade.getStandardDeviation())
                            .submissionCount(submissionCount);

                        if (CollectionUtils.isEmpty(data.experimentConsentedParticipants())) {
                            overviewTreatment.submissionRate(0f);
                        } else {
                            overviewTreatment.submissionRate((double) submissionCount / (double) data.experimentConsentedParticipants().size());
                        }

                        return overviewTreatment.build();
                    })
                    .toList()
            )
            .build();
    }

    /**
     * Calculate the "Overall" assignment overview row
     *
     * @param overviewAssignments
     */
    private void overallAssignment(List<OverviewAssignment> overviewAssignments, OverviewData data) {
        OverviewAssignmentBuilder overviewAssignmentOverall = OverviewAssignment.builder()
            .title(ASSIGNMENT_OVERALL_TITLE);
        AtomicLong submissionCount = new AtomicLong(0l);

        overviewAssignments.forEach(
            assignmentOverview -> submissionCount.addAndGet(assignmentOverview.getSubmissionCount())
        );

        overviewAssignmentOverall.submissionCount(submissionCount.get());

        if (CollectionUtils.isEmpty(data.experimentConsentedParticipants())) {
            overviewAssignmentOverall.submissionRate(0f);
        } else {
            overviewAssignmentOverall.submissionRate((double) submissionCount.get() / (double) data.experimentConsentedParticipants().size());
        }

        // single list of all assessments
        List<Assessment> experimentAssessments = new ArrayList<>();

        data.allAssessmentsByAssignment().values().stream()
            .forEach(
                assignmentAssessments -> {
                    assignmentAssessments.forEach(
                        assignmentAssessment -> {
                            experimentAssessments.add(assignmentAssessment);
                        }
                    );
                }
            );

        Grade grade = grades(experimentAssessments, data);
        overviewAssignmentOverall
            .averageGrade(grade.getAverage())
            .standardDeviation(grade.getStandardDeviation());
        overviewAssignments.add(overviewAssignmentOverall.build());
    }

    /**
     * Calculate the "Average Grades" overview column
     *
     * @param assessments
     * @return
     */
    private Grade grades(List<Assessment> assessments, OverviewData data) {
        List<Double> assignmentScores = new ArrayList<>();
        AtomicBoolean hasOnlyMC = new AtomicBoolean(true);

        assessments.forEach(
            assessment -> {
                hasOnlyMC.set(
                    hasOnlyMC.get() &&
                    assessment.getQuestions().stream()
                        .filter(question -> question.getQuestionType() != QuestionTypes.MC)
                        .filter(question -> question.getQuestionType() != QuestionTypes.PAGE_BREAK)
                        .count() == 0
                );

                Map<Long, Float> scoresByParticipantId = submissionService.getScoresFromMultipleSubmissions(data.experimentConsentedParticipants(), assessment);

                data.experimentConsentedParticipants().forEach(
                    ecp -> {
                        Float assignmentScore = scoresByParticipantId.get(ecp.getParticipantId());

                        if (assignmentScore == null) {
                            return;
                        }

                        assignmentScores.add(assignmentScore.doubleValue() / assessmentSubmissionService.calculateMaxScore(assessment));
                    }
                );
            }
        );

        DoubleSummaryStatistics gradeOverviewStatistics = calculateStatistics(assignmentScores);
        double average = gradeOverviewStatistics.getAverage();

        if (CollectionUtils.isEmpty(assignmentScores) && !hasOnlyMC.get()) {
            // send negative to notify front end no graded assignments exist
            average = -1d;
        }

        return Grade.builder()
            .average(average)
            .standardDeviation(StatisticsUtils.calculateStandardDeviation(assignmentScores, gradeOverviewStatistics.getAverage()))
            .build();
    }

    /**
     * Create the "Conditons" overview data area
     *
     * @param experiment
     * @return
     */
    private OverviewConditions conditions(Experiment experiment, OverviewData data) {
        OverviewConditionsBuilder overviewConditions = OverviewConditions.builder();

        if (CollectionUtils.isEmpty(experiment.getConditions())) {
            return overviewConditions.build();
        }

        List<OverviewCondition> overviewConditionList = experiment.getConditions().stream()
            .map(
                experimentCondition -> {
                    List<Assessment> assessments = findAssessmentsByConditionId(experimentCondition.getConditionId(), data.experimentTreatments());

                    if (experiment.getConditions().size() > 1) {
                        // filter out single-condition assignment assessments
                        assessments = assessments.stream()
                            .filter(a -> countTreatmentsByAssignmentId(a.getTreatment().getAssignment().getAssignmentId(), data.allTreatmentsByAssignment()) > 1)
                        .toList();
                    }

                    Grade grade = grades(assessments, data);
                    OverviewConditionBuilder overviewCondition = OverviewCondition.builder()
                        .title(experimentCondition.getName())
                        .averageGrade(grade.getAverage())
                        .standardDeviation(grade.getStandardDeviation());

                    AtomicLong submissionsCount = new AtomicLong(0);

                    assessments
                        .forEach(
                            assessment -> {
                                // experimentSubmissions is already filtered to consented, non-revoked participants
                                submissionsCount.addAndGet(
                                    data.experimentSubmissions().stream()
                                        .filter(submission -> submission.getAssessment().getAssessmentId().equals(assessment.getAssessmentId()))
                                        .count()
                                );
                            }
                        );

                    overviewCondition.submissionCount(submissionsCount.get());

                    if (submissionsCount.get() == 0) {
                        overviewCondition.submissionRate(0);
                    } else {
                        AtomicLong particpantCount = new AtomicLong(0);

                        findExposureGroupsByConditionId(experimentCondition.getConditionId(), data.experimentExposureGroupConditions())
                            .forEach(
                                egc -> {
                                    particpantCount.addAndGet(findParticipantsByGroupId(data.experimentConsentedParticipants(), egc.getGroup().getGroupId()).size());
                                });

                        if (particpantCount.get() == 0) {
                            overviewCondition.submissionRate(0);
                        } else {
                            overviewCondition.submissionRate((double) submissionsCount.get() / (double) particpantCount.get());
                        }
                    }

                    return overviewCondition.build();
                }
            )
            .collect(Collectors.toList()); // need mutable list

        if (experiment.getConditions().size() > 1) {
            singleCondition(experiment, overviewConditionList, data);
        }

        overviewConditions
            .exposureType(experiment.getExposureType())
            .rows(overviewConditionList);

        return overviewConditions.build();
    }

    /**
     * Create the "Conditons" overview "Single Condition Assignment" data row area
     *
     * @param experiment
     * @param overviewConditionList
     * @return
     */
    private void singleCondition(Experiment experiment, List<OverviewCondition> overviewConditionList, OverviewData data) {
        if (CollectionUtils.isEmpty(experiment.getConditions())) {
            return;
        }

        List<Assessment> assessments = new ArrayList<>();

        // filter out non-single-condition assignment assessments
        experiment.getConditions()
            .forEach(
                experimentCondition -> {
                    assessments.addAll(findAssessmentsByConditionId(experimentCondition.getConditionId(), data.experimentTreatments()).stream()
                        .filter(a -> countTreatmentsByAssignmentId(a.getTreatment().getAssignment().getAssignmentId(), data.allTreatmentsByAssignment()) == 1)
                        .toList()
                    );
                }
            );

        if (CollectionUtils.isEmpty(assessments)) {
            return;
        }

        Grade grade = grades(assessments, data);
        OverviewConditionBuilder overviewCondition = OverviewCondition.builder()
            .title(OverviewConditionSingle.CONDITION_SINGLE_TITLE)
            .averageGrade(grade.getAverage())
            .standardDeviation(grade.getStandardDeviation());

        AtomicLong submissionsCount = new AtomicLong(0);

        assessments
            .forEach(
                assessment -> {
                    // experimentSubmissions is already filtered to consented, non-revoked
                    // participants' completed (not just in-progress) submissions
                    submissionsCount.addAndGet(
                        data.experimentSubmissions().stream()
                            .filter(submission -> submission.getAssessment().getAssessmentId().equals(assessment.getAssessmentId()))
                            .count()
                    );
                }
            );

        overviewCondition.submissionCount(submissionsCount.get());

        if (submissionsCount.get() == 0) {
            overviewCondition.submissionRate(0);
        } else {
            if (CollectionUtils.isEmpty(data.experimentConsentedParticipants())) {
                overviewCondition.submissionRate(0);
            } else {
                overviewCondition.submissionRate((double) submissionsCount.get() / (double) data.experimentConsentedParticipants().size());
            }
        }

        overviewConditionList.add(overviewCondition.build());
    }

    /**
     * Create the "Participants" overview data area
     *
     * @param experiment
     * @return
     */
    private OverviewParticipant participants(OverviewData data) {
        OverviewParticipantBuilder overviewParticipant = OverviewParticipant.builder();

        if (CollectionUtils.isEmpty(data.experimentParticipants())) {
            return overviewParticipant.build();
        }

        overviewParticipant
            .count(data.experimentConsentedParticipants().size())
            .classEnrollment(data.experimentParticipants().size())
            .consentRate((double) data.experimentConsentedParticipants().size() / (double) data.experimentParticipants().size())
            .assignmentCount(data.experimentAssignments().size());

        return overviewParticipant.build();
    }

    /**
     * Retrieves and prepares necessary data for the results overview dashboard
     *
     * @param experiment
     * @return this request's results data
     */
    private OverviewData prepareData(Experiment experiment, SecuredInfo securedInfo) {
        List<Assignment> experimentAssignments = assignmentRepository.findByExposure_Experiment_ExperimentId(experiment.getExperimentId());

        List<Participant> experimentParticipants = participantRepository.findByExperiment_ExperimentId(experiment.getExperimentId()).stream()
            .filter(participant -> !participant.isTestStudent())
            .toList();

        List<Participant> experimentConsentedParticipants = CollectionUtils.emptyIfNull(experimentParticipants).stream()
            .filter(participant -> BooleanUtils.isTrue(participant.getConsent()))
            .toList();

        List<Long> experimentAssignmentIds = experimentAssignments.stream()
            .map(Assignment::getAssignmentId)
            .toList();

        Map<Long, List<Assessment>> allAssessmentsByAssignment = assessmentRepository.findByTreatment_Assignment_AssignmentIdIn(experimentAssignmentIds).stream()
            .collect(Collectors.groupingBy(assessment -> assessment.getTreatment().getAssignment().getAssignmentId()));

        List<Treatment> experimentTreatments = treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(experiment.getExperimentId());

        Map<Long, List<Treatment>> allTreatmentsByAssignment = treatmentRepository.findByAssignment_AssignmentIdInOrderByCondition_ConditionIdAsc(experimentAssignmentIds).stream()
            .collect(Collectors.groupingBy(treatment -> treatment.getAssignment().getAssignmentId()));

        // assignments with no assessments/treatments won't have an entry from groupingBy; keep prior "always present" contract
        for (Long assignmentId : experimentAssignmentIds) {
            allAssessmentsByAssignment.putIfAbsent(assignmentId, new ArrayList<>());
            allTreatmentsByAssignment.putIfAbsent(assignmentId, new ArrayList<>());
        }

        List<ExposureGroupCondition> experimentExposureGroupConditions = exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(experiment.getExperimentId());
        // experiment submissions without non-consented participants' submissions or in-progress
        // (not yet actually submitted) attempts - a Submission row is created as soon as an
        // assessment is opened, before the participant has submitted anything
        List<Submission> experimentSubmissions = submissionRepository.findByParticipant_Experiment_ExperimentId(experiment.getExperimentId()).stream()
            .filter(submission -> submission.getDateSubmitted() != null)
            .filter(submission -> BooleanUtils.isTrue(submission.getParticipant().getConsent()))
            .filter(submission -> submission.getParticipant().getDateRevoked() == null)
            .toList();

        // one LMS call for the whole course instead of one call per assignment
        List<LmsAssignment> experimentLmsAssignments;

        try {
            experimentLmsAssignments = assignmentService.getAllAssignmentsForLmsCourse(securedInfo);
        } catch (ApiException | TerracottaConnectorException | DataServiceException e) {
            log.error("Error retrieving assignments from LMS for course ID: [{}]", securedInfo.getLmsCourseId(), e);
            experimentLmsAssignments = Collections.emptyList();
        }

        return new OverviewData(
            allAssessmentsByAssignment,
            allTreatmentsByAssignment,
            experimentAssignments,
            experimentLmsAssignments,
            experimentConsentedParticipants,
            experimentExposureGroupConditions,
            experimentParticipants,
            experimentSubmissions,
            experimentTreatments
        );
    }

}
