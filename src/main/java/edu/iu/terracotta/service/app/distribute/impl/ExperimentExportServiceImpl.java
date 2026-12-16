package edu.iu.terracotta.service.app.distribute.impl;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import edu.iu.terracotta.connectors.generic.service.lms.LmsUtils;
import edu.iu.terracotta.dao.entity.AnswerMc;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Group;
import edu.iu.terracotta.dao.entity.Outcome;
import edu.iu.terracotta.dao.entity.Question;
import edu.iu.terracotta.dao.entity.Treatment;
import edu.iu.terracotta.dao.entity.integrations.Integration;
import edu.iu.terracotta.dao.model.distribute.export.AnswerMcExport;
import edu.iu.terracotta.dao.model.distribute.export.AssessmentExport;
import edu.iu.terracotta.dao.model.distribute.export.AssignmentExport;
import edu.iu.terracotta.dao.model.distribute.export.ConditionExport;
import edu.iu.terracotta.dao.model.distribute.export.ConsentDocumentExport;
import edu.iu.terracotta.dao.model.distribute.export.ExperimentExport;
import edu.iu.terracotta.dao.model.distribute.export.Export;
import edu.iu.terracotta.dao.model.distribute.export.ExposureExport;
import edu.iu.terracotta.dao.model.distribute.export.ExposureGroupConditionExport;
import edu.iu.terracotta.dao.model.distribute.export.GroupExport;
import edu.iu.terracotta.dao.model.distribute.export.IntegrationClientExport;
import edu.iu.terracotta.dao.model.distribute.export.IntegrationConfigurationExport;
import edu.iu.terracotta.dao.model.distribute.export.IntegrationExport;
import edu.iu.terracotta.dao.model.distribute.export.OriginExport;
import edu.iu.terracotta.dao.model.distribute.export.OutcomeExport;
import edu.iu.terracotta.dao.model.distribute.export.QuestionExport;
import edu.iu.terracotta.dao.model.distribute.export.TreatmentExport;
import edu.iu.terracotta.dao.model.dto.distribute.ExportDto;
import edu.iu.terracotta.dao.model.enums.ParticipationTypes;
import edu.iu.terracotta.dao.repository.AnswerMcRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.GroupRepository;
import edu.iu.terracotta.dao.repository.OutcomeRepository;
import edu.iu.terracotta.dao.repository.QuestionMcRepository;
import edu.iu.terracotta.dao.repository.QuestionRepository;
import edu.iu.terracotta.dao.repository.TreatmentRepository;
import edu.iu.terracotta.exceptions.ExperimentExportException;
import edu.iu.terracotta.service.app.FileStorageService;
import edu.iu.terracotta.service.app.distribute.ExperimentExportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("PMD.GuardLogStatement")
public class ExperimentExportServiceImpl implements ExperimentExportService {

    private final AnswerMcRepository answerMcRepository;
    private final ExposureGroupConditionRepository exposureGroupConditionRepository;
    private final GroupRepository groupRepository;
    private final OutcomeRepository outcomeRepository;
    private final QuestionRepository questionRepository;
    private final QuestionMcRepository questionMcRepository;
    private final TreatmentRepository treatmentRepository;
    private final FileStorageService fileStorageService;
    private final LmsUtils lmsUtils;

    /**
     * Everything one export reads, gathered by {@link #prepareData(Experiment)}.
     * This service is a shared singleton, and instructor exports and @Async course copies
     * can run at the same time, so this state is kept per call rather than in fields
     * (fields let one export pick up another experiment's assignments, questions or outcomes).
     */
    private record ExportData(
        Experiment experiment,
        List<AnswerMc> answersMc,
        List<Assessment> assessments,
        List<Assignment> assignments,
        List<ExposureGroupCondition> exposureGroupConditions,
        List<Group> groups,
        List<Integration> integrations,
        List<Outcome> outcomes,
        List<Question> questions,
        List<Treatment> treatments
    ) {}

    @Override
    public ExportDto export(Experiment experiment) throws ExperimentExportException {
        ExportData data = prepareData(experiment);

        Export export = Export.builder()
            .answersMc(answerMcExport(data))
            .assessments(assessmentExport(data))
            .assignments(assignmentExport(data))
            .conditions(conditionExport(data))
            .consentDocument(consentDocumentExport(data))
            .experiment(experimentExport(data))
            .exposureGroupConditions(exposureGroupConditionExport(data))
            .exposures(exposureExport(data))
            .groups(groupExport(data))
            .integrationClients(integrationClientExport(data))
            .integrationConfigurations(integrationConfigurationExport(data))
            .integrations(integrationExport(data))
            .origin(originExport(data))
            .outcomes(outcomeExport(data))
            .questions(questionExport(data))
            .treatments(treatmentExport(data))
            .build();

        return createExportFile(export, data.experiment());
    }

