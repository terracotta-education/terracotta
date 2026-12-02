package edu.iu.terracotta.service.app.dashboard.results.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.DoubleSummaryStatistics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Outcome;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Treatment;
import edu.iu.terracotta.dao.exceptions.OutcomeNotMatchingException;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.ResultsOutcomesDto;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.condition.OutcomesCondition;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.condition.OutcomesCondition.OutcomesConditionBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.condition.OutcomesConditions;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.enums.AlternateIdType;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.enums.OutcomeType;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.exposure.OutcomesExposure;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.exposure.OutcomesExposure.OutcomesExposureBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.exposure.OutcomesExposureOverall;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.exposure.OutcomesExposureOverall.OutcomesExposureOverallBuilder;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.exposure.OutcomesExposures;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.request.ResultsOutcomesRequestDto;
import edu.iu.terracotta.dao.repository.AssessmentRepository;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.ExposureRepository;
import edu.iu.terracotta.dao.repository.OutcomeRepository;
import edu.iu.terracotta.dao.repository.ParticipantRepository;
import edu.iu.terracotta.dao.repository.TreatmentRepository;
import edu.iu.terracotta.service.app.dashboard.results.ResultsOutcomesAverageGradeService;
import edu.iu.terracotta.service.app.dashboard.results.ResultsOutcomesService;
import edu.iu.terracotta.service.app.dashboard.results.ResultsOutcomesTimeOnTaskService;
import edu.iu.terracotta.utils.TextConstants;
import lombok.RequiredArgsConstructor;

import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findConsentedParticipantsByGroupId;
import static edu.iu.terracotta.service.app.dashboard.results.util.ListDataUtils.findExposureGroupConditionByConditionIdAndExposureId;
import static edu.iu.terracotta.service.app.dashboard.results.util.StatisticsUtils.calculateStandardDeviation;
import static edu.iu.terracotta.service.app.dashboard.results.util.StatisticsUtils.calculateStatistics;

@Service
@RequiredArgsConstructor
@SuppressWarnings({"rawtypes", "unchecked"})
public class ResultsOutcomesServiceImpl implements ResultsOutcomesService {

    private final AssessmentRepository assessmentRepository;
    private final AssignmentRepository assignmentRepository;
    private final ExposureGroupConditionRepository exposureGroupConditionRepository;
    private final ExposureRepository exposureRepository;
    private final OutcomeRepository outcomeRepository;
    private final ParticipantRepository participantRepository;
    private final TreatmentRepository treatmentRepository;
    private final ResultsOutcomesAverageGradeService resultsOutcomesAverageGradeService;
    private final ResultsOutcomesTimeOnTaskService resultsOutcomesTimeOnTaskService;

    /**
     * One request's results data for an experiment. This service is a shared singleton and
     * instructors can load dashboards at the same time, so the data lives in a per-call holder
     * instead of instance fields, where concurrent requests would overwrite each other's.
     */
    private record OutcomesData(
        Map<Long, List<Assessment>> allAssessmentsByAssignment,
        Map<Long, List<Treatment>> allTreatmentsByAssignment,
        List<Assignment> experimentAssignments,
        List<Participant> experimentConsentedParticipants,
        List<ExposureGroupCondition> experimentExposureGroupConditions,
        List<Exposure> experimentExposures,
        List<Treatment> experimentTreatments
    ) {}

