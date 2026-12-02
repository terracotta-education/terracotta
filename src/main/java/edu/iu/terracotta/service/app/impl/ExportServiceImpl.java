package edu.iu.terracotta.service.app.impl;

import com.opencsv.CSVWriter;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsSubmission;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiUserRepository;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.dao.entity.AnswerEssaySubmission;
import edu.iu.terracotta.dao.entity.AnswerMc;
import edu.iu.terracotta.dao.entity.AnswerMcSubmission;
import edu.iu.terracotta.dao.entity.AnswerMcSubmissionOption;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.ExposureGroupCondition;
import edu.iu.terracotta.dao.entity.Outcome;
import edu.iu.terracotta.dao.entity.OutcomeScore;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.entity.Question;
import edu.iu.terracotta.dao.entity.QuestionMc;
import edu.iu.terracotta.dao.entity.QuestionSubmission;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.entity.Treatment;
import edu.iu.terracotta.dao.entity.events.Event;
import edu.iu.terracotta.dao.entity.messaging.container.MessageContainer;
import edu.iu.terracotta.dao.entity.messaging.log.MessageLog;
import edu.iu.terracotta.dao.entity.messaging.message.Message;
import edu.iu.terracotta.dao.exceptions.ExperimentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.OutcomeNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ParticipantNotUpdatedException;
import edu.iu.terracotta.dao.model.enums.FeatureType;
import edu.iu.terracotta.dao.model.enums.ParticipationTypes;
import edu.iu.terracotta.dao.model.enums.export.EventPersonalIdentifiers;
import edu.iu.terracotta.dao.model.enums.export.ExperimentCsv;
import edu.iu.terracotta.dao.model.enums.export.ItemResponsesCsv;
import edu.iu.terracotta.dao.model.enums.export.ItemsCsv;
import edu.iu.terracotta.dao.model.enums.export.MessageConditions;
import edu.iu.terracotta.dao.model.enums.export.MessageContentCsv;
import edu.iu.terracotta.dao.model.enums.export.MessagesCsv;
import edu.iu.terracotta.dao.model.enums.export.OutcomesCsv;
import edu.iu.terracotta.dao.model.enums.export.ParticipantTreatmentCsv;
import edu.iu.terracotta.dao.model.enums.export.ParticipantsCsv;
import edu.iu.terracotta.dao.model.enums.export.ResponseOptionsCsv;
import edu.iu.terracotta.dao.model.enums.export.SubmissionsCsv;
import edu.iu.terracotta.dao.model.enums.export.TreatmentCsv;
import edu.iu.terracotta.dao.repository.AnswerEssaySubmissionRepository;
import edu.iu.terracotta.dao.repository.AnswerMcRepository;
import edu.iu.terracotta.dao.repository.AnswerMcSubmissionRepository;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.ConditionRepository;
import edu.iu.terracotta.dao.repository.EventRepository;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.OutcomeRepository;
import edu.iu.terracotta.dao.repository.OutcomeScoreRepository;
import edu.iu.terracotta.dao.repository.ParticipantRepository;
import edu.iu.terracotta.dao.repository.QuestionRepository;
import edu.iu.terracotta.dao.repository.QuestionSubmissionRepository;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.dao.repository.TreatmentRepository;
import edu.iu.terracotta.dao.repository.messaging.container.MessageContainerRepository;
import edu.iu.terracotta.dao.repository.messaging.log.MessageLogRepository;
import edu.iu.terracotta.service.app.AssignmentTreatmentService;
import edu.iu.terracotta.service.app.ExportService;
import edu.iu.terracotta.service.app.FeatureService;
import edu.iu.terracotta.service.app.OutcomeService;
import edu.iu.terracotta.service.app.ParticipantService;
import edu.iu.terracotta.service.app.SubmissionService;
import edu.iu.terracotta.service.app.messaging.MessageContentService;
import edu.iu.terracotta.service.aws.AwsService;
import edu.iu.terracotta.utils.RichTextUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings("PMD.GuardLogStatement")
public class ExportServiceImpl implements ExportService {

    private static final String DATE_FORMAT = "yyyy-MM-dd HH:mm:ss";
    private static final String NA = "N/A";

    private final AnswerEssaySubmissionRepository answerEssaySubmissionRepository;
    private final AnswerMcRepository answerMcRepository;
    private final AnswerMcSubmissionRepository answerMcSubmissionRepository;
    private final AssignmentRepository assignmentRepository;
    private final ConditionRepository conditionRepository;
    private final MessageContainerRepository containerRepository;
    private final EventRepository eventRepository;
    private final ExperimentRepository experimentRepository;
    private final ExposureGroupConditionRepository exposureGroupConditionRepository;
    private final LtiUserRepository ltiUserRepository;
    private final MessageLogRepository messageLogRepository;
    private final OutcomeRepository outcomeRepository;
    private final OutcomeScoreRepository outcomeScoreRepository;
    private final ParticipantRepository participantRepository;
    private final QuestionRepository questionRepository;
    private final QuestionSubmissionRepository questionSubmissionRepository;
    private final SubmissionRepository submissionRepository;
    private final TreatmentRepository treatmentRepository;
    private final AssignmentTreatmentService assignmentTreatmentService;
    private final AwsService awsService;
    private final Environment env;
    private final FeatureService featureService;
    private final MessageContentService messageContentService;
    private final OutcomeService outcomeService;
    private final ParticipantService participantService;
    private final SubmissionService submissionService;

