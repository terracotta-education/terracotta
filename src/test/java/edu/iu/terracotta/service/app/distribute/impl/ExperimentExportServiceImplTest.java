package edu.iu.terracotta.service.app.distribute.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.MockitoAnnotations;

import edu.iu.terracotta.base.BaseTest;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Outcome;
import edu.iu.terracotta.dao.entity.Question;
import edu.iu.terracotta.dao.entity.Treatment;
import edu.iu.terracotta.dao.model.distribute.export.AssessmentExport;
import edu.iu.terracotta.dao.model.distribute.export.AssignmentExport;
import edu.iu.terracotta.dao.model.distribute.export.Export;
import edu.iu.terracotta.dao.model.distribute.export.OutcomeExport;
import edu.iu.terracotta.dao.model.distribute.export.QuestionExport;
import edu.iu.terracotta.dao.model.distribute.export.TreatmentExport;
import edu.iu.terracotta.dao.model.dto.distribute.ExportDto;
import edu.iu.terracotta.dao.model.enums.ParticipationTypes;
import edu.iu.terracotta.exceptions.ExperimentExportException;

class ExperimentExportServiceImplTest extends BaseTest {

    @InjectMocks private ExperimentExportServiceImpl experimentExportService;

    @BeforeEach
    void beforeEach() {
        MockitoAnnotations.openMocks(this);
        setup();

        when(experiment.getTitle()).thenReturn("My Experiment");
        when(group.getExperiment()).thenReturn(experiment);
        when(platformDeployment.getBaseUrl()).thenReturn("https://institution.example.edu");
        when(ltiContextEntity.getTitle()).thenReturn("Course Title");
        when(lmsUtils.sanitize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(questionRepository.findByAssessment_Treatment_Condition_Experiment_ExperimentId(anyLong())).thenReturn(List.of(question));
        when(answerMcRepository.findByQuestion_Assessment_Treatment_Condition_Experiment_ExperimentId(anyLong())).thenReturn(List.of(answerMc));
    }

    private Export captureExport() throws ExperimentExportException, IOException {
        ArgumentCaptor<Export> captor = ArgumentCaptor.forClass(Export.class);
        experimentExportService.export(experiment);
        verify(fileStorageService).createExperimentExportFile(any(ExportDto.class), captor.capture(), anyString(), anyLong());

        return captor.getValue();
    }

    @Test
    void testExportSuccess() throws ExperimentExportException, IOException {
        ExportDto result = experimentExportService.export(experiment);

        assertNotNull(result);
        assertTrue(result.getFilename().endsWith(".zip"));
        assertEquals("application/zip", result.getMimeType());
        verify(fileStorageService).createExperimentExportFile(any(ExportDto.class), any(Export.class), anyString(), anyLong());
    }

    @Test
    void testExportMapsExperimentAndCollections() throws ExperimentExportException, IOException {
        Export export = captureExport();

        assertEquals(1, export.getAnswersMc().size());
        assertEquals(1, export.getAssessments().size());
        assertEquals(1, export.getAssignments().size());
        assertEquals(1, export.getConditions().size());
        assertEquals(1, export.getExposureGroupConditions().size());
        assertEquals(1, export.getExposures().size());
        assertEquals(1, export.getGroups().size());
        assertEquals(1, export.getOutcomes().size());
        assertEquals(1, export.getQuestions().size());
        assertEquals(1, export.getTreatments().size());
        assertEquals(experiment.getUuid().toString(), export.getExperiment().getId());
        assertEquals(ParticipationTypes.AUTO, export.getExperiment().getParticipationType());
        assertTrue(export.getExperiment().getShowConsentToPending());
        assertNull(export.getConsentDocument());
        assertEquals("https://institution.example.edu", export.getOrigin().getInstitutionUrl());
        assertEquals("Course Title", export.getOrigin().getCourseTitle());
    }

    // consent type chosen but no document uploaded yet - this NPE'd and failed course copies
    @Test
    void testExportConsentExperimentWithoutAConsentDocument() throws ExperimentExportException, IOException {
        when(experiment.getParticipationType()).thenReturn(ParticipationTypes.CONSENT);
        when(experiment.getConsentDocument()).thenReturn(null);

        Export export = captureExport();

        assertNull(export.getConsentDocument());
        assertEquals(ParticipationTypes.CONSENT, export.getExperiment().getParticipationType());
    }

    @Test
    void testExportWithConsentDocument() throws ExperimentExportException, IOException {
        when(experiment.getParticipationType()).thenReturn(ParticipationTypes.CONSENT);
        when(consentDocument.getHtml()).thenReturn("<p>consent</p>");
        when(consentDocument.getTitle()).thenReturn("Consent Title");
        when(consentDocument.getFileName()).thenReturn("xyz.pdf");

        Export export = captureExport();

        assertNotNull(export.getConsentDocument());
        assertEquals("<p>consent</p>", export.getConsentDocument().getHtml());
        assertEquals("Consent Title", export.getConsentDocument().getTitle());
        assertEquals("xyz.pdf", export.getConsentDocument().getFileName());
        assertEquals(consentDocument.getUuid().toString(), export.getConsentDocument().getId());
        assertEquals(experiment.getUuid().toString(), export.getConsentDocument().getExperimentId());
    }

    @Test
    void testExportWithIntegrationQuestion() throws ExperimentExportException, IOException {
        when(question.isIntegration()).thenReturn(true);
        when(integrationClient.isEnabled()).thenReturn(true);

        Export export = captureExport();

        assertEquals(1, export.getIntegrations().size());
        assertEquals(1, export.getIntegrationClients().size());
        assertEquals(1, export.getIntegrationConfigurations().size());
        assertTrue(export.getIntegrationClients().get(0).isEnabled());
        assertEquals(integration.getUuid().toString(), export.getIntegrations().get(0).getId());
        assertEquals(question.getUuid().toString(), export.getIntegrations().get(0).getQuestionId());
    }

    @Test
    void testExportWithMcQuestionRandomizeAnswers() throws ExperimentExportException, IOException {
        when(question.isMC()).thenReturn(true);
        when(questionMcRepository.findByQuestionId(anyLong())).thenReturn(Optional.of(questionMc));
        when(questionMc.isRandomizeAnswers()).thenReturn(true);

        Export export = captureExport();

        assertTrue(export.getQuestions().get(0).isRandomizeAnswers());
    }

    @Test
    void testExportDedupesAssignmentsByTreatment() throws ExperimentExportException, IOException {
        Treatment secondTreatment = mock(Treatment.class);
        when(secondTreatment.getAssessment()).thenReturn(assessment);
        when(secondTreatment.getAssignment()).thenReturn(assignment);
        when(secondTreatment.getCondition()).thenReturn(condition);
        when(secondTreatment.getUuid()).thenReturn(UUID.randomUUID());
        when(treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(anyLong())).thenReturn(List.of(treatment, secondTreatment));

        Export export = captureExport();

        assertEquals(1, export.getAssignments().size());
        assertEquals(2, export.getTreatments().size());
    }

    @Test
    void testExportSkipsTreatmentsWithoutAnAssessmentYet() throws ExperimentExportException, IOException {
        Treatment treatmentWithoutAssessment = mock(Treatment.class);
        when(treatmentWithoutAssessment.getAssessment()).thenReturn(null);
        when(treatmentWithoutAssessment.getAssignment()).thenReturn(assignment);
        when(treatmentWithoutAssessment.getCondition()).thenReturn(condition);
        when(treatmentWithoutAssessment.getUuid()).thenReturn(UUID.randomUUID());
        when(treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(anyLong())).thenReturn(List.of(treatment, treatmentWithoutAssessment));

        Export export = captureExport();

        assertEquals(1, export.getAssessments().size());
        assertEquals(2, export.getTreatments().size());
        assertNull(export.getTreatments().get(1).getAssessmentId());
    }

    // the service is a shared singleton; an export must not carry over or pick up another
    // experiment's data (instructor exports and @Async course copies run side by side)
    @Test
    void testExportsOfDifferentExperimentsEachContainOnlyTheirOwnData() throws ExperimentExportException, IOException {
        Experiment otherExperiment = mock(Experiment.class);
        when(otherExperiment.getExperimentId()).thenReturn(2L);
        when(otherExperiment.getUuid()).thenReturn(UUID.randomUUID());
        when(otherExperiment.getTitle()).thenReturn("Other Experiment");
        when(otherExperiment.getParticipationType()).thenReturn(ParticipationTypes.AUTO);
        when(otherExperiment.getPlatformDeployment()).thenReturn(platformDeployment);
        when(otherExperiment.getLtiContextEntity()).thenReturn(ltiContextEntity);

        Assignment otherAssignment = mock(Assignment.class);
        when(otherAssignment.getAssignmentId()).thenReturn(2L);
        when(otherAssignment.getExposure()).thenReturn(exposure);
        when(otherAssignment.getUuid()).thenReturn(UUID.randomUUID());
        Assessment otherAssessment = mock(Assessment.class);
        when(otherAssessment.getUuid()).thenReturn(UUID.randomUUID());
        Treatment otherTreatment = mock(Treatment.class);
        when(otherTreatment.getAssessment()).thenReturn(otherAssessment);
        when(otherTreatment.getAssignment()).thenReturn(otherAssignment);
        when(otherTreatment.getCondition()).thenReturn(condition);
        when(otherTreatment.getUuid()).thenReturn(UUID.randomUUID());
        when(otherAssessment.getTreatment()).thenReturn(otherTreatment);
        Question otherQuestion = mock(Question.class);
        when(otherQuestion.getAssessment()).thenReturn(otherAssessment);
        when(otherQuestion.getUuid()).thenReturn(UUID.randomUUID());
        Outcome otherOutcome = mock(Outcome.class);
        when(otherOutcome.getExposure()).thenReturn(exposure);
        when(otherOutcome.getUuid()).thenReturn(UUID.randomUUID());

        when(treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(2L)).thenReturn(List.of(otherTreatment));
        when(groupRepository.findByExperiment_ExperimentId(2L)).thenReturn(List.of());
        when(questionRepository.findByAssessment_Treatment_Condition_Experiment_ExperimentId(2L)).thenReturn(List.of(otherQuestion));
        when(answerMcRepository.findByQuestion_Assessment_Treatment_Condition_Experiment_ExperimentId(2L)).thenReturn(List.of());
        when(exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(2L)).thenReturn(List.of());
        when(outcomeRepository.findByExposure_Experiment_ExperimentId(2L)).thenReturn(List.of(otherOutcome));

        experimentExportService.export(experiment);
        experimentExportService.export(otherExperiment);

        ArgumentCaptor<Export> captor = ArgumentCaptor.forClass(Export.class);
        verify(fileStorageService, times(2)).createExperimentExportFile(any(ExportDto.class), captor.capture(), anyString(), anyLong());
        Export first = captor.getAllValues().get(0);
        Export second = captor.getAllValues().get(1);

        assertEquals(experiment.getUuid().toString(), first.getExperiment().getId());
        assertEquals(List.of(assignment.getUuid().toString()), first.getAssignments().stream().map(AssignmentExport::getId).toList());
        assertEquals(List.of(question.getUuid().toString()), first.getQuestions().stream().map(QuestionExport::getId).toList());
        assertEquals(List.of(outcome.getUuid().toString()), first.getOutcomes().stream().map(OutcomeExport::getId).toList());
        assertEquals(1, first.getGroups().size());
        assertEquals(1, first.getAnswersMc().size());

        assertEquals(otherExperiment.getUuid().toString(), second.getExperiment().getId());
        assertEquals(List.of(otherAssignment.getUuid().toString()), second.getAssignments().stream().map(AssignmentExport::getId).toList());
        assertEquals(List.of(otherAssessment.getUuid().toString()), second.getAssessments().stream().map(AssessmentExport::getId).toList());
        assertEquals(List.of(otherTreatment.getUuid().toString()), second.getTreatments().stream().map(TreatmentExport::getId).toList());
        assertEquals(List.of(otherQuestion.getUuid().toString()), second.getQuestions().stream().map(QuestionExport::getId).toList());
        assertEquals(List.of(otherOutcome.getUuid().toString()), second.getOutcomes().stream().map(OutcomeExport::getId).toList());
        assertTrue(second.getGroups().isEmpty());
        assertTrue(second.getAnswersMc().isEmpty());
        assertTrue(second.getConditions().isEmpty());
        assertTrue(second.getExposures().isEmpty());
        verify(fileStorageService).createExperimentExportFile(any(ExportDto.class), any(Export.class), anyString(), eq(2L));
    }

    @Test
    void testExportThrowsExperimentExportExceptionOnIoException() throws IOException {
        doThrow(new IOException("disk full")).when(fileStorageService).createExperimentExportFile(any(ExportDto.class), any(Export.class), anyString(), anyLong());

        ExperimentExportException exception = assertThrows(ExperimentExportException.class, () -> experimentExportService.export(experiment));

        assertEquals(String.format("Error occurred creating experiment ID: [%s] export", experiment.getUuid()), exception.getMessage());
        assertNotNull(exception.getCause());
    }

    @Test
    void testDistinctByKeyFiltersDuplicates() {
        Predicate<String> predicate = ExperimentExportServiceImpl.distinctByKey(String::length);

        assertTrue(predicate.test("a"));
        assertFalse(predicate.test("b"));
        assertTrue(predicate.test("bb"));
    }


    // the title becomes the export's directory and file name, so it's kept to one path segment
    // whatever the LMS's sanitize leaves (Canvas's leaves it as is)
    @Test
    public void testExportFileNameSegment() {
        assertEquals("My_Experiment-2", ExperimentExportServiceImpl.exportFileNameSegment("My_Experiment-2"));
        assertEquals("______etc_passwd", ExperimentExportServiceImpl.exportFileNameSegment("../../etc/passwd"));
        assertEquals("a_b_c_d", ExperimentExportServiceImpl.exportFileNameSegment("a\\b:c.d"));
        assertEquals("Expérience_1", ExperimentExportServiceImpl.exportFileNameSegment("Expérience 1"));
        assertEquals("experiment", ExperimentExportServiceImpl.exportFileNameSegment(null));
        assertEquals("experiment", ExperimentExportServiceImpl.exportFileNameSegment(""));
    }
}
