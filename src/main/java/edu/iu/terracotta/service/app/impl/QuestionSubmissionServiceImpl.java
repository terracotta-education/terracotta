package edu.iu.terracotta.service.app.impl;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsAssignment;
import edu.iu.terracotta.connectors.generic.dao.model.lms.LmsSubmission;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiClient;
import edu.iu.terracotta.dao.entity.AnswerEssaySubmission;
import edu.iu.terracotta.dao.entity.AnswerFileSubmission;
import edu.iu.terracotta.dao.entity.AnswerMc;
import edu.iu.terracotta.dao.entity.AnswerMcSubmission;
import edu.iu.terracotta.dao.entity.Assessment;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.entity.FileSubmissionLocal;
import edu.iu.terracotta.dao.entity.Question;
import edu.iu.terracotta.dao.entity.QuestionSubmission;
import edu.iu.terracotta.dao.entity.QuestionSubmissionComment;
import edu.iu.terracotta.dao.entity.Submission;
import edu.iu.terracotta.dao.exceptions.AnswerNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AnswerSubmissionNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AssessmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.QuestionSubmissionNotMatchingException;
import edu.iu.terracotta.dao.model.dto.AnswerSubmissionDto;
import edu.iu.terracotta.dao.model.dto.QuestionSubmissionCommentDto;
import edu.iu.terracotta.dao.model.dto.QuestionSubmissionDto;
import edu.iu.terracotta.dao.model.enums.QuestionTypes;
import edu.iu.terracotta.dao.repository.AnswerEssaySubmissionRepository;
import edu.iu.terracotta.dao.repository.AnswerFileSubmissionRepository;
import edu.iu.terracotta.dao.repository.AnswerMcRepository;
import edu.iu.terracotta.dao.repository.AnswerMcSubmissionRepository;
import edu.iu.terracotta.dao.repository.AssessmentRepository;
import edu.iu.terracotta.dao.repository.AssignmentRepository;
import edu.iu.terracotta.dao.repository.QuestionRepository;
import edu.iu.terracotta.dao.repository.QuestionSubmissionCommentRepository;
import edu.iu.terracotta.dao.repository.QuestionSubmissionRepository;
import edu.iu.terracotta.dao.repository.SubmissionRepository;
import edu.iu.terracotta.exceptions.AssignmentAttemptException;
import edu.iu.terracotta.exceptions.AssignmentLockedException;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.exceptions.DuplicateQuestionException;
import edu.iu.terracotta.exceptions.ExceedingLimitException;
import edu.iu.terracotta.exceptions.IdInPostException;
import edu.iu.terracotta.exceptions.IdMissingException;
import edu.iu.terracotta.exceptions.InvalidUserException;
import edu.iu.terracotta.exceptions.TypeNotSupportedException;
import edu.iu.terracotta.service.app.AnswerService;
import edu.iu.terracotta.service.app.AnswerSubmissionService;
import edu.iu.terracotta.service.app.FileStorageService;
import edu.iu.terracotta.service.app.QuestionSubmissionCommentService;
import edu.iu.terracotta.service.app.QuestionSubmissionService;
import edu.iu.terracotta.service.app.notification.LmsReauthorizationNotificationService;
import edu.iu.terracotta.utils.LmsAuthorizationUtils;
import edu.iu.terracotta.utils.TextConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"squid:S2229", "PMD.GuardLogStatement"})
public class QuestionSubmissionServiceImpl implements QuestionSubmissionService {

    private final AnswerEssaySubmissionRepository answerEssaySubmissionRepository;
    private final AnswerFileSubmissionRepository answerFileSubmissionRepository;
    private final AnswerMcRepository answerMcRepository;
    private final AnswerMcSubmissionRepository answerMcSubmissionRepository;
    private final AssessmentRepository assessmentRepository;
    private final AssignmentRepository assignmentRepository;
    private final QuestionRepository questionRepository;
    private final QuestionSubmissionCommentRepository questionSubmissionCommentRepository;
    private final QuestionSubmissionRepository questionSubmissionRepository;
    private final SubmissionRepository submissionRepository;
    private final AnswerService answerService;
    private final AnswerSubmissionService answerSubmissionService;
    private final FileStorageService fileStorageService;
    private final QuestionSubmissionCommentService questionSubmissionCommentService;
    private final ApiClient apiClient;
    private final LmsReauthorizationNotificationService lmsReauthorizationNotificationService;

    private JsonMapper jsonMapper = JsonMapper.builder().build();