    @Value("${app.export.batch.size:50}")
    private int exportBatchSize;

    @Value("${app.export.enable.events.output:true}")
    private boolean eventsOutputEnabled;

    @Value("${app.export.events.output.participant.threshold:400}")
    private int eventsOutputParticipantThreshold;

    @Value("${app.export.enable.readme:true}")
    private boolean exportReadmeEnabled;

    @Value("${experiment.data.export.local.path.root}")
    private String experimentDataExportLocalPathRoot;

    private DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern(DATE_FORMAT);

    /*
     * One export's data, kept per call and not in fields: this service is a shared singleton
     * and exports run concurrently, so fields would leak one export's data into another's
     */
    record ExportData(
        List<ExposureGroupCondition> exposureGroupConditions,
        List<Assignment> assignments,
        List<Treatment> treatments,
        List<Message> messages,
        List<MessageLog> messageLogs
    ) {}

    @Override
    public Map<String, String> getFiles(long experimentId, SecuredInfo securedInfo)
            throws ApiException, ParticipantNotUpdatedException, IOException, ExperimentNotMatchingException, OutcomeNotMatchingException, NumberFormatException, TerracottaConnectorException {
        /*
         * Prepare the datasets that will be utilized multiple times
         */
        ExportData exportData = prepareData(experimentId, securedInfo);

        /*
         * Mapping: filename => temporary_file_path (/tmp/data.csv)
         */
        Map<String, String> files = new HashMap<>();

        int page = 0;
        long participantCount = 0;
        long consentedParticipantsCount = 0;
        List<Participant> participants = participantRepository.findByExperiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize));

        while (CollectionUtils.isNotEmpty(participants)) {
            // remove test students
            participants = participants.stream()
                .filter(participant -> !participant.isTestStudent())
                .toList();
            participantCount += participants.size();

            consentedParticipantsCount += CollectionUtils.emptyIfNull(participants).stream()
                .filter(participant -> BooleanUtils.isTrue(participant.getConsent()))
                .count();

            // participant_treatment.csv
            handleParticipantTreatmentCsv(participants, exportData, files);

            // participants.csv
            handleParticpantsCsv(participants, files);

            page++;
            participants = participantRepository.findByExperiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize));
        }

        // treatment.csv
        handleTreatmentCsv(exportData, files);

        // experiment.csv
        handleExperimentCsv(experimentId, participantCount, consentedParticipantsCount, files);

        // outcomes.csv
        handleOutcomesCsv(experimentId, securedInfo, exportData, files);

        // submissions.csv
        handleSubmissionsCsv(experimentId, files);

        // items.csv
        handleItemsCsv(experimentId, files);

        // item_responses.csv
        handleItemResponsesCsv(experimentId, files);

        // response_options.csv
        handleResponseOptionsCsv(experimentId, files);

        // handle messages CSVs only if messaging feature is enabled
        if (featureService.isFeatureEnabled(FeatureType.MESSAGING, securedInfo.getPlatformDeploymentId())) {
            // messages.csv
            handleMessagesCsv(experimentId, securedInfo.getLmsCourseId(), exportData, files);

            // message_content.csv
            handleMessageContentCsv(experimentId, securedInfo.getLmsCourseId(), exportData, files);

            // message_conditions.csv
            handleMessageConditionsCsv(experimentId, securedInfo.getLmsCourseId(), exportData, files);
        }

        // events.json
        if (isEventExportAllowed(consentedParticipantsCount)) {
            getJsonFiles(experimentId, files);
        }

        // README
        getReadMeFile(files);

        return files;
    }

    private void handleExperimentCsv(long experimentId, long participantCount, long consentedParticipantsCount, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(ExperimentCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(ExperimentCsv.getHeaderRow());

            Experiment experiment = experimentRepository.findByExperimentId(experimentId);

            writer.writeNext(new String[] {
                experiment.getExperimentId().toString(),
                String.valueOf(experiment.getLtiContextEntity().getContextId()),
                StringUtils.isBlank(experiment.getTitle()) ? NA : experiment.getTitle(),
                StringUtils.isBlank(experiment.getDescription()) ? NA : experiment.getDescription(),
                experiment.getExposureType().toString(),
                experiment.getParticipationType().toString(),
                experiment.getDistributionType().toString(),
                LocalDateTime.now().withNano(0).format(dateTimeFormatter),
                String.valueOf(participantCount),
                String.valueOf(consentedParticipantsCount),
                String.valueOf(conditionRepository.countByExperiment_ExperimentId(experimentId)),
                experiment.getCreatedAt().toLocalDateTime().format(dateTimeFormatter),
                experiment.isStarted() ? experiment.getStarted().toLocalDateTime().format(dateTimeFormatter) : NA
            });
        }
    }

    private void handleOutcomesCsv(long experimentId, SecuredInfo securedInfo, ExportData exportData, Map<String, String> files)
            throws ApiException, IOException, ParticipantNotUpdatedException, ExperimentNotMatchingException, OutcomeNotMatchingException, NumberFormatException, TerracottaConnectorException {
        int outcomesPage = 0;
        List<Outcome> outcomes = outcomeRepository.findByExposure_Experiment_ExperimentId(experimentId, PageRequest.of(outcomesPage, exportBatchSize)).getContent();

        if (CollectionUtils.isNotEmpty(outcomes)) {
            participantService.refreshParticipantsIfStale(experimentId);
        }

        while (CollectionUtils.isNotEmpty(outcomes)) {
            // one LMS call for all external outcomes in this page instead of one call per outcome
            Map<String, List<LmsSubmission>> submissionsByLmsAssignmentId = outcomeService.fetchSubmissionsForOutcomes(outcomes, securedInfo);

            for (Outcome outcome : outcomes) {
                outcomeService.updateOutcomeGrades(outcome.getOutcomeId(), securedInfo, false, submissionsByLmsAssignmentId);
            }

            outcomesPage++;
            outcomes = outcomeRepository.findByExposure_Experiment_ExperimentId(experimentId, PageRequest.of(outcomesPage, exportBatchSize)).getContent();
        }

        Path path = createTempFile();
        files.put(OutcomesCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(OutcomesCsv.getHeaderRow());

            int page = 0;
            List<OutcomeScore> outcomeScores = outcomeScoreRepository.findByOutcome_Exposure_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();

            while (CollectionUtils.isNotEmpty(outcomeScores)) {
                outcomeScores.stream()
                    .filter(outcomeScore -> !outcomeScore.getParticipant().isTestStudent())
                    .filter(outcomeScore -> BooleanUtils.isTrue(outcomeScore.getParticipant().getConsent()))
                    .forEach(outcomeScore -> {
                        if (outcomeScore.getParticipant().getGroup() != null) {
                            // participant has been assigned to a group; get exposure group condition
                            Optional<ExposureGroupCondition> exposureGroupCondition = findExposureGroupConditionByGroupIdAndExposureId(
                                exportData,
                                outcomeScore.getParticipant().getGroup().getGroupId(),
                                outcomeScore.getOutcome().getExposure().getExposureId()
                            );

                            if (exposureGroupCondition.isPresent()) {
                                writer.writeNext(new String[] {
                                    outcomeScore.getOutcome().getOutcomeId().toString(),
                                    outcomeScore.getParticipant().getParticipantId().toString(),
                                    String.valueOf(outcomeScore.getOutcome().getExposure().getExposureId()),
                                    outcomeScore.getOutcome().getLmsType().toString(),
                                    StringUtils.isBlank(outcomeScore.getOutcome().getTitle()) ? NA : outcomeScore.getOutcome().getTitle(),
                                    outcomeScore.getOutcome().getMaxPoints() != null ? outcomeScore.getOutcome().getMaxPoints().toString() : NA,
                                    outcomeScore.getScoreNumeric() != null ? outcomeScore.getScoreNumeric().toString() : NA,
                                    exposureGroupCondition.get().getCondition().getName(),
                                    String.valueOf(exposureGroupCondition.get().getCondition().getConditionId())
                                });

                                return;
                            }
                        }

                        writer.writeNext(new String[] {
                            outcomeScore.getOutcome().getOutcomeId().toString(),
                            outcomeScore.getParticipant().getParticipantId().toString(),
                            String.valueOf(outcomeScore.getOutcome().getExposure().getExposureId()),
                            outcomeScore.getOutcome().getLmsType().toString(),
                            StringUtils.isBlank(outcomeScore.getOutcome().getTitle()) ? NA : outcomeScore.getOutcome().getTitle(),
                            outcomeScore.getOutcome().getMaxPoints() != null ? outcomeScore.getOutcome().getMaxPoints().toString() : NA,
                            outcomeScore.getScoreNumeric() != null ? outcomeScore.getScoreNumeric().toString() : NA,
                            StringUtils.EMPTY,
                            StringUtils.EMPTY
                        });
                    });

                page++;
                outcomeScores = outcomeScoreRepository.findByOutcome_Exposure_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            }
        }
    }

    private void handleParticipantTreatmentCsv(List<Participant> participants, ExportData exportData, Map<String, String> files) throws IOException {
        Path path;
        boolean writeHeader = false;

        if (files.get(ParticipantTreatmentCsv.FILENAME) != null) {
            path = Paths.get(files.get(ParticipantTreatmentCsv.FILENAME));
        } else {
            path = createTempFile();
            files.put(ParticipantTreatmentCsv.FILENAME, path.toString());
            writeHeader = true;
        }

        try (CSVWriter writer = createCsvFileWriter(path, true)) {
            if (writeHeader) {
                writer.writeNext(ParticipantTreatmentCsv.getHeaderRow());
            }

            List<Participant> consentedParticipants = CollectionUtils.emptyIfNull(participants).stream()
                .filter(participant -> BooleanUtils.isTrue(participant.getConsent()) && participant.getGroup() != null)
                .toList();

            // cache scores per assessment for this batch of participants instead of querying once per (participant, assessment) pair
            Map<Long, Map<Long, Float>> scoresByAssessmentIdThenParticipantId = new HashMap<>();

            consentedParticipants.forEach(participant ->
                CollectionUtils.emptyIfNull(findExposureGroupConditionByGroupId(exportData, participant.getGroup().getGroupId())).stream()
                    .forEach(egc ->
                        CollectionUtils.emptyIfNull(findAssignmentsByExposureIdAndActive(exportData, egc.getExposure().getExposureId())).stream()
                            .forEach(assignment ->
                                CollectionUtils.emptyIfNull(findTreatmentByConditionIdAndAssignmentId(exportData, egc.getCondition().getConditionId(), assignment.getAssignmentId())).stream()
                                    .forEach(treatment ->
                                        writer.writeNext(
                                            new String[] {
                                                participant.getParticipantId().toString(),
                                                egc.getExposure().getExposureId().toString(),
                                                egc.getCondition().getConditionId().toString(),
                                                StringUtils.isNotBlank(egc.getCondition().getName()) ? egc.getCondition().getName() : NA,
                                                assignment.getAssignmentId().toString(),
                                                assignment.getLmsAssignmentId().toString(),
                                                assignment.getTitle(),
                                                assignment.getDueDate() != null ? formatDate(assignment.getDueDate()) : NA,
                                                treatment.getTreatmentId().toString(),
                                                treatment.getAssessment().getMultipleSubmissionScoringScheme().toString(),
                                                calculateAttemptsAllowed(treatment.getAssessment().getNumOfSubmissions()),
                                                calculateTimeRequiredBetweenAttempts(treatment.getAssignment().getHoursBetweenSubmissions()),
                                                calculateFinalScore(participant, treatment.getAssessment(), consentedParticipants, scoresByAssessmentIdThenParticipantId)
                                            })
                                    )
                            )
                    )
            );
        }
    }

    // one row per treatment of each active assignment, so researchers can see what each condition was asked to do
    private void handleTreatmentCsv(ExportData exportData, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(TreatmentCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(TreatmentCsv.getHeaderRow());

            CollectionUtils.emptyIfNull(exportData.treatments()).stream()
                .filter(treatment -> BooleanUtils.isNotTrue(treatment.getAssignment().getSoftDeleted()))
                .sorted(
                    Comparator.comparing((Treatment treatment) -> treatment.getAssignment().getExposure().getExposureId())
                        .thenComparing(treatment -> treatment.getAssignment().getAssignmentId())
                        .thenComparing(treatment -> treatment.getCondition().getConditionId())
                )
                .forEach(treatment -> {
                    Assignment assignment = treatment.getAssignment();
                    Assessment assessment = treatment.getAssessment();

                    writer.writeNext(
                        new String[] {
                            assignment.getTitle(),
                            assignment.getDueDate() != null ? formatDate(assignment.getDueDate()) : NA,
                            assignment.getLmsAssignmentId() != null ? assignment.getLmsAssignmentId() : NA,
                            assignment.getAssignmentId().toString(),
                            treatment.getTreatmentId().toString(),
                            // plain text, like essay responses in item_responses.csv; instructions are always HTML
                            assessment != null && StringUtils.isNotBlank(assessment.getHtml()) ? RichTextUtils.htmlToPlainText(assessment.getHtml()) : NA,
                            assignment.getExposure().getExposureId().toString(),
                            treatment.getCondition().getConditionId().toString(),
                            StringUtils.isNotBlank(treatment.getCondition().getName()) ? treatment.getCondition().getName() : NA,
                            assessment != null ? assessment.getMultipleSubmissionScoringScheme().toString() : NA,
                            assessment != null ? calculateAttemptsAllowed(assessment.getNumOfSubmissions()) : NA,
                            calculateTimeRequiredBetweenAttempts(assignment.getHoursBetweenSubmissions())
                        });
                });
        }
    }

    private String calculateAttemptsAllowed(Integer numOfSubmissions) {
        if (numOfSubmissions == null || numOfSubmissions == 0) {
            return "unlimited";
        }

        return Integer.toString(numOfSubmissions);
    }

    private String calculateTimeRequiredBetweenAttempts(Float hoursBetweenSubmissions) {
        if (hoursBetweenSubmissions == null || hoursBetweenSubmissions == 0F) {
            return NA;
        }

        return String.format("%s hours", hoursBetweenSubmissions);
    }

    private String calculateFinalScore(Participant participant, Assessment assessment, List<Participant> consentedParticipants, Map<Long, Map<Long, Float>> scoresByAssessmentIdThenParticipantId) {
        Map<Long, Float> scoresByParticipantId = scoresByAssessmentIdThenParticipantId.computeIfAbsent(
            assessment.getAssessmentId(),
            assessmentId -> submissionService.getScoresFromMultipleSubmissions(consentedParticipants, assessment)
        );

        Float finalScore = scoresByParticipantId.get(participant.getParticipantId());

        if (finalScore == null) {
            return NA;
        }

        return Float.toString(finalScore);
    }

    private void handleParticpantsCsv(List<Participant> participants, Map<String, String> files) throws IOException {
        Path path;
        boolean writeHeader = false;

        if (files.get(ParticipantsCsv.FILENAME) != null) {
            path = Paths.get(files.get(ParticipantsCsv.FILENAME));
        } else {
            path = createTempFile();
            files.put(ParticipantsCsv.FILENAME, path.toString());
            writeHeader = true;
        }

        try (CSVWriter writer = createCsvFileWriter(path, true)) {
            if (writeHeader) {
                writer.writeNext(ParticipantsCsv.getHeaderRow());
            }

            CollectionUtils.emptyIfNull(participants).stream()
                .filter(participant -> BooleanUtils.isTrue(participant.getConsent()))
                .forEach(participant ->
                    writer.writeNext(new String[] {
                        participant.getParticipantId().toString(),
                        participant.getDateGiven().toString(),
                        BooleanUtils.isTrue(participant.getConsent()) && participant.getGroup() == null ?
                            ParticipationTypes.CONSENTED_BUT_NOT_ASSIGNED.toString() : participant.getExperiment().getParticipationType().toString()
                    })
                );
        }
    }

    private void handleSubmissionsCsv(long experimentId, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(SubmissionsCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(SubmissionsCsv.getHeaderRow());

            int page = 0;
            List<Submission> submissions = submissionRepository.findByParticipant_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();

            while (CollectionUtils.isNotEmpty(submissions)) {
                CollectionUtils.emptyIfNull(submissions).stream()
                    .filter(submission -> submission.getDateSubmitted() != null)
                    .filter(submission -> submission.getParticipant().getLtiUserEntity() != null && !submission.getParticipant().isTestStudent())
                    .filter(submission -> BooleanUtils.isTrue(submission.getParticipant().getConsent()))
                    .forEach(submission ->
                        writer.writeNext(new String[] {
                            submission.getSubmissionId().toString(),
                            submission.getParticipant().getParticipantId().toString(),
                            submission.getAssessment().getTreatment().getAssignment().getAssignmentId().toString(),
                            submission.getAssessment().getTreatment().getAssignment().getLmsAssignmentId().toString(),
                            submission.getAssessment().getTreatment().getTreatmentId().toString(),
                            submission.getDateSubmitted().toString(),
                            submission.getCalculatedGrade().toString(),
                            submission.getAlteredCalculatedGrade().toString(),
                            submission.getTotalAlteredGrade().toString()
                        })
                );

                page++;
                submissions = submissionRepository.findByParticipant_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            }
        }
    }

    private void handleItemsCsv(long experimentId, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(ItemsCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(ItemsCsv.getHeaderRow());

            int page = 0;
            List<Question> questions = questionRepository.findByAssessment_Treatment_Condition_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();

            while (CollectionUtils.isNotEmpty(questions)) {
                CollectionUtils.emptyIfNull(questions).stream()
                    .forEach(question ->
                        writer.writeNext(new String[] {
                            question.getQuestionId().toString(),
                            question.getAssessment().getTreatment().getAssignment().getAssignmentId().toString(),
                            question.getAssessment().getTreatment().getAssignment().getLmsAssignmentId().toString(),
                            question.getAssessment().getTreatment().getTreatmentId().toString(),
                            question.getAssessment().getTreatment().getCondition().getConditionId().toString(),
                            StringUtils.isNotBlank(question.getHtml()) ? question.getHtml() : NA,
                            question.getQuestionType().toString()
                        })
                    );

                page++;
                questions = questionRepository.findByAssessment_Treatment_Condition_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            }
        }
    }

    private void handleItemResponsesCsv(long experimentId, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(ItemResponsesCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(ItemResponsesCsv.getHeaderRow());

            int page = 0;
            List<QuestionSubmission> questionSubmissions = questionSubmissionRepository.findBySubmission_Participant_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();

            while (CollectionUtils.isNotEmpty(questionSubmissions)) {
                CollectionUtils.emptyIfNull(questionSubmissions).stream()
                    .filter(questionSubmission -> !questionSubmission.getSubmission().getParticipant().isTestStudent())
                    .filter(questionSubmission -> BooleanUtils.isTrue(questionSubmission.getSubmission().getParticipant().getConsent()))
                    .forEach(questionSubmission -> {
                        String response = NA;
                        String responseId = NA;
                        String responsePosition = NA;
                        String correctness = NA;
                        String calculatedScore = NA;
                        String overrideScore = NA;

                        switch (questionSubmission.getQuestion().getQuestionType()) {
                            case MC:
                                List<AnswerMcSubmission> answerMcSubmissions = answerMcSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmission.getQuestionSubmissionId());
                                if (CollectionUtils.isEmpty(answerMcSubmissions)) {
                                    break;
                                }

                                AnswerMcSubmission answerMcSubmission = answerMcSubmissions.get(0);

                                if (StringUtils.isNotBlank(answerMcSubmission.getAnswerMc().getHtml())) {
                                    response = answerMcSubmission.getAnswerMc().getHtml();
                                }

                                responseId = answerMcSubmission.getAnswerMc().getAnswerMcId().toString();
                                responsePosition = Character.toString(mapResponsePosition(questionSubmission.getQuestion().getQuestionId(),
                                        answerMcSubmission.getAnswerMc().getAnswerMcId(),
                                        questionSubmission.getAnswerMcSubmissionOptions()));
                                correctness = answerMcSubmission.getAnswerMc().getCorrect().toString().toUpperCase(Locale.US);

                                if (questionSubmission.getCalculatedPoints() != null) {
                                    calculatedScore = questionSubmission.getCalculatedPoints().toString();
                                }

                                if (questionSubmission.getAlteredGrade() != null) {
                                    overrideScore = questionSubmission.getAlteredGrade().toString();
                                }

                                break;

                            case ESSAY:
                                List<AnswerEssaySubmission> answerEssaySubmissions = answerEssaySubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmission.getQuestionSubmissionId());

                                if (CollectionUtils.isEmpty(answerEssaySubmissions)) {
                                    break;
                                }

                                AnswerEssaySubmission answerEssaySubmission = answerEssaySubmissions.get(0);

                                if (StringUtils.isNotBlank(answerEssaySubmission.getResponse())) {
                                    // the export stays plain text: essays are written in the rich text editor now
                                    response = RichTextUtils.toPlainText(answerEssaySubmission.getResponse());
                                }

                                if (questionSubmission.getCalculatedPoints() != null) {
                                    calculatedScore = answerEssaySubmission.getQuestionSubmission().getCalculatedPoints().toString();
                                }

                                if (questionSubmission.getAlteredGrade() != null) {
                                    overrideScore = answerEssaySubmission.getQuestionSubmission().getAlteredGrade().toString();
                                }

                                break;

                            default:
                                break;
                        }

                        writer.writeNext(new String[] {
                            questionSubmission.getQuestionSubmissionId().toString(),
                            questionSubmission.getSubmission().getSubmissionId().toString(),
                            questionSubmission.getQuestion().getAssessment().getTreatment().getAssignment().getAssignmentId().toString(),
                            questionSubmission.getQuestion().getAssessment().getTreatment().getAssignment().getLmsAssignmentId().toString(),
                            questionSubmission.getQuestion().getAssessment().getTreatment().getCondition().getConditionId().toString(),
                            questionSubmission.getQuestion().getAssessment().getTreatment().getTreatmentId().toString(),
                            questionSubmission.getSubmission().getParticipant().getParticipantId().toString(),
                            questionSubmission.getQuestion().getQuestionId().toString(),
                            questionSubmission.getQuestion().getQuestionType().toString(),
                            response,
                            responseId,
                            responsePosition,
                            correctness,
                            questionSubmission.getSubmission().getDateSubmitted() != null ?  questionSubmission.getSubmission().getDateSubmitted().toString() : NA,
                            questionSubmission.getQuestion().getPoints().toString(),
                            calculatedScore,
                            overrideScore
                        });
                    });

                page++;
                questionSubmissions = questionSubmissionRepository.findBySubmission_Participant_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            }
        }
    }

    private void handleResponseOptionsCsv(long experimentId, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(ResponseOptionsCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(ResponseOptionsCsv.getHeaderRow());

            int page = 0;
            List<AnswerMc> answerMcs = answerMcRepository.findByQuestion_Assessment_Treatment_Condition_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();

            while (CollectionUtils.isNotEmpty(answerMcs)) {
                CollectionUtils.emptyIfNull(answerMcs).stream()
                    .forEach(answerMc ->
                        writer.writeNext(new String[] {
                            answerMc.getAnswerMcId().toString(),
                            answerMc.getQuestion().getQuestionId().toString(),
                            StringUtils.isNotBlank(answerMc.getHtml()) ? answerMc.getHtml() : NA,
                            Character.toString(mapResponsePosition(answerMc.getQuestion().getQuestionId(), answerMc.getAnswerMcId())),
                            answerMc.getCorrect().toString().toUpperCase(Locale.US),
                            Boolean.toString(((QuestionMc) answerMc.getQuestion()).isRandomizeAnswers()).toUpperCase(Locale.US)
                        })
                    );

                page++;
                answerMcs = answerMcRepository.findByQuestion_Assessment_Treatment_Condition_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            }
        }
    }

    private void handleMessagesCsv(long experimentId, String courseId, ExportData exportData, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(MessagesCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(MessagesCsv.getHeaderRow());

            if (CollectionUtils.isEmpty(exportData.messageLogs())) {
                return;
            }

            // paginate participants and index by user ID instead of loading them all and linear-scanning per message log
            Map<Long, Participant> participantsByUserId = new HashMap<>();
            int page = 0;
            List<Participant> participants = participantRepository.findByExperiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize));

            while (CollectionUtils.isNotEmpty(participants)) {
                participants.forEach(participant -> participantsByUserId.put(participant.getLtiUserEntity().getUserId(), participant));
                page++;
                participants = participantRepository.findByExperiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize));
            }

            exportData.messageLogs().stream()
                .forEach(
                    messageLog -> {
                        Participant participant = participantsByUserId.get(messageLog.getRecipient().getUserId());

                        if (participant == null) {
                            log.warn("No participant found for message log ID: [{}]", messageLog.getId());
                            return;
                        }

                        writer.writeNext(new String[] {
                            messageLog.getMessage().getId().toString(),
                            messageLog.getMessage().getConfiguration().getType().toString(),
                            courseId,
                            Long.toString(experimentId),
                            Long.toString(messageLog.getConditionId()),
                            messageLog.getConditionName(),
                            messageLog.getMessageSubject(),
                            participant.getParticipantId().toString(),
                            BooleanUtils.isTrue(participant.getConsent()) ? "INCLUDED" : "EXCLUDED",
                            messageLog.getCreatedAt().toLocalDateTime().format(dateTimeFormatter)
                        });
                    }
                );
        }
    }

    private void handleMessageContentCsv(long experimentId, String courseId, ExportData exportData, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(MessageContentCsv.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(MessageContentCsv.getHeaderRow());

            if (CollectionUtils.isEmpty(exportData.messages())) {
                return;
            }


            exportData.messages().stream()
                .forEach(
                    message -> {
                        writer.writeNext(new String[] {
                            message.getId().toString(),
                            courseId,
                            Long.toString(experimentId),
                            messageContentService.prepareBodyHtmlForExport(message.getContent().getHtml())
                        });
                    }
                );
        }
    }

    private void handleMessageConditionsCsv(long experimentId, String courseId, ExportData exportData, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(MessageConditions.FILENAME, path.toString());

        try (CSVWriter writer = createCsvFileWriter(path)) {
            writer.writeNext(MessageConditions.getHeaderRow());

            if (CollectionUtils.isEmpty(exportData.messages())) {
                return;
            }

            exportData.messages().stream()
                .forEach(
                    message -> {
                        message.getRuleSets().stream()
                            .forEach(ruleSet -> {
                                ruleSet.getRules().stream()
                                    .forEach(rule -> {
                                        writer.writeNext(new String[] {
                                            message.getId().toString(),
                                            courseId,
                                            Long.toString(experimentId),
                                            ruleSet.getId().toString(),
                                            ruleSet.getOperator().toString(),
                                            rule.getId().toString(),
                                            rule.getOperator().toString(),
                                            rule.getLmsAssignmentId().toString(),
                                            rule.getComparison().getLabel(),
                                            rule.getValue() != null ? rule.getValue().toString() : "",
                                            message.getConfiguration().getRecipientMatchType().toString()
                                        });
                                    });
                            });
                    }
                );
        }
    }

    public void getJsonFiles(Long experimentId, Map<String, String> files) throws IOException {
        Path path = createTempFile();
        files.put(EventPersonalIdentifiers.FILENAME, path.toString());

        try (PrintStream printStream = new PrintStream(path.toString())) {
            printStream.println("[");

            int page = 0;
            List<Event> events = eventRepository.findByParticipant_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            AtomicBoolean isFirstElement = new AtomicBoolean(true);

            while (CollectionUtils.isNotEmpty(events)) {
                CollectionUtils.emptyIfNull(events).stream()
                    .filter(event -> !event.getParticipant().isTestStudent())
                    .filter(event -> BooleanUtils.isTrue(event.getParticipant().getConsent()) && event.getJson() != null)
                    .forEach(event -> {
                        if (!isFirstElement.getAndSet(false)) {
                            printStream.println(",");
                        }
                        // Filter out personally identifying fields
                        printStream.print(removePersonalIdentifiersFromEvent(event.getJson()));
                    });

                page++;
                events = eventRepository.findByParticipant_Experiment_ExperimentId(experimentId, PageRequest.of(page, exportBatchSize)).getContent();
            }

            printStream.println();
            printStream.println("]");
        }
    }

    /**
     * Return the original order of the answer in the list of options.
     *
     * @param questionId
     * @param answerId
     * @return
     */
    public char mapResponsePosition(Long questionId, Long answerId) {
        return mapResponsePosition(questionId, answerId, Collections.emptyList());
    }

    /**
     * Consider possible random ordering of options in figuring out position.
     *
     * @param questionId
     * @param answerId
     * @param answerMcSubmissionOptions
     * @return
     */
    public char mapResponsePosition(Long questionId, Long answerId, List<AnswerMcSubmissionOption> answerMcSubmissionOptions) {
        List<AnswerMc> answerList = null;
        // Randomized option order is stored in AnswerMcSubmissionOptions, sort AnswerMcs by its order
        if (answerMcSubmissionOptions.stream().anyMatch(o -> o.getAnswerMc().getAnswerMcId().equals(answerId))) {
            answerMcSubmissionOptions.sort(Comparator.comparingInt(AnswerMcSubmissionOption::getAnswerOrder));
            answerList = answerMcSubmissionOptions.stream()
                .map(AnswerMcSubmissionOption::getAnswerMc)
                .toList();
        } else {
            answerList = answerMcRepository.findByQuestion_QuestionId(questionId);
            answerList.sort(Comparator.comparingLong(AnswerMc::getAnswerOrder));
        }

        char position;

        for (AnswerMc answerMc : answerList) {
            if (answerMc.getAnswerMcId().equals(answerId)) {
                position = (char) ('A' + answerList.indexOf(answerMc));

                return position;
            }
        }

        return 'X';
    }

    private String removePersonalIdentifiersFromEvent(String eventJson) {
        try {
            JsonMapper jsonMapper = JsonMapper.builder().build();
            JsonNode root = jsonMapper.readTree(eventJson);

            for (String fieldName : EventPersonalIdentifiers.getFields()) {
                List<JsonNode> nodes = root.findParents(fieldName);

                if (nodes == null) {
                    log.debug("No nodes where found for field name {}", fieldName);
                    continue;
                }

                for (JsonNode jsonNode : nodes) {
                    ((ObjectNode) jsonNode).remove(fieldName);
                }
            }

            return jsonMapper.writeValueAsString(root);
        } catch (JacksonException e) {
            log.error("Failure while trying to remove personally identifying information from event JSON", e);
            // return an empty object
            return "{}";
        }
    }

    public void getReadMeFile(Map<String, String> files) throws IOException {
        if (!exportReadmeEnabled) {
            return;
        }

        String readmeBucketName = env.getProperty("aws.bucket-name");
        String readmeObjectKey = env.getProperty("aws.object-key");
        Path path = createTempFile();
        files.put(readmeObjectKey, path.toString());

        try (InputStream inputStream = awsService.readFileFromS3Bucket(readmeBucketName, readmeObjectKey)) {
            FileUtils.copyInputStreamToFile(inputStream, new File(path.toString()));
        }
    }

    private Path createTempFile() throws IOException {
        // not the no-arg overload - that resolves to the shared, world-writable OS temp
        // directory (java.io.tmpdir); use this app's own dedicated export directory instead,
        // matching FileStorageServiceImpl's identical convention for the same purpose
        return Files.createTempFile(Paths.get(experimentDataExportLocalPathRoot), "export." + UUID.randomUUID().toString(), null);
    }

    private CSVWriter createCsvFileWriter(Path path) throws IOException {
        return createCsvFileWriter(path, false);
    }

    private CSVWriter createCsvFileWriter(Path path, boolean append) throws IOException {
        return new CSVWriter(new FileWriter(new File(path.toString()), append));
    }

    private ExportData prepareData(long experimentId, SecuredInfo securedInfo) {
        List<ExposureGroupCondition> exposureGroupConditions = exposureGroupConditionRepository.findByCondition_Experiment_ExperimentId(experimentId);
        List<Assignment> assignments = assignmentRepository.findByExposure_Experiment_ExperimentId(experimentId);
        List<Treatment> treatments = treatmentRepository.findByCondition_Experiment_ExperimentIdOrderByCondition_ConditionIdAsc(experimentId);
        List<MessageContainer> messageContainers = containerRepository.findAllByExposure_Experiment_ExperimentIdAndOwner_LmsUserId(experimentId, securedInfo.getLmsUserId());

        List<Message> messages = CollectionUtils.emptyIfNull(messageContainers).stream()
            .flatMap(mc -> mc.getMessages().stream())
            .toList();
        List<MessageLog> messageLogs = messageLogRepository.findAllByMessage_IdIn(
            messages.stream().map(Message::getId).toList()
        );
        ExportData exportData = new ExportData(exposureGroupConditions, assignments, treatments, messages, messageLogs);

        if (CollectionUtils.isEmpty(assignments)) {
            return exportData;
        }

        LtiUserEntity ltiUserEntity = ltiUserRepository.findFirstByUserKeyAndPlatformDeployment_KeyId(securedInfo.getUserId(), securedInfo.getPlatformDeploymentId());

        assignments.stream()
            .forEach(
                assignment -> {
                    try {
                        assignmentTreatmentService.setAssignmentDtoAttrs(assignment, securedInfo.getLmsCourseId(), ltiUserEntity);
                    } catch (NumberFormatException | ApiException | TerracottaConnectorException e) {
                        log.warn("Exception finding assignment ID: '{}' for course ID: '{}' in the LMS.", assignment.getLmsAssignmentId(), securedInfo.getLmsCourseId(), e);
                    }
                }
            );

        return exportData;
    }

    private List<ExposureGroupCondition> findExposureGroupConditionByGroupId(ExportData exportData, long groupId) {
        return CollectionUtils.emptyIfNull(exportData.exposureGroupConditions()).stream()
            .filter(exposureGroupCondition -> exposureGroupCondition.getGroup().getGroupId().equals(groupId))
            .toList();
    }

    private Optional<ExposureGroupCondition> findExposureGroupConditionByGroupIdAndExposureId(ExportData exportData, long groupId, long exposureId) {
        return CollectionUtils.emptyIfNull(exportData.exposureGroupConditions()).stream()
            .filter(exposureGroupCondition -> exposureGroupCondition.getGroup().getGroupId().equals(groupId))
            .filter(exposureGroupCondition -> exposureGroupCondition.getExposure().getExposureId().equals(exposureId))
            .findFirst();
    }

    private List<Assignment> findAssignmentsByExposureIdAndActive(ExportData exportData, long exposureId) {
        return CollectionUtils.emptyIfNull(exportData.assignments()).stream()
            .filter(assignment -> BooleanUtils.isNotTrue(assignment.getSoftDeleted()))
            .filter(assignment -> assignment.getExposure().getExposureId().equals(exposureId))
            .toList();
    }

    private List<Treatment> findTreatmentByConditionIdAndAssignmentId(ExportData exportData, long conditionId, long assignmentId) {
        return CollectionUtils.emptyIfNull(exportData.treatments()).stream()
            .filter(treatment -> treatment.getCondition().getConditionId().equals(conditionId))
            .filter(treatment -> treatment.getAssignment().getAssignmentId().equals(assignmentId))
            .toList();
    }

    // SimpleDateFormat isn't thread-safe, so each use gets its own
    private String formatDate(Date date) {
        return new SimpleDateFormat(DATE_FORMAT).format(date);
    }

    private boolean isEventExportAllowed(long consentedParticipantsCount) {
        return eventsOutputEnabled && consentedParticipantsCount <= eventsOutputParticipantThreshold;
    }

}
