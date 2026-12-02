package edu.iu.terracotta.service.app.dashboard.results.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.MockitoAnnotations;

import edu.iu.terracotta.base.BaseTest;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Condition;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Group;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.entity.Treatment;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.ResultsOverviewDto;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewCondition;
import edu.iu.terracotta.dao.model.dto.dashboard.results.overview.condition.OverviewConditionSingle;
import edu.iu.terracotta.dao.model.enums.ExposureTypes;

public class ResultsOverviewServiceImplTest extends BaseTest {

    @InjectMocks private ResultsOverviewServiceImpl resultsOverviewService;

    @BeforeEach
    public void beforeEach() {
        MockitoAnnotations.openMocks(this);

        setup();

        when(assessmentRepository.findByTreatment_Assignment_AssignmentId(anyLong())).thenReturn(Arrays.asList(assessment, assessment));
        when(assessmentRepository.findByTreatment_Assignment_AssignmentIdIn(any())).thenReturn(Arrays.asList(assessment, assessment));
        when(assignmentRepository.findByExposure_Experiment_ExperimentId(anyLong())).thenReturn(Arrays.asList(assignment, assignment));
        when(exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(anyLong())).thenReturn(Collections.singletonList(exposureGroupCondition));
        when(participantRepository.findByExperiment_ExperimentId(anyLong())).thenReturn(Collections.singletonList(participant));
        when(submissionRepository.countByAssessment_AssessmentId(anyLong())).thenReturn(1L);
        when(submissionRepository.countByAssessment_Treatment_Assignment_AssignmentId(anyLong())).thenReturn(1L);
        when(treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(anyLong())).thenReturn(Arrays.asList(treatment, treatment));

        when(assessmentSubmissionService.calculateMaxScore(any(Assessment.class))).thenReturn(1F);
        when(submissionService.getScoreFromMultipleSubmissions(any(Participant.class), any(Assessment.class))).thenReturn(1F);
        when(submissionService.getScoresFromMultipleSubmissions(any(), any(Assessment.class))).thenReturn(Collections.singletonMap(1L, 1F));

        when(assessment.getQuestions()).thenReturn(Collections.emptyList());
        when(experiment.getExposureType()).thenReturn(ExposureTypes.BETWEEN);
    }