    @Override
    public List<QuestionSubmissionDto> getQuestionSubmissions(long submissionId, boolean answerSubmissions, boolean questionSubmissionComments, long assessmentId, boolean isStudent) throws AssessmentNotMatchingException, IOException {
        boolean showCorrectAnswers = true;

        if (isStudent) {
            Optional<Assessment> assessment = assessmentRepository.findById(assessmentId);

            if (assessment.isEmpty()) {
                throw new AssessmentNotMatchingException(TextConstants.ASSESSMENT_NOT_MATCHING);
            }

            Submission submission = submissionRepository.findBySubmissionId(submissionId);
            boolean hasSubmitted = submission.getDateSubmitted() != null;
            // allow answerSubmissions if submission is unsubmitted (student users are
            // allowed to retrieve their previously saved answers in order, in the future,
            // to update and save responses)
            answerSubmissions = assessment.get().canViewResponses() || !hasSubmitted;
            questionSubmissionComments = answerSubmissions;
            // only allow returning correct answers for a submission that has been submitted
            showCorrectAnswers = assessment.get().canViewCorrectAnswers() && hasSubmitted;
        }

        List<QuestionSubmission> questionSubmissions = questionSubmissionRepository.findBySubmission_SubmissionId(submissionId);
        List<Long> questionSubmissionIds = questionSubmissions.stream()
            .map(QuestionSubmission::getQuestionSubmissionId)
            .toList();

        // one query per collection for all question submissions instead of one query per collection per question submission
        Map<Long, List<QuestionSubmissionComment>> commentsCache = questionSubmissionComments
            ? questionSubmissionCommentRepository.findByQuestionSubmission_QuestionSubmissionIdIn(questionSubmissionIds).stream()
                .collect(Collectors.groupingBy(comment -> comment.getQuestionSubmission().getQuestionSubmissionId()))
            : Collections.emptyMap();
        Map<Long, List<AnswerMcSubmission>> mcAnswersCache = answerSubmissions
            ? answerMcSubmissionRepository.findByQuestionSubmission_QuestionSubmissionIdIn(questionSubmissionIds).stream()
                .collect(Collectors.groupingBy(answer -> answer.getQuestionSubmission().getQuestionSubmissionId()))
            : Collections.emptyMap();
        Map<Long, List<AnswerEssaySubmission>> essayAnswersCache = answerSubmissions
            ? answerEssaySubmissionRepository.findByQuestionSubmission_QuestionSubmissionIdIn(questionSubmissionIds).stream()
                .collect(Collectors.groupingBy(answer -> answer.getQuestionSubmission().getQuestionSubmissionId()))
            : Collections.emptyMap();
        Map<Long, List<AnswerFileSubmission>> fileAnswersCache = answerSubmissions
            ? answerFileSubmissionRepository.findByQuestionSubmission_QuestionSubmissionIdIn(questionSubmissionIds).stream()
                .collect(Collectors.groupingBy(answer -> answer.getQuestionSubmission().getQuestionSubmissionId()))
            : Collections.emptyMap();

        List<QuestionSubmissionDto> questionSubmissionDtoList = new ArrayList<>();

        for (QuestionSubmission questionSubmission : questionSubmissions) {
            questionSubmissionDtoList.add(
                toDto(questionSubmission, answerSubmissions, questionSubmissionComments, showCorrectAnswers, commentsCache, mcAnswersCache, essayAnswersCache, fileAnswersCache)
            );
        }

        return questionSubmissionDtoList;
    }

    @Override
    public QuestionSubmission getQuestionSubmission(Long id) {
        return questionSubmissionRepository.findByQuestionSubmissionId(id);
    }

    @Override
    public QuestionSubmission getQuestionSubmissionByUuid(UUID uuid) throws QuestionSubmissionNotMatchingException {
        return Optional.ofNullable(questionSubmissionRepository.findByUuid(uuid))
            .orElseThrow(() -> new QuestionSubmissionNotMatchingException(TextConstants.QUESTION_SUBMISSION_NOT_MATCHING));
    }

    @Override
    public long getQuestionSubmissionIdByUuid(UUID uuid) throws QuestionSubmissionNotMatchingException {
        return questionSubmissionRepository.findIdByUuid(uuid)
            .orElseThrow(() -> new QuestionSubmissionNotMatchingException(TextConstants.QUESTION_SUBMISSION_NOT_MATCHING));
    }

