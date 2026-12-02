package edu.iu.terracotta.service.app.dashboard.results.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.MockitoAnnotations;

import edu.iu.terracotta.base.BaseTest;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Outcome;
import edu.iu.terracotta.dao.entity.OutcomeScore;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.exceptions.OutcomeNotMatchingException;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.ResultsOutcomesDto;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.request.ResultsOutcomesRequestDto;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.enums.AlternateIdType;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.enums.OutcomeType;
import edu.iu.terracotta.dao.model.dto.dashboard.results.outcomes.exposure.OutcomesExposureOverall;
import edu.iu.terracotta.utils.TextConstants;

public class ResultsOutcomesServiceImplTest extends BaseTest {

    @InjectMocks private ResultsOutcomesServiceImpl resultsOutcomesService;

    @BeforeEach
    public void beforeEach() {
        MockitoAnnotations.openMocks(this);

        setup();

        when(assessmentRepository.findByTreatment_Assignment_AssignmentId(anyLong())).thenReturn(Collections.singletonList(assessment));
        when(exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(anyLong())).thenReturn(Collections.singletonList(exposureGroupCondition));
        when(participantRepository.findByExperiment_ExperimentId(anyLong())).thenReturn(Collections.singletonList(participant));

        when(outcome.getMaxPoints()).thenReturn(10F);
        when(outcome.getOutcomeScores()).thenReturn(Collections.singletonList(outcomeScore));
        when(outcomeScore.getScoreNumeric()).thenReturn(5F);
    }