    private List<AnswerMcExport> answerMcExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.answersMc()).stream()
            .map(
                answerMc ->
                    AnswerMcExport.builder()
                        .answerOrder(answerMc.getAnswerOrder())
                        .correct(answerMc.getCorrect())
                        .html(answerMc.getHtml())
                        .id(answerMc.getUuid().toString())
                        .questionId(answerMc.getQuestion().getUuid().toString())
                        .build()
            )
            .toList();
    }

    private List<AssessmentExport> assessmentExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.assessments()).stream()
            .map(
                assessment ->
                    AssessmentExport.builder()
                        .allowStudentViewCorrectAnswers(assessment.isAllowStudentViewCorrectAnswers())
                        .allowStudentViewResponses(assessment.isAllowStudentViewResponses())
                        .autoSubmit(assessment.isAutoSubmit())
                        .cumulativeScoringInitialPercentage(assessment.getCumulativeScoringInitialPercentage())
                        .hoursBetweenSubmissions(assessment.getHoursBetweenSubmissions())
                        .html(assessment.getHtml())
                        .id(assessment.getUuid().toString())
                        .multipleSubmissionScoringScheme(assessment.getMultipleSubmissionScoringScheme())
                        .numOfSubmissions(assessment.getNumOfSubmissions())
                        .studentViewCorrectAnswersAfter(assessment.getStudentViewCorrectAnswersAfter())
                        .studentViewCorrectAnswersBefore(assessment.getStudentViewCorrectAnswersBefore())
                        .studentViewResponsesAfter(assessment.getStudentViewResponsesAfter())
                        .studentViewResponsesBefore(assessment.getStudentViewResponsesBefore())
                        .title(assessment.getTitle())
                        .treatmentId(assessment.getTreatment().getUuid().toString())
                        .build()
            )
            .toList();
    }

    private List<AssignmentExport> assignmentExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.assignments()).stream()
            .map(
                assignment ->
                    AssignmentExport.builder()
                        .allowStudentViewCorrectAnswers(assignment.isAllowStudentViewCorrectAnswers())
                        .allowStudentViewResponses(assignment.isAllowStudentViewResponses())
                        .assignmentOrder(assignment.getAssignmentOrder())
                        .cumulativeScoringInitialPercentage(assignment.getCumulativeScoringInitialPercentage())
                        .exposureId(assignment.getExposure().getUuid().toString())
                        .hoursBetweenSubmissions(assignment.getHoursBetweenSubmissions())
                        .id(assignment.getUuid().toString())
                        .multipleSubmissionScoringScheme(assignment.getMultipleSubmissionScoringScheme())
                        .numOfSubmissions(assignment.getNumOfSubmissions())
                        .studentViewCorrectAnswersAfter(assignment.getStudentViewCorrectAnswersAfter())
                        .studentViewCorrectAnswersBefore(assignment.getStudentViewCorrectAnswersBefore())
                        .studentViewResponsesAfter(assignment.getStudentViewResponsesAfter())
                        .studentViewResponsesBefore(assignment.getStudentViewResponsesBefore())
                        .title(assignment.getTitle())
                        .build()
            )
            .toList();
    }

    private List<ConditionExport> conditionExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.experiment().getConditions()).stream()
            .map(
                condition ->
                    ConditionExport.builder()
                        .defaultCondition(condition.getDefaultCondition())
                        .distributionPct(condition.getDistributionPct())
                        .experimentId(condition.getExperiment().getUuid().toString())
                        .id(condition.getUuid().toString())
                        .name(condition.getName())
                        .build()
            )
            .toList();
    }

    private ConsentDocumentExport consentDocumentExport(ExportData data) {
        if (ParticipationTypes.CONSENT != data.experiment().getParticipationType()) {
            // experiment is not consent; exit
            return null;
        }

        if (data.experiment().getConsentDocument() == null) {
            // consent type chosen, but no consent document uploaded yet - exported without one
            return null;
        }

        return ConsentDocumentExport.builder()
            .experimentId(data.experiment().getUuid().toString())
            .html(data.experiment().getConsentDocument().getHtml())
            .id(data.experiment().getConsentDocument().getUuid().toString())
            .title(data.experiment().getConsentDocument().getTitle())
            .fileName(data.experiment().getConsentDocument().getFileName())
            .build();
    }

    private ExperimentExport experimentExport(ExportData data) {
        return ExperimentExport.builder()
            .description(data.experiment().getDescription())
            .distributionType(data.experiment().getDistributionType())
            .exposureType(data.experiment().getExposureType())
            .id(data.experiment().getUuid().toString())
            .participationType(data.experiment().getParticipationType())
            .showConsentToPending(data.experiment().isShowConsentToPending())
            .title(data.experiment().getTitle())
            .build();
    }

    private List<ExposureExport> exposureExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.experiment().getExposures()).stream()
            .map(
                exposure ->
                    ExposureExport.builder()
                        .experimentId(data.experiment().getUuid().toString())
                        .id(exposure.getUuid().toString())
                        .title(exposure.getTitle())
                        .build()
            )
            .toList();
    }

    private List<ExposureGroupConditionExport> exposureGroupConditionExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.exposureGroupConditions()).stream()
            .map(
                exposureGroupCondition ->
                    ExposureGroupConditionExport.builder()
                        .conditionId(exposureGroupCondition.getCondition().getUuid().toString())
                        .exposureId(exposureGroupCondition.getExposure().getUuid().toString())
                        .groupId(exposureGroupCondition.getGroup().getUuid().toString())
                        .id(exposureGroupCondition.getUuid().toString())
                        .build()
            )
            .toList();
    }

    private List<GroupExport> groupExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.groups()).stream()
            .map(
                group ->
                    GroupExport.builder()
                        .experimentId(group.getExperiment().getUuid().toString())
                        .id(group.getUuid().toString())
                        .name(group.getName())
                        .build()
            )
            .toList();
    }

    private List<IntegrationClientExport> integrationClientExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.integrations()).stream()
            .map(
                integration ->
                    IntegrationClientExport.builder()
                        .enabled(integration.getConfiguration().getClient().isEnabled())
                        .id(integration.getConfiguration().getClient().getUuid().toString())
                        .name(integration.getConfiguration().getClient().getName())
                        .previewToken(integration.getConfiguration().getClient().getPreviewToken())
                        .scoreVariable(integration.getConfiguration().getClient().getScoreVariable())
                        .tokenVariable(integration.getConfiguration().getClient().getTokenVariable())
                        .build()
            )
            .toList();
    }

    private List<IntegrationConfigurationExport> integrationConfigurationExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.integrations()).stream()
            .map(
                integration ->
                    IntegrationConfigurationExport.builder()
                        .clientId(integration.getConfiguration().getClient().getUuid().toString())
                        .id(integration.getConfiguration().getUuid().toString())
                        .integrationId(integration.getUuid().toString())
                        .launchUrl(integration.getConfiguration().getLaunchUrl())
                        .build()
            )
            .toList();
    }

    private List<IntegrationExport> integrationExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.integrations()).stream()
            .map(
                integration ->
                    IntegrationExport.builder()
                        .configurationId(integration.getConfiguration().getUuid().toString())
                        .id(integration.getUuid().toString())
                        .questionId(integration.getQuestion().getUuid().toString())
                        .build()
            )
            .toList();
    }

    private List<OutcomeExport> outcomeExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.outcomes()).stream()
            .map(
                outcome ->
                    OutcomeExport.builder()
                        .exposureId(outcome.getExposure().getUuid().toString())
                        .id(outcome.getUuid().toString())
                        .maxPoints(outcome.getMaxPoints())
                        .title(outcome.getTitle())
                        .build()
            )
            .toList();
    }

    private List<QuestionExport> questionExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.questions()).stream()
            .map(
                question -> {
                    boolean randomizeAnswers = false;

                    if (question.isMC()) {
                        randomizeAnswers = questionMcRepository.findByQuestionId(question.getQuestionId())
                            .map(qmc -> qmc.isRandomizeAnswers())
                            .orElse(false);
                    }

                    return QuestionExport.builder()
                        .assessmentId(question.getAssessment().getUuid().toString())
                        .html(question.getHtml())
                        .id(question.getUuid().toString())
                        .integrationId(question.getIntegration() != null ? question.getIntegration().getUuid().toString() : null)
                        .points(question.getPoints())
                        .questionOrder(question.getQuestionOrder())
                        .questionType(question.getQuestionType())
                        .randomizeAnswers(randomizeAnswers)
                        .regradeOption(question.getRegradeOption())
                        .build();
                }
            )
            .toList();
    }

    private List<TreatmentExport> treatmentExport(ExportData data) {
        return CollectionUtils.emptyIfNull(data.treatments()).stream()
            .map(
                treatment ->
                    TreatmentExport.builder()
                        // a treatment can exist without an assessment yet - the import side never
                        // reads this field back (it links an assessment to its treatment the other
                        // way, via AssessmentExport.treatmentId), so a null id here is harmless
                        .assessmentId(treatment.getAssessment() != null ? treatment.getAssessment().getUuid().toString() : null)
                        .assignmentId(treatment.getAssignment().getUuid().toString())
                        .conditionId(treatment.getCondition().getUuid().toString())
                        .id(treatment.getUuid().toString())
                        .build()
            )
            .toList();
    }

    private OriginExport originExport(ExportData data) {
        return OriginExport.builder()
            .institutionUrl(data.experiment().getPlatformDeployment().getBaseUrl())
            .courseTitle(data.experiment().getLtiContextEntity().getTitle())
            .build();
    }

    // the title becomes a directory and file name: keep letters, digits, underscores and hyphens
    // only, so it's one path segment whatever the LMS's own sanitize leaves (Canvas's leaves it as is)
    static String exportFileNameSegment(String title) {
        String segment = Objects.toString(title, "").replaceAll("[^\\p{L}\\p{N}_-]", "_");

        return StringUtils.isBlank(segment) ? "experiment" : segment;
    }

    private ExportDto createExportFile(Export export, Experiment experiment) throws ExperimentExportException {
        try {
            String experimentTitle = Strings.CS.replace(experiment.getTitle(), " ", "_");
            experimentTitle = exportFileNameSegment(lmsUtils.sanitize(experimentTitle));

            // the trailing UUID segment guarantees a unique filename/directory even when the
            // same experiment is exported more than once within the same minute (e.g. a
            // double-click, or a retry after a slow response) - createExperimentExportFile
            // below fails with FileExistsException if two exports ever land on the same path
            String exportFilename = String.format(
                Export.EXPORT_FILE_NAME,
                experimentTitle,
                String.format(
                    "%s-%s",
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm")),
                    UUID.randomUUID().toString().substring(0, 8)
                )
            );

            ExportDto transferExportDto = ExportDto.builder()
                .filename(String.format("%s.zip", exportFilename))
                .build();
            // deepcode ignore PT: exportFilename is one path segment (exportFileNameSegment), and createExperimentExportFile refuses any directory outside the export root
            fileStorageService.createExperimentExportFile(transferExportDto, export, exportFilename, experiment.getExperimentId());

            return transferExportDto;
        } catch (IOException e) {
            String error = String.format("Error occurred creating experiment ID: [%s] export", export.getExperiment().getId());
            log.error(error, e);
            throw new ExperimentExportException(error, e);
        }
    }

    private ExportData prepareData(Experiment experiment) {
        List<Treatment> treatments = treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(experiment.getExperimentId());
        List<Group> groups = groupRepository.findByExperiment_ExperimentId(experiment.getExperimentId());
        List<Question> questions = questionRepository.findByAssessment_Treatment_Condition_Experiment_ExperimentId(experiment.getExperimentId());
        List<AnswerMc> answersMc = answerMcRepository.findByQuestion_Assessment_Treatment_Condition_Experiment_ExperimentId(experiment.getExperimentId());
        List<ExposureGroupCondition> exposureGroupConditions = exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(experiment.getExperimentId());
        // a treatment can exist without an assessment yet (see AssessmentServiceImpl,
        // AssignmentTreatmentServiceImpl, ListDataUtils for the same null check) - skip those
        // rather than exporting a null assessment
        List<Assessment> assessments = treatments.stream()
            .map(Treatment::getAssessment)
            .filter(Objects::nonNull)
            .toList();
        List<Assignment> assignments = treatments.stream()
            .filter(distinctByKey(treatment -> treatment.getAssignment().getAssignmentId()))
            .map(Treatment::getAssignment)
            .toList();
        List<Integration> integrations = questions.stream()
            .filter(Question::isIntegration)
            .map(Question::getIntegration)
            .toList();
        List<Outcome> outcomes = outcomeRepository.findByExposure_Experiment_ExperimentId(experiment.getExperimentId()).stream()
            .filter(outcome -> BooleanUtils.isNotTrue(outcome.getExternal()))
            .toList();

        return new ExportData(
            experiment,
            answersMc,
            assessments,
            assignments,
            exposureGroupConditions,
            groups,
            integrations,
            outcomes,
            questions,
            treatments
        );
    }

    public static <T> Predicate<T> distinctByKey(Function<? super T,Object> keyExtractor) {
        Map<Object,Boolean> seen = new ConcurrentHashMap<>();

        return t -> seen.putIfAbsent(keyExtractor.apply(t), Boolean.TRUE) == null;
    }

}