    @Override
    @Transactional
    // this method isn't technically fully transactional. The dto is validated beforehand.
    public void updateQuestionSubmissions(Map<QuestionSubmission, QuestionSubmissionDto> map, boolean student) throws InvalidUserException, DataServiceException, IdMissingException, QuestionSubmissionNotMatchingException, AnswerSubmissionNotMatchingException, AnswerNotMatchingException {
        for (Map.Entry<QuestionSubmission, QuestionSubmissionDto> entry : map.entrySet()) {
            QuestionSubmission questionSubmission = entry.getKey();
            QuestionSubmissionDto questionSubmissionDto = entry.getValue();

            if (questionSubmissionDto.getAlteredGrade() != null && student) {
                throw new InvalidUserException(TextConstants.NOT_ENOUGH_PERMISSIONS + " Students cannot alter the grades.");
            }

            questionSubmission.setAlteredGrade(questionSubmissionDto.getAlteredGrade());
            save(questionSubmission);

            for (AnswerSubmissionDto answerSubmissionDto : questionSubmissionDto.getAnswerSubmissionDtoList()) {
                if (QuestionTypes.MC.equals(questionSubmission.getQuestion().getQuestionType())) {
                    long answerSubmissionId = answerSubmissionService.resolveAnswerSubmissionId(answerSubmissionDto.getAnswerSubmissionId(), QuestionTypes.MC.toString());
                    answerSubmissionService.updateAnswerMcSubmission(answerSubmissionId, answerSubmissionDto);
                } else if (QuestionTypes.ESSAY.equals(questionSubmission.getQuestion().getQuestionType())) {
                    long answerSubmissionId = answerSubmissionService.resolveAnswerSubmissionId(answerSubmissionDto.getAnswerSubmissionId(), QuestionTypes.ESSAY.toString());
                    answerSubmissionService.updateAnswerEssaySubmission(answerSubmissionId, answerSubmissionDto);
                }
            }
        }
    }

    @Override
    // READ_COMMITTED: after waiting on the submission lock below, the second of two overlapping requests
    // must see what the first committed. Under REPEATABLE READ its reads would still come from the
    // snapshot taken at its first read, before the wait
    @Transactional(isolation = Isolation.READ_COMMITTED)
    // this method isn't technically fully transactional. The dto is validated beforehand.
    public List<QuestionSubmissionDto> postQuestionSubmissions(List<QuestionSubmissionDto> questionSubmissionDtoList, long assessmentId, long submissionId, boolean student) throws DataServiceException, DuplicateQuestionException {
        List<QuestionSubmissionDto> returnedDtoList = new ArrayList<>();
        log.debug("Creating {} question submissions for submission ID: [{}]", questionSubmissionDtoList.size(), submissionId);

        // a student saving the same attempt from two tabs at once: both passed the duplicate check in
        // validateDtoPost before either saved. The second now waits here for the first to commit, and
        // the check runs again
        submissionRepository.lockBySubmissionId(submissionId);

        for (QuestionSubmissionDto questionSubmissionDto : questionSubmissionDtoList) {
            Question question = questionRepository.findByUuid(questionSubmissionDto.getQuestionId());

            if (question != null && questionSubmissionRepository.existsBySubmission_Assessment_AssessmentIdAndSubmission_SubmissionIdAndQuestion_QuestionId(assessmentId, submissionId, question.getQuestionId())) {
                throw new DuplicateQuestionException("Error 123: A question submission with question id " + questionSubmissionDto.getQuestionId() + " already exists in assessment with id " + assessmentId);
            }
        }

        try {
            UUID submissionUuid = submissionRepository.findUuidBySubmissionId(submissionId).orElse(null);

            for (QuestionSubmissionDto questionSubmissionDto : questionSubmissionDtoList) {
                questionSubmissionDto.setSubmissionId(submissionUuid);
                QuestionSubmission questionSubmission;
                questionSubmission = fromDto(questionSubmissionDto);
                returnedDtoList.add(toDto(save(questionSubmission), false, false));

                for (AnswerSubmissionDto answerSubmissionDto : questionSubmissionDto.getAnswerSubmissionDtoList()) {
                    answerSubmissionDto.setQuestionSubmissionId(questionSubmission.getUuid());
                    answerSubmissionService.postAnswerSubmission(answerSubmissionDto, questionSubmission.getQuestionSubmissionId());
                }
            }

        } catch (Exception ex) {
            throw new DataServiceException("Error 105: There was an error while creating the question submissions. No question submissions or answer submissions were created: " + ex.getMessage(), ex);
        }

        return returnedDtoList;
    }

    private QuestionSubmissionDto toDto(QuestionSubmission questionSubmission, boolean answerSubmissions, boolean questionSubmissionComments, boolean showCorrectAnswers,
            Map<Long, List<QuestionSubmissionComment>> commentsCache,
            Map<Long, List<AnswerMcSubmission>> mcAnswersCache,
            Map<Long, List<AnswerEssaySubmission>> essayAnswersCache,
            Map<Long, List<AnswerFileSubmission>> fileAnswersCache) throws IOException {
        QuestionSubmissionDto questionSubmissionDto = toDto(questionSubmission, answerSubmissions, questionSubmissionComments, commentsCache, mcAnswersCache, essayAnswersCache, fileAnswersCache);
        questionSubmissionDto.setAnswerDtoList(answerService.findAllByQuestionIdMC(questionSubmission.getQuestion().getQuestionId(), showCorrectAnswers));

        return questionSubmissionDto;
    }