    @Test
    void testOverview() {
        when(experiment.getConditions()).thenReturn(Arrays.asList(condition, condition));
        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(1.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(3, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(0.0, ret.getConditions().getRows().get(1).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(1).getSubmissionCount());
        assertEquals(0.0, ret.getConditions().getRows().get(2).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(2).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewSingleConditionExperiment() {
        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(1.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewSingleCondition() {
        when(treatmentRepository.findByAssignment_AssignmentIdOrderByCondition_ConditionIdAsc(anyLong())).thenReturn(Arrays.asList(treatment, treatment));
        when(treatmentRepository.findByAssignment_AssignmentIdInOrderByCondition_ConditionIdAsc(any())).thenReturn(Arrays.asList(treatment, treatment));
        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(1.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewNoAssignments() {
        when(assignmentRepository.findByExposure_Experiment_ExperimentId(anyLong())).thenReturn(Collections.emptyList());

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNull(ret.getAssignments().getRows());

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewNoAssignmentScores() {
        when(submissionService.getScoreFromMultipleSubmissions(any(Participant.class), any(Assessment.class))).thenReturn(null);
        when(submissionService.getScoresFromMultipleSubmissions(any(), any(Assessment.class))).thenReturn(Collections.emptyMap());

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(0.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewNoConsentedParticipants() {
        when(participant.getConsent()).thenReturn(false);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(0.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(0.0, ret.getParticipants().getConsentRate());
        assertEquals(0, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewNoParticipants() {
        when(participantRepository.findByExperiment_ExperimentId(anyLong())).thenReturn(Collections.emptyList());

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(0.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(0, ret.getParticipants().getClassEnrollment());
        assertEquals(0.0, ret.getParticipants().getConsentRate());
        assertEquals(0, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewOnlyTestStudentParticipants() {
        when(participant.isTestStudent()).thenReturn(true);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(0.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(0, ret.getParticipants().getClassEnrollment());
        assertEquals(0.0, ret.getParticipants().getConsentRate());
        assertEquals(0, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewNoConditions() {
        when(experiment.getConditions()).thenReturn(Collections.emptyList());

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(1.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNull(ret.getConditions().getRows());
        assertNull(ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testOverviewNoSubmissions() {
        when(submissionRepository.countByAssessment_AssessmentId(anyLong())).thenReturn(0L);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());

        ret.getAssignments().getRows()
            .forEach(row -> {
                assertEquals(1.0, row.getAverageGrade());
                assertEquals(0.0, row.getStandardDeviation());
            }
        );

        assertNotNull(ret.getConditions());
        assertNotNull(ret.getConditions().getRows());
        assertEquals(1, ret.getConditions().getRows().size());
        assertEquals(0.0, ret.getConditions().getRows().get(0).getSubmissionRate());
        assertEquals(0, ret.getConditions().getRows().get(0).getSubmissionCount());
        assertEquals(ExposureTypes.BETWEEN, ret.getConditions().getExposureType());

        assertNotNull(ret.getParticipants());
        assertEquals(1, ret.getParticipants().getClassEnrollment());
        assertEquals(1.0, ret.getParticipants().getConsentRate());
        assertEquals(1, ret.getParticipants().getCount());
    }

    @Test
    void testCalculateOpenAssignmentLockNullUnlockNullTrue() {
        when(lmsAssignment.getLockAt()).thenReturn(null);
        when(lmsAssignment.getUnlockAt()).thenReturn(null);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertTrue(ret.getAssignments().getRows().get(0).isOpen());
    }

    @Test
    void testCalculateOpenAssignmentUnlockNullTrue() {
        Date lock = new Date();
        lock.setTime(lock.getTime() + (60 * 1000)); // add 1 minute in future
        when(lmsAssignment.getLockAt()).thenReturn(lock);
        when(lmsAssignment.getUnlockAt()).thenReturn(null);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertTrue(ret.getAssignments().getRows().get(0).isOpen());
    }

    @Test
    void testCalculateOpenAssignmentUnlockNullFalse() {
        Date lock = new Date();
        lock.setTime(lock.getTime() - (60 * 1000)); // add 1 minute in past
        when(lmsAssignment.getLockAt()).thenReturn(lock);
        when(lmsAssignment.getUnlockAt()).thenReturn(null);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertFalse(ret.getAssignments().getRows().get(0).isOpen());
    }

    @Test
    void testCalculateOpenAssignmentLockNullTrue() {
        Date unlock = new Date();
        unlock.setTime(unlock.getTime() - (60 * 1000)); // add 1 minute in past
        when(lmsAssignment.getLockAt()).thenReturn(null);
        when(lmsAssignment.getUnlockAt()).thenReturn(unlock);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertTrue(ret.getAssignments().getRows().get(0).isOpen());
    }

    @Test
    void testCalculateOpenAssignmentLockNullFalse() {
        Date unlock = new Date();
        unlock.setTime(unlock.getTime() + (60 * 1000)); // add 1 minute in future
        when(lmsAssignment.getLockAt()).thenReturn(null);
        when(lmsAssignment.getUnlockAt()).thenReturn(unlock);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertFalse(ret.getAssignments().getRows().get(0).isOpen());
    }

    @Test
    void testCalculateOpenAssignmentTrue() {
        Date unlock = new Date();
        unlock.setTime(unlock.getTime() - (60 * 1000)); // add 1 minute in past
        Date lock = new Date();
        lock.setTime(lock.getTime() + (60 * 1000)); // add 1 minute in future
        when(lmsAssignment.getLockAt()).thenReturn(lock);
        when(lmsAssignment.getUnlockAt()).thenReturn(unlock);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertTrue(ret.getAssignments().getRows().get(0).isOpen());
    }

    @Test
    void testCalculateOpenAssignmentFalse() {
        Date unlock = new Date();
        unlock.setTime(unlock.getTime() + (60 * 1000)); // add 1 minute in future
        Date lock = new Date();
        lock.setTime(lock.getTime() - (60 * 1000)); // add 1 minute in past
        when(lmsAssignment.getLockAt()).thenReturn(lock);
        when(lmsAssignment.getUnlockAt()).thenReturn(unlock);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertFalse(ret.getAssignments().getRows().get(0).isOpen());
    }

    // LMS assignment metadata (open/lock dates) must come from one course-wide LMS call, not one
    // call per assignment - each is a real network round trip to Canvas/Brightspace
    @Test
    void testOverviewFetchesLmsAssignmentsInOneBatchedCall() throws Exception {
        resultsOverviewService.overview(experiment, securedInfo);

        verify(assignmentService, times(1)).getAllAssignmentsForLmsCourse(securedInfo);
        verify(assignmentService, never()).getLmsAssignmentById(anyString(), any());
    }

    // a failure reaching the LMS (e.g. a rejected OAuth token) shouldn't take down the whole
    // overview - the assignments themselves already came from our own DB
    @Test
    void testOverviewLmsFailureStillReturnsAssignments() throws Exception {
        doThrow(new ApiException("Failed to get the list of assignments Canvas course")).when(assignmentService).getAllAssignmentsForLmsCourse(securedInfo);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertNotNull(ret);
        assertNotNull(ret.getAssignments());
        assertNotNull(ret.getAssignments().getRows());
        assertEquals(3, ret.getAssignments().getRows().size());
        // no LMS assignment found for any of them -> treated as open by default
        assertTrue(ret.getAssignments().getRows().get(0).isOpen());
    }

    // same as testOverviewDoesNotCountInProgressSubmission, but for the "Components with only one
    // version" condition row - it used a separate, unfiltered submissionRepository.countByAssessment_
    // AssessmentId(...) count instead of the already-filtered experimentSubmissions list the sibling
    // per-condition rows use, so it counted in-progress (and non-consented/revoked) submissions too
    @Test
    void testOverviewSingleConditionRowDoesNotCountInProgressSubmission() {
        when(experiment.getConditions()).thenReturn(Arrays.asList(condition, condition));
        when(submission.getDateSubmitted()).thenReturn(null);
        when(submissionRepository.findByParticipant_Experiment_ExperimentId(anyLong())).thenReturn(Collections.singletonList(submission));

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertEquals(3, ret.getConditions().getRows().size());
        assertEquals(0, ret.getConditions().getRows().get(2).getSubmissionCount());
    }

    // a Submission row is created as soon as an assessment is opened, before the participant has
    // actually submitted anything - an in-progress attempt (dateSubmitted null) must not count
    // toward the "Number of submissions" shown for a component
    @Test
    void testOverviewDoesNotCountInProgressSubmission() {
        when(submission.getDateSubmitted()).thenReturn(null);
        when(submissionRepository.findByParticipant_Experiment_ExperimentId(anyLong())).thenReturn(Collections.singletonList(submission));

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        assertEquals(0, ret.getAssignments().getRows().get(0).getSubmissionCount());
    }

    // the service is a shared singleton; a second dashboard load that starts while the first is still
    // gathering its data (here, run from inside it) must not swap in its own experiment's data
    @Test
    void testOverviewKeepsEachExperimentsOwnData() {
        Experiment otherExperiment = mock(Experiment.class);
        when(otherExperiment.getExperimentId()).thenReturn(2L);
        when(otherExperiment.getConditions()).thenReturn(Collections.singletonList(condition));
        when(otherExperiment.getExposureType()).thenReturn(ExposureTypes.BETWEEN);
        Participant otherParticipant = mock(Participant.class);
        when(otherParticipant.getConsent()).thenReturn(true);
        List<ResultsOverviewDto> firstResult = new ArrayList<>();

        when(assignmentRepository.findByExposure_Experiment_ExperimentId(2L)).thenReturn(Collections.singletonList(assignment));
        doAnswer(invocation -> {
            firstResult.add(resultsOverviewService.overview(experiment, securedInfo));
            return Arrays.asList(otherParticipant, otherParticipant, otherParticipant);
        }).when(participantRepository).findByExperiment_ExperimentId(2L);

        ResultsOverviewDto other = resultsOverviewService.overview(otherExperiment, securedInfo);
        ResultsOverviewDto first = firstResult.get(0);

        assertEquals(3, first.getAssignments().getRows().size());
        assertEquals(2, first.getParticipants().getAssignmentCount());
        assertEquals(1, first.getParticipants().getClassEnrollment());

        assertEquals(2, other.getAssignments().getRows().size());
        assertEquals(1, other.getParticipants().getAssignmentCount());
        assertEquals(3, other.getParticipants().getClassEnrollment());
        assertEquals(3, other.getParticipants().getCount());
    }

    private Condition condition1;
    private Condition condition2;

    /**
     * A two-condition experiment:
     * - assignment 10 has a treatment for each condition (multi-condition)
     * - assignment 20 has a treatment for condition 1 only (single-condition)
     * - group 1 gets condition 1, group 2 gets condition 2
     * - participants 1 and 2 are in group 1; participants 3 and 4 are in group 2; all consented
     * - submissions: participants 1 and 2 on assignment 10 (condition 1), participant 3 on
     *   assignment 10 (condition 2), participant 1 on assignment 20
     */
    private void setupTwoConditionExperiment(boolean testStudents) {
        condition1 = mockCondition(1L, "Condition 1");
        condition2 = mockCondition(2L, "Condition 2");
        Assignment multiConditionAssignment = mockAssignment(10L);
        Assignment singleConditionAssignment = mockAssignment(20L);
        Treatment treatment1 = mockTreatment(101L, multiConditionAssignment, condition1);
        Treatment treatment2 = mockTreatment(102L, multiConditionAssignment, condition2);
        Treatment treatment3 = mockTreatment(103L, singleConditionAssignment, condition1);
        Assessment assessment1 = mockAssessment(1001L, treatment1);
        Assessment assessment2 = mockAssessment(1002L, treatment2);
        Assessment assessment3 = mockAssessment(1003L, treatment3);
        Group group1 = mockGroup(1L);
        Group group2 = mockGroup(2L);
        Participant participant1 = mockParticipant(1L, group1, testStudents);
        Participant participant2 = mockParticipant(2L, group1, testStudents);
        Participant participant3 = mockParticipant(3L, group2, testStudents);
        Participant participant4 = mockParticipant(4L, group2, testStudents);

        when(experiment.getConditions()).thenReturn(Arrays.asList(condition1, condition2));
        when(assignmentRepository.findByExposure_Experiment_ExperimentId(anyLong())).thenReturn(Arrays.asList(multiConditionAssignment, singleConditionAssignment));
        when(treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(anyLong())).thenReturn(Arrays.asList(treatment1, treatment3, treatment2));
        when(treatmentRepository.findByAssignment_AssignmentIdInOrderByCondition_ConditionIdAsc(any())).thenReturn(Arrays.asList(treatment1, treatment3, treatment2));
        when(assessmentRepository.findByTreatment_Assignment_AssignmentIdIn(any())).thenReturn(Arrays.asList(assessment1, assessment2, assessment3));
        ExposureGroupCondition exposureGroupCondition1 = mockExposureGroupCondition(condition1, group1);
        ExposureGroupCondition exposureGroupCondition2 = mockExposureGroupCondition(condition2, group2);
        List<Submission> submissions = Arrays.asList(
            mockSubmission(participant1, assessment1),
            mockSubmission(participant2, assessment1),
            mockSubmission(participant3, assessment2),
            mockSubmission(participant1, assessment3)
        );
        when(exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(anyLong())).thenReturn(Arrays.asList(exposureGroupCondition1, exposureGroupCondition2));
        when(participantRepository.findByExperiment_ExperimentId(anyLong())).thenReturn(Arrays.asList(participant1, participant2, participant3, participant4));
        when(submissionRepository.findByParticipant_Experiment_ExperimentId(anyLong())).thenReturn(submissions);
    }

    private Condition mockCondition(long conditionId, String name) {
        Condition mockCondition = mock(Condition.class);
        when(mockCondition.getConditionId()).thenReturn(conditionId);
        when(mockCondition.getName()).thenReturn(name);
        when(mockCondition.getUuid()).thenReturn(UUID.randomUUID());

        return mockCondition;
    }

    private Assignment mockAssignment(long assignmentId) {
        Assignment mockAssignment = mock(Assignment.class);
        when(mockAssignment.getAssignmentId()).thenReturn(assignmentId);
        when(mockAssignment.getTitle()).thenReturn("Assignment " + assignmentId);
        when(mockAssignment.getUuid()).thenReturn(UUID.randomUUID());

        return mockAssignment;
    }

    private Treatment mockTreatment(long treatmentId, Assignment treatmentAssignment, Condition treatmentCondition) {
        Treatment mockTreatment = mock(Treatment.class);
        when(mockTreatment.getTreatmentId()).thenReturn(treatmentId);
        when(mockTreatment.getAssignment()).thenReturn(treatmentAssignment);
        when(mockTreatment.getCondition()).thenReturn(treatmentCondition);

        return mockTreatment;
    }

    private Assessment mockAssessment(long assessmentId, Treatment assessmentTreatment) {
        Assessment mockAssessment = mock(Assessment.class);
        when(mockAssessment.getAssessmentId()).thenReturn(assessmentId);
        when(mockAssessment.getTreatment()).thenReturn(assessmentTreatment);
        when(mockAssessment.getQuestions()).thenReturn(Collections.emptyList());
        when(assessmentTreatment.getAssessment()).thenReturn(mockAssessment);

        return mockAssessment;
    }

    private Group mockGroup(long groupId) {
        Group mockGroup = mock(Group.class);
        when(mockGroup.getGroupId()).thenReturn(groupId);

        return mockGroup;
    }

    private Participant mockParticipant(long participantId, Group participantGroup, boolean testStudent) {
        Participant mockParticipant = mock(Participant.class);
        when(mockParticipant.getParticipantId()).thenReturn(participantId);
        when(mockParticipant.getGroup()).thenReturn(participantGroup);
        when(mockParticipant.getConsent()).thenReturn(true);
        when(mockParticipant.isTestStudent()).thenReturn(testStudent);

        return mockParticipant;
    }

    private ExposureGroupCondition mockExposureGroupCondition(Condition egcCondition, Group egcGroup) {
        ExposureGroupCondition mockExposureGroupCondition = mock(ExposureGroupCondition.class);
        when(mockExposureGroupCondition.getCondition()).thenReturn(egcCondition);
        when(mockExposureGroupCondition.getGroup()).thenReturn(egcGroup);

        return mockExposureGroupCondition;
    }

    private Submission mockSubmission(Participant submissionParticipant, Assessment submissionAssessment) {
        Submission mockSubmission = mock(Submission.class);
        when(mockSubmission.getParticipant()).thenReturn(submissionParticipant);
        when(mockSubmission.getAssessment()).thenReturn(submissionAssessment);
        when(mockSubmission.getDateSubmitted()).thenReturn(new java.sql.Timestamp(System.currentTimeMillis()));

        return mockSubmission;
    }

    // each condition's row counts only its multi-condition assignment's submissions, rated over the
    // participants in that condition's groups; the single-condition assignment gets its own row,
    // rated over every consented participant
    @Test
    void testOverviewMultiConditionCountsEachConditionsOwnParticipants() {
        setupTwoConditionExperiment(false);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        List<OverviewCondition> rows = ret.getConditions().getRows();
        assertEquals(3, rows.size());

        // condition 1: assignment 10's two submissions (assignment 20's is left out), over group 1's 2 participants
        assertEquals("Condition 1", rows.get(0).getTitle());
        assertEquals(2, rows.get(0).getSubmissionCount());
        assertEquals(1.0, rows.get(0).getSubmissionRate());

        // condition 2: one submission over group 2's 2 participants
        assertEquals("Condition 2", rows.get(1).getTitle());
        assertEquals(1, rows.get(1).getSubmissionCount());
        assertEquals(0.5, rows.get(1).getSubmissionRate());

        // single-condition row: assignment 20's one submission over all 4 consented participants
        assertEquals(OverviewConditionSingle.CONDITION_SINGLE_TITLE, rows.get(2).getTitle());
        assertEquals(1, rows.get(2).getSubmissionCount());
        assertEquals(0.25, rows.get(2).getSubmissionRate());
    }

    // test students are left out of the participants, but their submissions are filtered only on
    // consent and so still count; with no consented participants to rate them over, every rate
    // stays 0 rather than dividing by zero
    @Test
    void testOverviewMultiConditionSubmissionsWithNoConsentedParticipants() {
        setupTwoConditionExperiment(true);

        ResultsOverviewDto ret = resultsOverviewService.overview(experiment, securedInfo);

        List<OverviewCondition> rows = ret.getConditions().getRows();
        assertEquals(3, rows.size());
        assertEquals(2, rows.get(0).getSubmissionCount());
        assertEquals(0.0, rows.get(0).getSubmissionRate());
        assertEquals(1, rows.get(1).getSubmissionCount());
        assertEquals(0.0, rows.get(1).getSubmissionRate());
        assertEquals(OverviewConditionSingle.CONDITION_SINGLE_TITLE, rows.get(2).getTitle());
        assertEquals(1, rows.get(2).getSubmissionCount());
        assertEquals(0.0, rows.get(2).getSubmissionRate());
    }

}