    @Override
    public ResultsOutcomesDto outcomes(Experiment experiment, ResultsOutcomesRequestDto resultsOutcomesRequestDto) throws OutcomeNotMatchingException {
        if (!hasOutcomes(resultsOutcomesRequestDto)) {
            throw new IllegalArgumentException(
                String.format(
                    "Exception occurred processing outcomes for experiment ID: [%s]. Request must contain at least one outcome.",
                    experiment.getExperimentId()
                )
            );
        }

        // retrieve all results data for the experiment
        OutcomesData data = prepareData(experiment);

        if (CollectionUtils.isNotEmpty(resultsOutcomesRequestDto.getOutcomeIds())) {
            // this is a standard outcome calculation
            List<Outcome> outcomes = resultsOutcomesRequestDto.getOutcomeIds().stream()
                .map(outcomeRepository::findByUuid)
                .filter(Objects::nonNull)
                .filter(outcome -> experiment.getExperimentId().equals(outcome.getExposure().getExperiment().getExperimentId()))
                .toList();

            if (resultsOutcomesRequestDto.getOutcomeIds().size() != outcomes.size()) {
                // not all outcomes exist in experiment
                throw new OutcomeNotMatchingException(TextConstants.OUTCOME_NOT_MATCHING);
            }

            return ResultsOutcomesDto.builder()
                .experimentId(experiment.getUuid())
                .conditions(conditions(experiment, outcomes, data))
                .exposures(exposures(outcomes, data))
                .outcomeType(OutcomeType.STANDARD)
                .build();
        }

        // this is an alternate outcome calculation
        List<Long> exposureIds = CollectionUtils.emptyIfNull(resultsOutcomesRequestDto.getAlternateId().getExposures()).stream()
            .map(exposureRepository::findByUuid)
            .filter(Objects::nonNull)
            .map(Exposure::getExposureId)
            .toList();

        switch (EnumUtils.getEnumIgnoreCase(AlternateIdType.class, resultsOutcomesRequestDto.getAlternateId().getId())) {
            case AVERAGE_ASSIGNMENT_SCORE:
                return ResultsOutcomesDto.builder()
                    .experimentId(experiment.getUuid())
                    .conditions(
                        resultsOutcomesAverageGradeService.conditions(
                            experiment,
                            exposureIds,
                            data.experimentAssignments(),
                            data.allAssessmentsByAssignment(),
                            data.experimentConsentedParticipants(),
                            data.allTreatmentsByAssignment(),
                            data.experimentTreatments()
                        )
                    )
                    .exposures(
                        resultsOutcomesAverageGradeService.exposures(
                            exposureIds,
                            data.experimentAssignments(),
                            data.allAssessmentsByAssignment(),
                            data.experimentConsentedParticipants(),
                            data.experimentExposures()
                        )
                    )
                    .outcomeType(OutcomeType.AVERAGE_ASSIGNMENT_SCORE)
                    .build();
            case TIME_ON_TASK:
                return ResultsOutcomesDto.builder()
                    .experimentId(experiment.getUuid())
                    .conditions(
                        resultsOutcomesTimeOnTaskService.conditions(
                            experiment,
                            exposureIds,
                            data.experimentAssignments(),
                            data.allAssessmentsByAssignment(),
                            data.experimentConsentedParticipants(),
                            data.allTreatmentsByAssignment(),
                            data.experimentTreatments()
                        )
                    )
                    .exposures(
                        resultsOutcomesTimeOnTaskService.exposures(
                            experiment,
                            exposureIds,
                            data.experimentAssignments(),
                            data.allAssessmentsByAssignment(),
                            data.experimentConsentedParticipants(),
                            data.experimentExposures()
                        )
                    )
                    .outcomeType(OutcomeType.TIME_ON_TASK)
                    .build();
            default:
                return ResultsOutcomesDto.builder()
                    .experimentId(experiment.getUuid())
                    .outcomeType(OutcomeType.OTHER)
                    .build();
        }
    }