    @Override
    public QuestionSubmissionDto toDto(QuestionSubmission questionSubmission, boolean answerSubmissions, boolean questionSubmissionComments) throws IOException {
        return toDto(questionSubmission, answerSubmissions, questionSubmissionComments, null, null, null, null);
    }

    @Override
    public QuestionSubmissionDto toDto(QuestionSubmission questionSubmission, boolean answerSubmissions, boolean questionSubmissionComments,
            Map<Long, List<QuestionSubmissionComment>> commentsCache,
            Map<Long, List<AnswerMcSubmission>> mcAnswersCache,
            Map<Long, List<AnswerEssaySubmission>> essayAnswersCache,
            Map<Long, List<AnswerFileSubmission>> fileAnswersCache) throws IOException {
        QuestionSubmissionDto questionSubmissionDto = QuestionSubmissionDto.builder().build();
        questionSubmissionDto.setQuestionSubmissionId(questionSubmission.getUuid());
        questionSubmissionDto.setSubmissionId(questionSubmission.getSubmission().getUuid());
        questionSubmissionDto.setQuestionId(questionSubmission.getQuestion().getUuid());
        questionSubmissionDto.setCalculatedPoints(questionSubmission.getCalculatedPoints());
        questionSubmissionDto.setAlteredGrade(questionSubmission.getAlteredGrade());
        long questionSubmissionId = questionSubmission.getQuestionSubmissionId();
        List<QuestionSubmissionCommentDto> questionSubmissionCommentDtoList = new ArrayList<>();

        if (questionSubmissionComments) {
            List<QuestionSubmissionComment> comments = commentsCache != null
                ? commentsCache.getOrDefault(questionSubmissionId, Collections.emptyList())
                : questionSubmissionCommentRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);

            for (QuestionSubmissionComment questionSubmissionComment : comments) {
                questionSubmissionCommentDtoList.add(questionSubmissionCommentService.toDto(questionSubmissionComment));
            }
        }

        questionSubmissionDto.setQuestionSubmissionCommentDtoList(questionSubmissionCommentDtoList);
        List<AnswerSubmissionDto> answerSubmissionDtoList = new ArrayList<>();