    @Test
    public void testOutcomes() throws OutcomeNotMatchingException {
        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertNotNull(ret.getExperimentId());
        assertEquals(experiment.getUuid(), ret.getExperimentId());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(CONDITION_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.5, ret.getConditions().getRows().get(0).getMean());
        assertEquals(1, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getStandardDeviation());

        assertNotNull(ret.getExposures());
        assertNotNull(ret.getExposures().getRows());
        assertEquals(2, ret.getExposures().getRows().size());
        assertEquals(0.5, ret.getExposures().getRows().get(0).getMean());
        assertEquals(1, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getStandardDeviation());
        assertEquals(EXPOSURE_TITLE, ret.getExposures().getRows().get(0).getTitle());
        assertEquals(0.5, ret.getExposures().getRows().get(1).getMean());
        assertEquals(1, ret.getExposures().getRows().get(1).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(1).getStandardDeviation());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(1).getTitle());
    }

    // an outcome from the LMS gradebook keeps its own scores, which updateOutcomeGrades copies in; the
    // dashboard used to show the experiment's component scores for it instead (here 1.0, against
    // the outcome's 5 of 10)
    @Test
    public void testOutcomesExternalUsesTheOutcomesOwnScores() throws OutcomeNotMatchingException {
        when(outcome.getExternal()).thenReturn(true);

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(CONDITION_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.5, ret.getConditions().getRows().get(0).getMean());
        assertEquals(1, ret.getConditions().getRows().get(0).getNumber());

        assertEquals(2, ret.getExposures().getRows().size());
        assertEquals(0.5, ret.getExposures().getRows().get(0).getMean());
        assertEquals(1, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.5, ret.getExposures().getRows().get(1).getMean());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(1).getTitle());
    }

    // e.g. an LMS assignment a student hasn't been graded on yet
    @Test
    public void testOutcomesSkipsStudentsWithoutAScore() throws OutcomeNotMatchingException {
        when(outcome.getExternal()).thenReturn(true);
        when(outcomeScore.getScoreNumeric()).thenReturn(null);

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0, ret.getExposures().getRows().get(0).getNumber());
    }

    @Test
    public void testOutcomesSkipsAnOutcomeWithoutMaxPoints() throws OutcomeNotMatchingException {
        when(outcome.getMaxPoints()).thenReturn(0F);

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());

        when(outcome.getMaxPoints()).thenReturn(null);

        ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
    }

    @Test
    public void testOutcomesNoOutcomeForId() throws OutcomeNotMatchingException {
        when(outcomeRepository.findByUuid(any(UUID.class))).thenReturn(null);

        Exception exception = assertThrows(OutcomeNotMatchingException.class, () -> { resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto); });

        assertEquals(TextConstants.OUTCOME_NOT_MATCHING, exception.getMessage());
    }

    @Test
    public void testOutcomesOutcomeNotInExperiment() throws OutcomeNotMatchingException {
        Experiment otherExperiment = mock(Experiment.class);
        when(otherExperiment.getExperimentId()).thenReturn(2L);
        when(exposure.getExperiment()).thenReturn(otherExperiment);

        Exception exception = assertThrows(OutcomeNotMatchingException.class, () -> { resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto); });

        assertEquals(TextConstants.OUTCOME_NOT_MATCHING, exception.getMessage());
    }

    @Test
    public void testOutcomesNoOutcomeScores() throws OutcomeNotMatchingException {
        when(outcome.getOutcomeScores()).thenReturn(Collections.emptyList());

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertNotNull(ret.getExperimentId());
        assertEquals(experiment.getUuid(), ret.getExperimentId());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(CONDITION_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getMean());
        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getStandardDeviation());

        assertNotNull(ret.getExposures());
        assertNotNull(ret.getExposures().getRows());
        assertEquals(2, ret.getExposures().getRows().size());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getMean());
        assertEquals(0, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getStandardDeviation());
        assertEquals(EXPOSURE_TITLE, ret.getExposures().getRows().get(0).getTitle());
        assertEquals(0.0, ret.getExposures().getRows().get(1).getMean());
        assertEquals(0, ret.getExposures().getRows().get(1).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(1).getStandardDeviation());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(1).getTitle());
    }

    @Test
    public void testOutcomesNoExposureGroupCondition() throws OutcomeNotMatchingException {
        when(exposure.getExposureId()).thenReturn(1L, 2L, 3L);

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertNotNull(ret.getExperimentId());
        assertEquals(experiment.getUuid(), ret.getExperimentId());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(CONDITION_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getMean());
        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getStandardDeviation());

        assertNotNull(ret.getExposures());
        assertNotNull(ret.getExposures().getRows());
        assertEquals(2, ret.getExposures().getRows().size());
        assertEquals(0.5, ret.getExposures().getRows().get(0).getMean());
        assertEquals(1, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getStandardDeviation());
        assertEquals(EXPOSURE_TITLE, ret.getExposures().getRows().get(0).getTitle());
        assertEquals(0.5, ret.getExposures().getRows().get(1).getMean());
        assertEquals(1, ret.getExposures().getRows().get(1).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(1).getStandardDeviation());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(1).getTitle());
    }

    @Test
    public void testOutcomesNoConsentedParticipantsInGroup() throws OutcomeNotMatchingException {
        when(group.getGroupId()).thenReturn(1L, 2L);

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertNotNull(ret.getExperimentId());
        assertEquals(experiment.getUuid(), ret.getExperimentId());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(CONDITION_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getMean());
        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getStandardDeviation());

        assertNotNull(ret.getExposures());
        assertNotNull(ret.getExposures().getRows());
        assertEquals(2, ret.getExposures().getRows().size());
        assertEquals(0.5, ret.getExposures().getRows().get(0).getMean());
        assertEquals(1, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getStandardDeviation());
        assertEquals(EXPOSURE_TITLE, ret.getExposures().getRows().get(0).getTitle());
        assertEquals(0.5, ret.getExposures().getRows().get(1).getMean());
        assertEquals(1, ret.getExposures().getRows().get(1).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(1).getStandardDeviation());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(1).getTitle());
    }

    @Test
    public void testOutcomesAlternateIdAverageAssignmentScore() throws OutcomeNotMatchingException {
        when(resultsOutcomesRequestDto.getOutcomeIds()).thenReturn(null);
        when(resultsOutcomesRequestDto.getAlternateId()).thenReturn(alternateIdDto);

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertNotNull(ret.getExperimentId());
        assertEquals(experiment.getUuid(), ret.getExperimentId());
        assertEquals(OutcomeType.AVERAGE_ASSIGNMENT_SCORE, ret.getOutcomeType());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(OUTCOME_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getMean());
        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getStandardDeviation());

        assertNotNull(ret.getExposures());
        assertNotNull(ret.getExposures().getRows());
        assertEquals(1, ret.getExposures().getRows().size());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getMean());
        assertEquals(0, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getStandardDeviation());
        assertEquals(EXPOSURE_TITLE, ret.getExposures().getRows().get(0).getTitle());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(0).getTitle());
    }

    @Test
    public void testOutcomesAlternateIdTimeOnTask() throws OutcomeNotMatchingException {
        when(resultsOutcomesRequestDto.getOutcomeIds()).thenReturn(null);
        when(resultsOutcomesRequestDto.getAlternateId()).thenReturn(alternateIdDto);
        when(alternateIdDto.getId()).thenReturn(AlternateIdType.TIME_ON_TASK.name());

        ResultsOutcomesDto ret = resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto);

        assertNotNull(ret);
        assertNotNull(ret.getExperimentId());
        assertEquals(experiment.getUuid(), ret.getExperimentId());
        assertEquals(OutcomeType.TIME_ON_TASK, ret.getOutcomeType());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(OUTCOME_TITLE, ret.getConditions().getRows().get(0).getTitle());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getMean());
        assertEquals(0, ret.getConditions().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getStandardDeviation());

        assertNotNull(ret.getExposures());
        assertNotNull(ret.getExposures().getRows());
        assertEquals(1, ret.getExposures().getRows().size());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getMean());
        assertEquals(0, ret.getExposures().getRows().get(0).getNumber());
        assertEquals(0.0, ret.getExposures().getRows().get(0).getStandardDeviation());
        assertEquals(EXPOSURE_TITLE, ret.getExposures().getRows().get(0).getTitle());
        assertEquals(OutcomesExposureOverall.EXPOSURE_OVERALL_TITLE, ret.getExposures().getRows().get(0).getTitle());
    }

    @Test
    public void testOutcomesNoOutcomesAllNull() throws OutcomeNotMatchingException {
        when(resultsOutcomesRequestDto.getOutcomeIds()).thenReturn(null);
        when(resultsOutcomesRequestDto.getAlternateId()).thenReturn(alternateIdDto);
        when(alternateIdDto.getId()).thenReturn(null);
        when(alternateIdDto.getExposures()).thenReturn(null);

        Exception exception = assertThrows(IllegalArgumentException.class, () -> { resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto); });

        assertEquals("Exception occurred processing outcomes for experiment ID: [1]. Request must contain at least one outcome.", exception.getMessage());
    }

    @Test
    public void testOutcomesNoOutcomesNoOutcomeIdsOnlyAlternateId() throws OutcomeNotMatchingException {
        when(resultsOutcomesRequestDto.getOutcomeIds()).thenReturn(null);
        when(resultsOutcomesRequestDto.getAlternateId()).thenReturn(alternateIdDto);
        when(alternateIdDto.getId()).thenReturn(AlternateIdType.AVERAGE_ASSIGNMENT_SCORE.name());
        when(alternateIdDto.getExposures()).thenReturn(null);

        Exception exception = assertThrows(IllegalArgumentException.class, () -> { resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto); });

        assertEquals("Exception occurred processing outcomes for experiment ID: [1]. Request must contain at least one outcome.", exception.getMessage());
    }

    @Test
    public void testOutcomesNoOutcomesNoOutcomeIdsOnlyAlternateExposures() throws OutcomeNotMatchingException {
        when(resultsOutcomesRequestDto.getOutcomeIds()).thenReturn(null);
        when(resultsOutcomesRequestDto.getAlternateId()).thenReturn(alternateIdDto);
        when(alternateIdDto.getId()).thenReturn(null);
        when(alternateIdDto.getExposures()).thenReturn(Collections.singletonList(UUID.randomUUID()));

        Exception exception = assertThrows(IllegalArgumentException.class, () -> { resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto); });

        assertEquals("Exception occurred processing outcomes for experiment ID: [1]. Request must contain at least one outcome.", exception.getMessage());
    }

    // the service is a shared singleton; a second dashboard load that starts while the first is still
    // gathering its data (here, run from inside it) must not swap in its own experiment's participants
    @Test
    public void testOutcomesKeepsEachExperimentsOwnData() throws OutcomeNotMatchingException {
        Experiment otherExperiment = mock(Experiment.class);
        when(otherExperiment.getExperimentId()).thenReturn(2L);
        when(otherExperiment.getConditions()).thenReturn(Collections.singletonList(condition));
        Exposure otherExposure = mock(Exposure.class);
        when(otherExposure.getExperiment()).thenReturn(otherExperiment);
        when(otherExposure.getExposureId()).thenReturn(2L);
        when(otherExposure.getTitle()).thenReturn("Other exposure");
        Participant otherParticipant = mock(Participant.class);
        when(otherParticipant.getConsent()).thenReturn(true);
        when(otherParticipant.getParticipantId()).thenReturn(2L);
        when(otherParticipant.getGroup()).thenReturn(group);
        OutcomeScore otherOutcomeScore = mock(OutcomeScore.class);
        when(otherOutcomeScore.getParticipant()).thenReturn(otherParticipant);
        when(otherOutcomeScore.getScoreNumeric()).thenReturn(8F);
        Outcome otherOutcome = mock(Outcome.class);
        when(otherOutcome.getExposure()).thenReturn(otherExposure);
        when(otherOutcome.getMaxPoints()).thenReturn(10F);
        when(otherOutcome.getOutcomeScores()).thenReturn(Collections.singletonList(otherOutcomeScore));
        ExposureGroupCondition otherExposureGroupCondition = mock(ExposureGroupCondition.class);
        when(otherExposureGroupCondition.getCondition()).thenReturn(condition);
        when(otherExposureGroupCondition.getExposure()).thenReturn(otherExposure);
        when(otherExposureGroupCondition.getGroup()).thenReturn(group);
        UUID otherOutcomeUuid = UUID.randomUUID();
        ResultsOutcomesRequestDto otherRequest = mock(ResultsOutcomesRequestDto.class);
        when(otherRequest.getOutcomeIds()).thenReturn(Collections.singletonList(otherOutcomeUuid));
        when(outcomeRepository.findByUuid(otherOutcomeUuid)).thenReturn(otherOutcome);
        when(participantRepository.findByExperiment_ExperimentId(2L)).thenReturn(Collections.singletonList(otherParticipant));
        when(exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(2L)).thenReturn(Collections.singletonList(otherExposureGroupCondition));
        List<ResultsOutcomesDto> firstResult = new ArrayList<>();

        doAnswer(invocation -> {
            firstResult.add(resultsOutcomesService.outcomes(experiment, resultsOutcomesRequestDto));
            return Collections.emptyList();
        }).when(treatmentRepository).findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(2L);

        ResultsOutcomesDto other = resultsOutcomesService.outcomes(otherExperiment, otherRequest);
        ResultsOutcomesDto first = firstResult.get(0);

        assertEquals(0.5, first.getConditions().getRows().get(0).getMean());
        assertEquals(1, first.getConditions().getRows().get(0).getNumber());
        assertEquals(EXPOSURE_TITLE, first.getExposures().getRows().get(0).getTitle());
        assertEquals(0.5, first.getExposures().getRows().get(0).getMean());

        assertEquals(0.8, other.getConditions().getRows().get(0).getMean(), 0.0001);
        assertEquals(1, other.getConditions().getRows().get(0).getNumber());
        assertEquals("Other exposure", other.getExposures().getRows().get(0).getTitle());
        assertEquals(0.8, other.getExposures().getRows().get(0).getMean(), 0.0001);
        assertEquals(1, other.getExposures().getRows().get(0).getNumber());
    }

}