    /**
     * Create the "Conditions" outcomes data area
     *
     * @param resultsOutcomesRequestDto
     * @return
     */
    private OutcomesConditions conditions(Experiment experiment, List<Outcome> outcomes, OutcomesData data) {
        return OutcomesConditions.builder()
            .rows(
                experiment.getConditions().stream()
                .map(
                    condition -> {
                        OutcomesConditionBuilder outcomesCondition = OutcomesCondition.builder()
                            .title(condition.getName());
                        List<Double> scores = new ArrayList<>();

                        outcomes.stream()
                            .forEach(
                                outcome -> {
                                    // retrieve exposure group condition
                                    Optional<ExposureGroupCondition> exposureGroupCondition = findExposureGroupConditionByConditionIdAndExposureId(
                                        condition.getConditionId(),
                                        outcome.getExposure().getExposureId(),
                                        data.experimentExposureGroupConditions()
                                    );

                                    if (exposureGroupCondition.isEmpty()) {
                                        return;
                                    }

                                    // get all consented participants in this group
                                    List<Participant> consentedParticipants = findConsentedParticipantsByGroupId(exposureGroupCondition.get().getGroup().getGroupId(), data.experimentConsentedParticipants());

                                    if (CollectionUtils.isEmpty(consentedParticipants)) {
                                        return;
                                    }

                                    List<Long> consentedParticipantIds = consentedParticipants.stream()
                                        .map(Participant::getParticipantId)
                                        .toList();

                                    // add this group of participant scores to the list
                                    scores.addAll(outcomeScorePercentages(outcome, consentedParticipantIds));
                                }
                            );

                        if (CollectionUtils.isEmpty(scores)) {
                            outcomesCondition
                                .mean(0d)
                                .number(0l)
                                .scores(Collections.emptyList())
                                .standardDeviation(0d);
                        } else {
                            DoubleSummaryStatistics outcomesStatistics = calculateStatistics(scores);

                            outcomesCondition
                                .mean(outcomesStatistics.getAverage())
                                .number(outcomesStatistics.getCount())
                                .scores(scores)
                                .standardDeviation(calculateStandardDeviation(scores, outcomesStatistics.getAverage()));
                        }

                        return outcomesCondition.build();
                    }
                )
                .toList()
            )
            .build();
    }

    /**
     * The outcome's scores for the given participants, each as a fraction of its max points. Every
     * outcome keeps its own scores: one entered in Terracotta directly, and one from the LMS
     * gradebook (external), whose scores updateOutcomeGrades copies in. Students without a score
     * yet, and an outcome without max points, add nothing.
     */
    private List<Double> outcomeScorePercentages(Outcome outcome, List<Long> participantIds) {
        Float maxPoints = outcome.getMaxPoints();

        if (maxPoints == null || maxPoints <= 0) {
            return Collections.emptyList();
        }

        return outcome.getOutcomeScores().stream()
            .filter(outcomeScore -> outcomeScore.getScoreNumeric() != null)
            .filter(outcomeScore -> participantIds.contains(outcomeScore.getParticipant().getParticipantId()))
            .map(outcomeScore -> outcomeScore.getScoreNumeric() / (double) maxPoints)
            .toList();
    }

    /**
     * Create the "Exposures" row outcomes data area
     *
     * @param resultsOutcomesRequestDto
     * @return
     */
    private OutcomesExposures exposures(List<Outcome> outcomes, OutcomesData data) {
        Map<String, List<Double>> outcomesExposuresScores = new HashMap<>();
        List<Long> consentedParticipantIds = data.experimentConsentedParticipants().stream()
            .map(Participant::getParticipantId)
            .toList();

        // combine outcome scores for each exposure set
        outcomes.forEach(
            outcome -> {
                outcomesExposuresScores.putIfAbsent(outcome.getExposure().getTitle(), new ArrayList<>());

                // retrieve all outcome scores for consenting participants
                outcomesExposuresScores.get(outcome.getExposure().getTitle())
                    .addAll(outcomeScorePercentages(outcome, consentedParticipantIds));
            }
        );

        List<OutcomesExposure> outcomesExposures = outcomesExposuresScores.entrySet().stream()
            .map(
                outcomesExposureScore -> {
                    OutcomesExposureBuilder outcomesExposure = OutcomesExposure.builder()
                        .title(outcomesExposureScore.getKey());

                    if (CollectionUtils.isEmpty(outcomesExposureScore.getValue())) {
                        // no outcome scores exist
                        outcomesExposure
                            .mean(0d)
                            .number(0l)
                            .scores(Collections.emptyList())
                            .standardDeviation(0d);
                    } else {
                        DoubleSummaryStatistics outcomesStatistics = calculateStatistics(outcomesExposureScore.getValue());

                        outcomesExposure
                            .mean(outcomesStatistics.getAverage())
                            .number(outcomesStatistics.getCount())
                            .scores(outcomesExposureScore.getValue())
                            .standardDeviation(calculateStandardDeviation(outcomesExposureScore.getValue(), outcomesStatistics.getAverage()));
                    }

                    return outcomesExposure.build();
                }
            )
            .collect(Collectors.toList()); // need mutable list

        overallExposure(outcomesExposuresScores, outcomesExposures);

        return OutcomesExposures.builder()
            .rows(outcomesExposures)
            .build();
    }