        if (answerSubmissions) {
            List<AnswerMcSubmission> answerMcSubmissions = mcAnswersCache != null
                ? mcAnswersCache.getOrDefault(questionSubmissionId, Collections.emptyList())
                : answerMcSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);
            List<AnswerEssaySubmission> answerEssaySubmissions = essayAnswersCache != null
                ? essayAnswersCache.getOrDefault(questionSubmissionId, Collections.emptyList())
                : answerEssaySubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);
            List<AnswerFileSubmission> answerFileSubmissions = fileAnswersCache != null
                ? fileAnswersCache.getOrDefault(questionSubmissionId, Collections.emptyList())
                : answerFileSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);

            for (AnswerMcSubmission answerMcSubmission : answerMcSubmissions) {
                answerSubmissionDtoList.add(answerSubmissionService.toDtoMC(answerMcSubmission));
            }

            for (AnswerEssaySubmission answerEssaySubmission : answerEssaySubmissions) {
                answerSubmissionDtoList.add(answerSubmissionService.toDtoEssay(answerEssaySubmission));
            }

            for (AnswerFileSubmission answerFileSubmission : answerFileSubmissions) {
                answerSubmissionDtoList.add(answerSubmissionService.toDtoFile(answerFileSubmission));
            }
        }

        questionSubmissionDto.setAnswerSubmissionDtoList(answerSubmissionDtoList);

        return questionSubmissionDto;
    }

    @Override
    public QuestionSubmission fromDto(QuestionSubmissionDto questionSubmissionDto) throws DataServiceException {
        QuestionSubmission questionSubmission = new QuestionSubmission();

        // questionSubmissionDto.getQuestionSubmissionId() (now a uuid) is intentionally not set on a new
        // QuestionSubmission here - the real numeric id/uuid are both IDENTITY/@PrePersist generated at
        // insert time regardless.
        questionSubmission.setCalculatedPoints(questionSubmissionDto.getCalculatedPoints());
        questionSubmission.setAlteredGrade(questionSubmissionDto.getAlteredGrade());
        Optional<Submission> submission = Optional.ofNullable(submissionRepository.findByUuid(questionSubmissionDto.getSubmissionId()));

        if (submission.isEmpty()) {
            throw new DataServiceException("Submission with submissionID: " + questionSubmissionDto.getSubmissionId() + "  does not exist");
        }

        questionSubmission.setSubmission(submission.get());

        // questionSubmissionDto.getQuestionId() is now a uuid, so resolve the entity by uuid and
        // manually verify it belongs to the submission's assessment (findByAssessment_AssessmentIdAndQuestionId
        // used to do both checks in a single numeric-id derived query)
        Question question = questionRepository.findByUuid(questionSubmissionDto.getQuestionId());

        if (question == null || !question.getAssessment().getAssessmentId().equals(submission.get().getAssessment().getAssessmentId())) {
            throw new DataServiceException("Question does not exist or does not belong to the submission and assessment");
        }

        questionSubmission.setQuestion(question);

        return questionSubmission;
    }

    private QuestionSubmission save(QuestionSubmission questionSubmission) {
        return questionSubmissionRepository.save(questionSubmission);
    }

    @Override
    public void deleteById(Long id) {
        questionSubmissionRepository.deleteByQuestionSubmissionId(id);
    }

    @Override
    @Transactional
    public QuestionSubmission automaticGradingMC(QuestionSubmission questionSubmission, AnswerMcSubmission answerMcSubmission) {
        if (BooleanUtils.isTrue(answerMcSubmission.getAnswerMc().getCorrect())) {
            questionSubmission.setCalculatedPoints(questionSubmission.getQuestion().getPoints());
        } else {
            questionSubmission.setCalculatedPoints(0f);
        }

        return questionSubmissionRepository.save(questionSubmission);
    }

    @Override
    public void validateDtoPost(QuestionSubmissionDto questionSubmissionDto, Long assessmentId, Long submissionId, boolean student) throws IdMissingException, DuplicateQuestionException, InvalidUserException {
        if (questionSubmissionDto.getQuestionId() == null) {
            throw new IdMissingException(TextConstants.ID_MISSING);
        }

        // questionSubmissionDto.getQuestionId() is now a uuid; resolve the numeric FK the
        // exists-by derived query below still expects
        Question existingQuestion = questionRepository.findByUuid(questionSubmissionDto.getQuestionId());
        Long existingQuestionId = existingQuestion != null ? existingQuestion.getQuestionId() : null;

        if (questionSubmissionRepository.existsBySubmission_Assessment_AssessmentIdAndSubmission_SubmissionIdAndQuestion_QuestionId(assessmentId, submissionId, existingQuestionId)) {
            throw new DuplicateQuestionException("Error 123: A question submission with question id " + questionSubmissionDto.getQuestionId() + " already exists in assessment with id " + assessmentId);
        }

        if (questionSubmissionDto.getAlteredGrade() != null && student) {
            throw new InvalidUserException(TextConstants.NOT_ENOUGH_PERMISSIONS + " Students cannot alter the grades.");
        }
    }

    @Override
    public HttpHeaders buildHeaders(UriComponentsBuilder ucBuilder, UUID experimentId, UUID conditionId, UUID treatmentId, UUID assessmentId, UUID submissionId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(ucBuilder.path("/api/experiments/{experimentId}/conditions/{conditionId}/treatments/{treatmentId}/assessments/{assessmentId}/submissions/{submissionId}/question_submissions")
                .buildAndExpand(experimentId, conditionId, treatmentId, assessmentId, submissionId).toUri());

        return headers;
    }

    @Override
    public void validateAndPrepareQuestionSubmissionList(List<QuestionSubmissionDto> questionSubmissionDtoList, long assessmentId, long submissionId, boolean student) throws IdInPostException, DataServiceException, InvalidUserException, IdMissingException, DuplicateQuestionException, AnswerNotMatchingException, AnswerSubmissionNotMatchingException, ExceedingLimitException, TypeNotSupportedException {
        try {
            UUID submissionUuid = submissionRepository.findUuidBySubmissionId(submissionId).orElse(null);

            for (QuestionSubmissionDto questionSubmissionDto : questionSubmissionDtoList) {
                if (questionSubmissionDto.getQuestionSubmissionId() != null) {
                    throw new IdInPostException(TextConstants.ID_IN_POST_ERROR);
                }

                validateDtoPost(questionSubmissionDto, assessmentId, submissionId, student);
                questionSubmissionDto.setSubmissionId(submissionUuid);
                QuestionSubmission questionSubmission = fromDto(questionSubmissionDto);

                if (questionSubmission.getQuestion().getQuestionType().equals(QuestionTypes.MC)
                    || questionSubmission.getQuestion().getQuestionType().equals(QuestionTypes.ESSAY)
                    || questionSubmission.getQuestion().getQuestionType().equals(QuestionTypes.FILE)) {
                    if (questionSubmissionDto.getAnswerSubmissionDtoList() != null) {
                        if (questionSubmissionDto.getAnswerSubmissionDtoList().size() > 1) {
                            throw new ExceedingLimitException("Error 145: Multiple choice and essay questions can only have one answer submission.");
                        } else if (CollectionUtils.isEmpty(questionSubmissionDto.getAnswerSubmissionDtoList())) {
                            questionSubmissionDto.getAnswerSubmissionDtoList().add(AnswerSubmissionDto.builder().build());
                        }
                    } else {
                        questionSubmissionDto.setAnswerSubmissionDtoList(new ArrayList<>());
                        questionSubmissionDto.getAnswerSubmissionDtoList().add(AnswerSubmissionDto.builder().build());
                    }

                }

                for (AnswerSubmissionDto answerSubmissionDto : questionSubmissionDto.getAnswerSubmissionDtoList()) {
                    if (answerSubmissionDto.getAnswerId() != null) {
                        Optional<AnswerMc> answerMc = Optional.ofNullable(answerMcRepository.findByUuid(answerSubmissionDto.getAnswerId()))
                            .filter(mc -> questionSubmission.getQuestion().getQuestionId().equals(mc.getQuestion().getQuestionId()));

                        if (answerMc.isEmpty()) {
                            throw new AnswerNotMatchingException(TextConstants.ANSWER_NOT_MATCHING);
                        }
                    }
                }
            }
        } catch (Exception ex) {
            throw new DataServiceException("Error 105: There is invalid data in the request. No question submissions or answer submissions will be created: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void validateQuestionSubmission(QuestionSubmissionDto questionSubmissionDto) throws DataServiceException {
        try {
            QuestionSubmission questionSubmission = questionSubmissionRepository.findByUuid(questionSubmissionDto.getQuestionSubmissionId());

            for (AnswerSubmissionDto answerSubmissionDto : questionSubmissionDto.getAnswerSubmissionDtoList()) {
                if (answerSubmissionDto.getAnswerSubmissionId() == null) {
                    throw new IdMissingException("Error 125: An existing answer submission id must be included in the request.");
                }

                switch (questionSubmission.getQuestion().getQuestionType().toString()) {
                    case "MC":
                        Optional<AnswerMcSubmission> answerMcSubmission = Optional.ofNullable(answerMcSubmissionRepository.findByUuid(answerSubmissionDto.getAnswerSubmissionId()));

                        if (answerMcSubmission.isEmpty()) {
                            throw new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING);
                        }

                        if (answerSubmissionDto.getAnswerId() != null) {
                            Optional<AnswerMc> answerMc = Optional.ofNullable(answerMcRepository.findByUuid(answerSubmissionDto.getAnswerId()))
                                .filter(mc -> questionSubmission.getQuestion().getQuestionId().equals(mc.getQuestion().getQuestionId()));

                            if (answerMc.isEmpty()) {
                                throw new AnswerNotMatchingException(TextConstants.ANSWER_NOT_MATCHING);
                            }
                        }

                        break;
                    case "ESSAY":
                        Optional<AnswerEssaySubmission> answerEssaySubmission = Optional.ofNullable(answerEssaySubmissionRepository.findByUuid(answerSubmissionDto.getAnswerSubmissionId()));

                        if (answerEssaySubmission.isEmpty()) {
                            throw new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING);
                        }

                        break;
                    default:
                        break;
                }
            }
        } catch (Exception ex) {
            throw new DataServiceException("Error 105: There is invalid data in the request. No question submissions or answer submissions will be updated: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void canSubmit(SecuredInfo securedInfo, long experimentId) throws ApiException, AssignmentAttemptException, AssignmentLockedException, IOException, TerracottaConnectorException {
        canSubmit(securedInfo, experimentId, false);
    }

    @Override
    public void canSubmit(SecuredInfo securedInfo, long experimentId, boolean preferLmsCheck) throws ApiException, AssignmentAttemptException, AssignmentLockedException, IOException, TerracottaConnectorException {
        // There are two possible ways to do this check. First, and preferred, is using LTI custom variable substitution to get the allowed attempts
        // and the number of student attempts. The second is by making LMS API calls to get the same information.

        if (!preferLmsCheck) {
            /* (Approach #1) Using LTI custom variable substitution */

            if (securedInfo.getUnlockAt() != null && securedInfo.getUnlockAt().after(Timestamp.from(Instant.now()))) {
                // assignment is not unlocked yet
                throw new AssignmentLockedException(
                    String.format(
                        TextConstants.ASSIGNMENT_LOCKED_UNTIL,
                        securedInfo.getUnlockAt().toInstant()
                    )
                );
            }

            if (securedInfo.getLockAt() != null && securedInfo.getLockAt().before(Timestamp.from(Instant.now()))) {
                // assignment is locked
                throw new AssignmentLockedException(
                    String.format(
                        TextConstants.ASSIGNMENT_LOCKED_AT,
                        securedInfo.getLockAt().toInstant()
                    )
                );
            }

            if (securedInfo.getAllowedAttempts() != null && securedInfo.getAllowedAttempts() == -1) {
                // unlimited attempts
                return;
            }

            if (securedInfo.getAllowedAttempts() != null && securedInfo.getStudentAttempts() != null) {
                if (securedInfo.getStudentAttempts() < securedInfo.getAllowedAttempts()) {
                    // more attempts left
                    return;
                }

                // attempts limit reached
                throw new AssignmentAttemptException(TextConstants.MAX_SUBMISSION_ATTEMPTS_REACHED);
            }
        }

        /* (Approach #2) Using LMS API calls */

        log.debug(
            "Checking attempts for LMS assignment ID: [{}] with LMS API calls (launch allowed attempts: [{}], student attempts: [{}], prefer LMS check: [{}])",
            securedInfo.getLmsAssignmentId(),
            securedInfo.getAllowedAttempts(),
            securedInfo.getStudentAttempts(),
            preferLmsCheck
        );

        Optional<Assignment> assignment = assignmentRepository.findByExposure_Experiment_ExperimentIdAndLmsAssignmentId(experimentId, securedInfo.getLmsAssignmentId());
        LtiUserEntity instructorUser = assignment.get().getExposure().getExperiment().getCreatedBy();
        Optional<LmsAssignment> lmsAssignment;
        List<LmsSubmission> submissionsList;

        try {
            lmsAssignment = apiClient.listAssignment(instructorUser, securedInfo.getLmsCourseId(), securedInfo.getLmsAssignmentId());
            submissionsList = apiClient.listSubmissions(instructorUser, securedInfo.getLmsAssignmentId(), securedInfo.getLmsCourseId());
        } catch (ApiException | RuntimeException e) {
            if (!LmsAuthorizationUtils.isAuthorizationFailure(e)) {
                throw e;
            }

            // this check runs on the experiment creator's LMS token, which the student can't fix -
            // tell the instructor, and tell the student it isn't something they did
            lmsReauthorizationNotificationService.notifyReauthorizationNeeded(
                instructorUser,
                "a student could not start or submit an assignment, because Terracotta could not check their attempts"
            );

            throw new AssignmentAttemptException(TextConstants.ATTEMPTS_UNCHECKABLE_INSTRUCTOR_REAUTHORIZATION);
        }

        Optional<LmsSubmission> submission = submissionsList.stream()
            .filter(sub -> sub.getUser() != null)
            .filter(sub -> Strings.CS.equals(sub.getUserId(), securedInfo.getLmsUserId()))
            .findFirst();

        if (lmsAssignment.isEmpty() || submission.isEmpty()) {
            // no extends assignment and no submissions exist
            return;
        }

        if (lmsAssignment.get().getUnlockAt() != null && lmsAssignment.get().getUnlockAt().after(Timestamp.from(Instant.now()))) {
            // assignment is not unlocked yet
            throw new AssignmentLockedException(
                String.format(
                    TextConstants.ASSIGNMENT_LOCKED_UNTIL,
                    lmsAssignment.get().getUnlockAt().toInstant()
                )
            );
        }

        if (lmsAssignment.get().getLockAt() != null && lmsAssignment.get().getLockAt().before(Timestamp.from(Instant.now()))) {
            // assignment is locked
            throw new AssignmentLockedException(
                String.format(
                    TextConstants.ASSIGNMENT_LOCKED_AT,
                    lmsAssignment.get().getLockAt().toInstant()
                )
            );
        }

        int allowedAttempts = lmsAssignment.get().getAllowedAttempts();

        if (submission.get().getAttempt() == null || allowedAttempts <= 0) {
            // allowed attempts is infinite
            return;
        }

        Long attempt = submission.get().getAttempt();

        if (attempt.intValue() < allowedAttempts) {
            return;
        }

        // all allowable submission checks have failed, disallow submit attempt
        throw new AssignmentAttemptException(TextConstants.MAX_SUBMISSION_ATTEMPTS_REACHED);
    }

    // in a transaction of its own: it calls postQuestionSubmissions from inside this class, which
    // doesn't go through the proxy, so that method's transaction and submission lock need this one
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<QuestionSubmissionDto> handleFileQuestionSubmission(MultipartFile file, String questionSubmissionDtoStr, long experimentId, long assessmentId, long submissionId, boolean student, SecuredInfo securedInfo)
            throws IOException, ApiException, AssignmentAttemptException, IdInPostException, DataServiceException, DuplicateQuestionException, InvalidUserException, IdMissingException,
                AnswerSubmissionNotMatchingException, AnswerNotMatchingException, ExceedingLimitException, TypeNotSupportedException, TerracottaConnectorException, AssignmentLockedException {
        String fileName = file.getResource().getFilename();

        FileSubmissionLocal fileSubmissionLocal = fileStorageService.saveFileSubmissionLocal(file);
        QuestionSubmissionDto questionSubmissionDto = jsonMapper.readValue(questionSubmissionDtoStr, QuestionSubmissionDto.class);
        AnswerSubmissionDto answerSubmissionDto = AnswerSubmissionDto.builder().build();
        answerSubmissionDto.setFileName(fileName);
        answerSubmissionDto.setMimeType(file.getContentType());
        answerSubmissionDto.setFileUri(fileSubmissionLocal.filePath());

        if (fileSubmissionLocal.compressed()) {
            answerSubmissionDto.setEncryptionPhrase(fileSubmissionLocal.encryptionPhrase());
            answerSubmissionDto.setEncryptionMethod(fileSubmissionLocal.encryptionMethod());
        }

        List<AnswerSubmissionDto> answerSubmissionDtoList = new ArrayList<>();
        answerSubmissionDtoList.add(answerSubmissionDto);
        questionSubmissionDto.setAnswerSubmissionDtoList(answerSubmissionDtoList);

        List<QuestionSubmissionDto> questionSubmissionDtoList = new ArrayList<>();
        questionSubmissionDtoList.add(questionSubmissionDto);

        canSubmit(securedInfo, experimentId);
        validateAndPrepareQuestionSubmissionList(questionSubmissionDtoList, assessmentId, submissionId, student);

        return postQuestionSubmissions(questionSubmissionDtoList, assessmentId, submissionId, student);
    }

    public List<QuestionSubmissionDto> handleFileQuestionSubmissionUpdate(MultipartFile file, String questionSubmissionDtoStr, long experimentId, long assessmentId, long submissionId, long questionSubmissionId, boolean student, SecuredInfo securedInfo)
            throws IOException, ApiException, AssignmentAttemptException, IdInPostException, DataServiceException, DuplicateQuestionException, InvalidUserException, IdMissingException,
                AnswerSubmissionNotMatchingException, AnswerNotMatchingException, ExceedingLimitException, TypeNotSupportedException, QuestionSubmissionNotMatchingException, TerracottaConnectorException, AssignmentLockedException {
        QuestionSubmissionDto questionSubmissionDto = jsonMapper.readValue(questionSubmissionDtoStr, QuestionSubmissionDto.class);
        QuestionSubmission questionSubmission = questionSubmissionRepository.findByQuestionSubmissionId(questionSubmissionId);

        if (questionSubmission == null) {
            throw new QuestionSubmissionNotMatchingException(TextConstants.QUESTION_SUBMISSION_NOT_MATCHING);
        }

        List<AnswerFileSubmission> answerFileSubmissions = answerFileSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);

        CollectionUtils.emptyIfNull(answerFileSubmissions).stream()
            .forEach(
                answerFileSubmission -> {
                    // remove file from file system
                    File existingFileSubmission = fileStorageService.getFileSubmissionLocal(answerFileSubmission.getAnswerFileSubmissionId());

                    try {
                        if (Files.deleteIfExists(existingFileSubmission.toPath())) {
                            log.info("File submission deleted: file name: '{}', answer submission ID: '{}'", answerFileSubmission.getFileName(), answerFileSubmission.getAnswerFileSubmissionId());
                        } else {
                            log.info("File submission NOT deleted: file name: '{}', answer submission ID: '{}'", answerFileSubmission.getFileName(), answerFileSubmission.getAnswerFileSubmissionId());
                        }
                    } catch (Exception e) {
                        log.error("File submission NOT deleted: file name: '{}', answer submission ID: '{}'", answerFileSubmission.getFileName(), answerFileSubmission.getAnswerFileSubmissionId(), e);
                    }

                    // remove row from database
                    answerFileSubmissionRepository.delete(answerFileSubmission);
                }
            );

        String fileName = file.getResource().getFilename();

        FileSubmissionLocal fileSubmissionLocal = fileStorageService.saveFileSubmissionLocal(file);
        AnswerSubmissionDto answerSubmissionDto = AnswerSubmissionDto.builder().build();
        answerSubmissionDto.setFileName(fileName);
        answerSubmissionDto.setMimeType(file.getContentType());
        answerSubmissionDto.setFileUri(fileSubmissionLocal.filePath());

        if (fileSubmissionLocal.compressed()) {
            answerSubmissionDto.setEncryptionPhrase(fileSubmissionLocal.encryptionPhrase());
            answerSubmissionDto.setEncryptionMethod(fileSubmissionLocal.encryptionMethod());
        }

        List<AnswerSubmissionDto> answerSubmissionDtoList = new ArrayList<>();
        answerSubmissionDtoList.add(answerSubmissionDto);
        questionSubmissionDto.setAnswerSubmissionDtoList(answerSubmissionDtoList);

        List<QuestionSubmissionDto> questionSubmissionDtoList = new ArrayList<>();
        questionSubmissionDtoList.add(questionSubmissionDto);

        canSubmit(securedInfo, experimentId);
        validateAndPrepareQuestionSubmissionList(questionSubmissionDtoList, assessmentId, submissionId, student);

        updateQuestionSubmissions(Collections.singletonMap(questionSubmission, questionSubmissionDto), student);

        return questionSubmissionDtoList;
    }

}