    /**
     * Create the "Overall Exposures" row for outcomes data area
     *
     * @return
     */
    private void overallExposure(Map<String, List<Double>> outcomesExposuresScores, List<OutcomesExposure> outcomesExposures) {
        List<Double> allExposureScores = new ArrayList<>();

        outcomesExposuresScores.entrySet().stream()
            .forEach(
                outcomesExposureScore -> {
                    allExposureScores.addAll(outcomesExposureScore.getValue());
                }
            );

        OutcomesExposureOverallBuilder outcomesExposureOverall = OutcomesExposureOverall.builder()
            .title(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE);

        if (CollectionUtils.isEmpty(allExposureScores)) {
            // no outcome scores exist
            outcomesExposureOverall
                .mean(0d)
                .number(0l)
                .standardDeviation(0d);
        } else {
            DoubleSummaryStatistics outcomesStatistics = calculateStatistics(allExposureScores);

            outcomesExposureOverall
                .mean(outcomesStatistics.getAverage())
                .number(outcomesStatistics.getCount())
                .standardDeviation(calculateStandardDeviation(allExposureScores, outcomesStatistics.getAverage()));
        }

        outcomesExposures.add(outcomesExposureOverall.build());
    }

    /**
     * Retrieves and prepares necessary data for the results outcomes dashboard
     *
     * @param experiment
     * @return this request's results data
     */
    private OutcomesData prepareData(Experiment experiment) {
        List<Assignment> experimentAssignments = assignmentRepository.findByExposure_Experiment_ExperimentId(experiment.getExperimentId());

        List<Long> experimentAssignmentIds = experimentAssignments.stream()
            .map(Assignment::getAssignmentId)
            .toList();

        Map<Long, List<Assessment>> allAssessmentsByAssignment = assessmentRepository.findByTreatment_Assignment_AssignmentIdIn(experimentAssignmentIds).stream()
            .collect(Collectors.groupingBy(assessment -> assessment.getTreatment().getAssignment().getAssignmentId()));

        List<Participant> experimentConsentedParticipants = participantRepository.findByExperiment_ExperimentId(experiment.getExperimentId()).stream()
            .filter(participant -> !participant.isTestStudent())
            .filter(participant -> BooleanUtils.isTrue(participant.getConsent()))
            .toList();

        List<ExposureGroupCondition> experimentExposureGroupConditions = exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(experiment.getExperimentId());
        List<Exposure> experimentExposures = exposureRepository.findByExperiment_ExperimentId(experiment.getExperimentId());

        List<Treatment> experimentTreatments = treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(experiment.getExperimentId());

        Map<Long, List<Treatment>> allTreatmentsByAssignment = treatmentRepository.findByAssignment_AssignmentIdInOrderByCondition_ConditionIdAsc(experimentAssignmentIds).stream()
            .collect(Collectors.groupingBy(treatment -> treatment.getAssignment().getAssignmentId()));

        // assignments with no assessments/treatments won't have an entry from groupingBy; keep prior "always present" contract
        for (Long assignmentId : experimentAssignmentIds) {
            allAssessmentsByAssignment.putIfAbsent(assignmentId, new ArrayList<>());
            allTreatmentsByAssignment.putIfAbsent(assignmentId, new ArrayList<>());
        }

        return new OutcomesData(
            allAssessmentsByAssignment,
            allTreatmentsByAssignment,
            experimentAssignments,
            experimentConsentedParticipants,
            experimentExposureGroupConditions,
            experimentExposures,
            experimentTreatments
        );
    }

    private boolean hasOutcomes(ResultsOutcomesRequestDto resultsOutcomesRequestDto) {
        return CollectionUtils.isNotEmpty(resultsOutcomesRequestDto.getOutcomeIds()) ||
            (StringUtils.isNotBlank(resultsOutcomesRequestDto.getAlternateId().getId()) && CollectionUtils.isNotEmpty(resultsOutcomesRequestDto.getAlternateId().getExposures()));
    }

}
