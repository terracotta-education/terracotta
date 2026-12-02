package edu.iu.terracotta.service.app.impl;

import edu.iu.terracotta.dao.entity.AnswerEssaySubmission;
import edu.iu.terracotta.dao.entity.AnswerFileSubmission;
import edu.iu.terracotta.dao.entity.AnswerMc;
import edu.iu.terracotta.dao.entity.AnswerMcSubmission;
import edu.iu.terracotta.dao.entity.FileSubmissionLocal;
import edu.iu.terracotta.dao.entity.QuestionSubmission;
import edu.iu.terracotta.dao.entity.integrations.AnswerIntegrationSubmission;
import edu.iu.terracotta.dao.exceptions.AnswerNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AnswerSubmissionNotMatchingException;
import edu.iu.terracotta.dao.model.dto.AnswerSubmissionDto;
import edu.iu.terracotta.dao.model.dto.FileResponseDto;
import edu.iu.terracotta.dao.model.enums.SubmissionType;
import edu.iu.terracotta.dao.repository.AnswerEssaySubmissionRepository;
import edu.iu.terracotta.dao.repository.AnswerFileSubmissionRepository;
import edu.iu.terracotta.dao.repository.AnswerMcRepository;
import edu.iu.terracotta.dao.repository.AnswerMcSubmissionRepository;
import edu.iu.terracotta.dao.repository.QuestionSubmissionRepository;
import edu.iu.terracotta.dao.repository.integrations.AnswerIntegrationSubmissionRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.exceptions.ExceedingLimitException;
import edu.iu.terracotta.exceptions.IdInPostException;
import edu.iu.terracotta.exceptions.IdMissingException;
import edu.iu.terracotta.exceptions.TypeNotSupportedException;
import edu.iu.terracotta.service.app.AnswerSubmissionService;
import edu.iu.terracotta.service.app.FileStorageService;
import edu.iu.terracotta.utils.TextConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.codec.binary.Base64;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"squid:S1192", "PMD.GuardLogStatement", "PMD.PreserveStackTrace"})
public class AnswerSubmissionServiceImpl implements AnswerSubmissionService {

    private final AnswerEssaySubmissionRepository answerEssaySubmissionRepository;
    private final AnswerFileSubmissionRepository answerFileSubmissionRepository;
    private final AnswerIntegrationSubmissionRepository answerIntegrationSubmissionRepository;
    private final AnswerMcRepository answerMcRepository;
    private final AnswerMcSubmissionRepository answerMcSubmissionRepository;
    private final QuestionSubmissionRepository questionSubmissionRepository;
    private final FileStorageService fileStorageService;

    @Override
    public List<AnswerSubmissionDto> getAnswerSubmissions(long questionSubmissionId, String answerType) throws DataServiceException, IOException {
        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, answerType);

        if (submissionType == null) {
            throw new DataServiceException("Error 103: Answer type not supported.");
        }

        switch (submissionType) {
            case MC:
                return getAnswerMcSubmissions(questionSubmissionId);
            case ESSAY:
                return getAnswerEssaySubmissions(questionSubmissionId);
            case FILE:
                return getAnswerFileSubmissions(questionSubmissionId);
            default:
                throw new DataServiceException("Error 103: Answer type not supported.");
        }
    }

    @Override
    public AnswerSubmissionDto getAnswerSubmission(long answerSubmissionId, String answerType) throws DataServiceException, IOException {
        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, answerType);

        if (submissionType == null) {
            throw new DataServiceException("Error 103: Answer type not supported.");
        }

        switch (submissionType) {
            case MC:
                return toDtoMC(getAnswerMcSubmission(answerSubmissionId));
            case ESSAY:
                return toDtoEssay(getAnswerEssaySubmission(answerSubmissionId));
            case FILE:
                return toDtoFile(getAnswerFileSubmission(answerSubmissionId));
            default:
                throw new DataServiceException("Error 103: Answer type not supported.");
        }
    }

    @Override
    public AnswerSubmissionDto postAnswerSubmission(AnswerSubmissionDto answerSubmissionDto, long questionSubmissionId) throws IdInPostException, DataServiceException, TypeNotSupportedException, IOException {
        if (answerSubmissionDto.getAnswerSubmissionId() != null) {
            throw new IdInPostException(TextConstants.ID_IN_POST_ERROR);
        }

        answerSubmissionDto.setQuestionSubmissionId(questionSubmissionRepository.findUuidByQuestionSubmissionId(questionSubmissionId).orElse(null));

        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, getAnswerType(questionSubmissionId));

        if (submissionType == null) {
            throw new TypeNotSupportedException("Error 103: Answer type not supported.");
        }

        switch (submissionType) {
            case MC:
                AnswerMcSubmission answerMcSubmission;

                try {
                    answerMcSubmission = fromDtoMC(answerSubmissionDto);
                } catch (DataServiceException ex) {
                    throw new DataServiceException("Error 105: Unable to create answer submission: " + ex.getMessage());
                }

                return toDtoMC(answerMcSubmissionRepository.save(answerMcSubmission));
            case ESSAY:
                AnswerEssaySubmission answerEssaySubmission;

                try {
                    answerEssaySubmission = fromDtoEssay(answerSubmissionDto);
                } catch (DataServiceException ex) {
                    throw new DataServiceException("Error 105: Unable to create answer submission: " + ex.getMessage());
                }

                return toDtoEssay(answerEssaySubmissionRepository.save(answerEssaySubmission));
            case FILE:
                AnswerFileSubmission answerFileSubmission;

                try {
                    answerFileSubmission = fromDtoFile(answerSubmissionDto);
                } catch (DataServiceException ex) {
                    throw new DataServiceException("Error 105: Unable to create file submission: ", ex);
                }

                return toDtoFile(answerFileSubmissionRepository.save(answerFileSubmission));
            case INTEGRATION:
                AnswerIntegrationSubmission answerIntegrationSubmission;

                try {
                    answerIntegrationSubmission = fromDtoIntegration(answerSubmissionDto);
                } catch (DataServiceException ex) {
                    throw new DataServiceException("Error 105: Unable to create file submission: ", ex);
                }

                return toDtoIntegration(answerIntegrationSubmission);
            default:
                throw new TypeNotSupportedException("Error 103: Answer type not supported.");
        }
    }

    @Override
    // READ_COMMITTED: after waiting on the question submission lock below, the second of two
    // overlapping requests must see what the first committed. Under REPEATABLE READ its reads would
    // still come from the snapshot taken at its first read, before the wait
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<AnswerSubmissionDto> postAnswerSubmissions(List<AnswerSubmissionDto> answerSubmissionDtoList)
            throws IdMissingException, ExceedingLimitException, TypeNotSupportedException, IdInPostException, DataServiceException, IOException {
        List<AnswerSubmissionDto> returnedDtoList = new ArrayList<>();

        for (AnswerSubmissionDto answerSubmissionDto : answerSubmissionDtoList) {
            if (answerSubmissionDto.getQuestionSubmissionId() == null) {
                throw new IdMissingException(TextConstants.ID_MISSING);
            }

            Long questionSubmissionId = resolveQuestionSubmissionId(answerSubmissionDto.getQuestionSubmissionId());

            // two answers to one question at once (two tabs) would both find none and both save one.
            // The second now waits here for the first to commit, then finds its answer
            if (questionSubmissionId != null) {
                questionSubmissionRepository.lockByQuestionSubmissionId(questionSubmissionId);
            }

            if (existsByQuestionSubmissionId(questionSubmissionId)) {
                throw new ExceedingLimitException("Error 145: Multiple choice and essay questions can only have one answer submission.");
            }

            returnedDtoList.add(postAnswerSubmission(answerSubmissionDto, questionSubmissionId));
        }

        return returnedDtoList;
    }

    // AnswerSubmissionDto.questionSubmissionId is a uuid (FK to QuestionSubmission), but the derived-query
    // repository methods below are all still keyed on the numeric id, so resolve it here once per dto.
    private Long resolveQuestionSubmissionId(UUID questionSubmissionUuid) {
        return Optional.ofNullable(questionSubmissionUuid)
            .map(questionSubmissionRepository::findByUuid)
            .map(QuestionSubmission::getQuestionSubmissionId)
            .orElse(null);
    }

    private boolean existsByQuestionSubmissionId(Long questionSubmissionId) throws TypeNotSupportedException {
        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, getAnswerType(questionSubmissionId));

        if (submissionType == null) {
            throw new TypeNotSupportedException("Error 103: Answer type not supported.");
        }

        switch (submissionType) {
            case MC:
                return CollectionUtils.isNotEmpty(findByQuestionSubmissionIdMC(questionSubmissionId));
            case ESSAY:
                return CollectionUtils.isNotEmpty(findAllByQuestionSubmissionIdEssay(questionSubmissionId));
            case FILE:
                return CollectionUtils.isNotEmpty(answerFileSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId));
            case INTEGRATION:
                return CollectionUtils.isNotEmpty(answerIntegrationSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId));
            default:
                throw new TypeNotSupportedException("Error 103: Answer type not supported.");
        }
    }

    @Override
    public void updateAnswerSubmission(AnswerSubmissionDto answerSubmissionDto, long answerSubmissionId, String answerType) throws AnswerNotMatchingException, DataServiceException {
        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, answerType);

        if (submissionType == null) {
            throw new DataServiceException("Error 103: Answer type not supported.");
        }

        switch (submissionType) {
            case MC:
                updateAnswerMcSubmission(answerSubmissionId, answerSubmissionDto);
                break;
            case ESSAY:
                updateAnswerEssaySubmission(answerSubmissionId, answerSubmissionDto);
                break;
            case FILE:
                updateAnswerFileSubmission(answerSubmissionId, answerSubmissionDto);
                break;
            case INTEGRATION:
            default:
                throw new DataServiceException("Error 103: Answer type not supported.");
        }
    }

    @Override
    public void deleteAnswerSubmission(long answerSubmissionId, String answerType) throws DataServiceException {
        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, answerType);

        if (submissionType == null) {
            throw new DataServiceException("Error 103: Answer type not supported.");
        }

        switch (submissionType) {
            case MC:
                answerMcSubmissionRepository.deleteByAnswerMcSubId(answerSubmissionId);
                break;
            case ESSAY:
                answerEssaySubmissionRepository.deleteByAnswerEssaySubmissionId(answerSubmissionId);
                break;
            case FILE:
                answerFileSubmissionRepository.deleteByAnswerFileSubmissionId(answerSubmissionId);
                break;
            case INTEGRATION:
                answerIntegrationSubmissionRepository.deleteById(answerSubmissionId);
                break;
            default:
                throw new DataServiceException("Error 103: Answer type not supported.");
        }
    }

    @Override
    public long resolveAnswerSubmissionId(UUID uuid, String answerType) throws AnswerSubmissionNotMatchingException {
        SubmissionType submissionType = EnumUtils.getEnum(SubmissionType.class, answerType);

        if (submissionType == null) {
            throw new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING);
        }

        switch (submissionType) {
            case MC:
                return Optional.ofNullable(answerMcSubmissionRepository.findByUuid(uuid))
                    .map(AnswerMcSubmission::getAnswerMcSubId)
                    .orElseThrow(() -> new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING));
            case ESSAY:
                return Optional.ofNullable(answerEssaySubmissionRepository.findByUuid(uuid))
                    .map(AnswerEssaySubmission::getAnswerEssaySubmissionId)
                    .orElseThrow(() -> new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING));
            case FILE:
                return Optional.ofNullable(answerFileSubmissionRepository.findByUuid(uuid))
                    .map(AnswerFileSubmission::getAnswerFileSubmissionId)
                    .orElseThrow(() -> new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING));
            case INTEGRATION:
                return Optional.ofNullable(answerIntegrationSubmissionRepository.findByUuid(uuid))
                    .map(AnswerIntegrationSubmission::getId)
                    .orElseThrow(() -> new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING));
            default:
                throw new AnswerSubmissionNotMatchingException(TextConstants.ANSWER_SUBMISSION_NOT_MATCHING);
        }
    }

    /*
    MULTIPLE CHOICE SUBMISSION METHODS
     */

    private List<AnswerMcSubmission> findByQuestionSubmissionIdMC(Long questionSubmissionId) {
        return answerMcSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);
    }

    @Override
    public List<AnswerSubmissionDto> getAnswerMcSubmissions(Long questionSubmissionId) {
        return CollectionUtils.emptyIfNull(findByQuestionSubmissionIdMC(questionSubmissionId)).stream()
            .map(this::toDtoMC)
            .toList();
    }

    @Override
    public AnswerSubmissionDto toDtoMC(AnswerMcSubmission answer) {
        AnswerSubmissionDto answerSubmissionDto = AnswerSubmissionDto.builder().build();
        answerSubmissionDto.setAnswerSubmissionId(answer.getUuid());
        answerSubmissionDto.setQuestionSubmissionId(answer.getQuestionSubmission().getUuid());

        if (answer.getAnswerMc() != null) {
            answerSubmissionDto.setAnswerId(answer.getAnswerMc().getUuid());
        }

        return answerSubmissionDto;
    }

    @Override
    public AnswerMcSubmission fromDtoMC(AnswerSubmissionDto answerSubmissionDto) throws DataServiceException {
        AnswerMcSubmission answerMcSubmission = new AnswerMcSubmission();
        // answerSubmissionDto.getAnswerSubmissionId() is intentionally not assigned here: the numeric
        // id is generated at insert time, and (post-uuid-migration) the incoming dto's answerSubmissionId
        // is a client-supplied uuid that would collide with the entity's own generated uuid.

        if (answerSubmissionDto.getAnswerId() != null) {
            Optional<AnswerMc> answerMc = Optional.ofNullable(answerMcRepository.findByUuid(answerSubmissionDto.getAnswerId()));

            if (answerMc.isEmpty()) {
                throw new DataServiceException("The MC answer for the answer submission does not exist.");
            }

            answerMcSubmission.setAnswerMc(answerMc.get());
        }

        Optional<QuestionSubmission> questionSubmission = Optional.ofNullable(questionSubmissionRepository.findByUuid(answerSubmissionDto.getQuestionSubmissionId()));

        if (questionSubmission.isEmpty()) {
            throw new DataServiceException("The question submission for the answer submission does not exist.");
        }

        answerMcSubmission.setQuestionSubmission(questionSubmission.get());

        return answerMcSubmission;
    }

    private AnswerMcSubmission getAnswerMcSubmission(Long answerSubmissionId) {
        return answerMcSubmissionRepository.findByAnswerMcSubId(answerSubmissionId);
    }

    @Override
    public void updateAnswerMcSubmission(Long id, AnswerSubmissionDto answerSubmissionDto) throws AnswerNotMatchingException {
        AnswerMcSubmission answerMcSubmission = getAnswerMcSubmission(id);
        Optional<AnswerMc> answerMc = Optional.ofNullable(answerMcRepository.findByUuid(answerSubmissionDto.getAnswerId()));

        if (answerMc.isEmpty()) {
            throw new AnswerNotMatchingException(TextConstants.ANSWER_NOT_MATCHING);
        }

        answerMcSubmission.setAnswerMc(answerMc.get());

        answerMcSubmissionRepository.saveAndFlush( answerMcSubmission);
    }

    /*
    ESSAY SUBMISSION METHODS
     */

    private List<AnswerEssaySubmission> findAllByQuestionSubmissionIdEssay(Long questionSubmissionId) {
        return answerEssaySubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId);
    }

    @Override
    public List<AnswerSubmissionDto> getAnswerEssaySubmissions(Long questionSubmissionId) {
        return CollectionUtils.emptyIfNull(findAllByQuestionSubmissionIdEssay(questionSubmissionId)).stream()
            .map(this::toDtoEssay)
            .toList();
    }

    @Override
    public AnswerSubmissionDto toDtoEssay(AnswerEssaySubmission answer) {
        AnswerSubmissionDto answerSubmissionDto = AnswerSubmissionDto.builder().build();
        answerSubmissionDto.setAnswerSubmissionId(answer.getUuid());
        answerSubmissionDto.setQuestionSubmissionId(answer.getQuestionSubmission().getUuid());
        answerSubmissionDto.setResponse(answer.getResponse());

        return answerSubmissionDto;
    }

    @Override
    public AnswerEssaySubmission fromDtoEssay(AnswerSubmissionDto answerSubmissionDto) throws DataServiceException{
        AnswerEssaySubmission answerEssaySubmission = new AnswerEssaySubmission();
        // answerSubmissionDto.getAnswerSubmissionId() is intentionally not assigned here: the numeric
        // id is generated at insert time, and (post-uuid-migration) the incoming dto's answerSubmissionId
        // is a client-supplied uuid that would collide with the entity's own generated uuid.
        answerEssaySubmission.setResponse(answerSubmissionDto.getResponse());
        Optional<QuestionSubmission> questionSubmission = Optional.ofNullable(questionSubmissionRepository.findByUuid(answerSubmissionDto.getQuestionSubmissionId()));

        if (questionSubmission.isEmpty()) {
            throw new DataServiceException("Question submission for answer submission does not exist.");
        }

        answerEssaySubmission.setQuestionSubmission(questionSubmission.get());

        return answerEssaySubmission;
    }

    private AnswerEssaySubmission getAnswerEssaySubmission(Long answerSubmissionId) {
        return answerEssaySubmissionRepository.findByAnswerEssaySubmissionId(answerSubmissionId);
    }

    @Override
    public void updateAnswerEssaySubmission(Long id, AnswerSubmissionDto answerSubmissionDto) {
        AnswerEssaySubmission answerEssaySubmission = getAnswerEssaySubmission(id);
        answerEssaySubmission.setResponse(answerSubmissionDto.getResponse());
        answerEssaySubmissionRepository.saveAndFlush(answerEssaySubmission);
    }

    @Override
    public String getAnswerType(Long questionSubmissionId) {
        QuestionSubmission questionSubmission = questionSubmissionRepository.findByQuestionSubmissionId(questionSubmissionId);

        return questionSubmission.getQuestion().getQuestionType().toString();
    }

    @Override
    public HttpHeaders buildHeaders(UriComponentsBuilder ucBuilder, UUID experimentId, UUID conditionId, UUID treatmentId, UUID assessmentId, UUID submissionId, UUID questionSubmissionId, UUID answerSubmissionId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(ucBuilder.path(
                "/{experimentId}/conditions/{conditionId}/treatments/{treatmentId}/assessments/{assessmentId}/submissions/{submissionId}/question_submissions/{questionSubmissionId}/answer_submissions/{answerSubmissionId}")
                .buildAndExpand(experimentId, conditionId, treatmentId, assessmentId, submissionId, questionSubmissionId, answerSubmissionId).toUri());

        return headers;
    }

    @Override
    public AnswerSubmissionDto toDtoFile(AnswerFileSubmission answerFileSubmission) throws IOException {
        return toDtoFile(answerFileSubmission, false);
    }

    private AnswerSubmissionDto toDtoFile(AnswerFileSubmission answerFileSubmission, boolean includeFileContent) throws IOException {
        AnswerSubmissionDto answerSubmissionDto = AnswerSubmissionDto.builder().build();
        answerSubmissionDto.setAnswerSubmissionId(answerFileSubmission.getUuid());
        answerSubmissionDto.setQuestionSubmissionId(answerFileSubmission.getQuestionSubmission().getUuid());
        answerSubmissionDto.setMimeType(answerFileSubmission.getMimeType());
        answerSubmissionDto.setFileName(answerFileSubmission.getFileName());

        if (includeFileContent) {
            byte[] encoded = Base64.encodeBase64(FileUtils.readFileToByteArray(fileStorageService.getFileSubmissionLocal(answerFileSubmission.getAnswerFileSubmissionId())));
            String fileContent = new String(encoded, StandardCharsets.UTF_8);
            answerSubmissionDto.setFileContent(fileContent);
        }

        return answerSubmissionDto;
    }

    @Override
    public AnswerFileSubmission fromDtoFile(AnswerSubmissionDto answerSubmissionDto) throws DataServiceException {
        AnswerFileSubmission answerFileSubmission = new AnswerFileSubmission();
        // answerSubmissionDto.getAnswerSubmissionId() is intentionally not assigned here: the numeric
        // id is generated at insert time, and (post-uuid-migration) the incoming dto's answerSubmissionId
        // is a client-supplied uuid that would collide with the entity's own generated uuid.
        answerFileSubmission.setFileContent(StringUtils.getBytes(answerSubmissionDto.getFileContent(), StandardCharsets.UTF_8));
        answerFileSubmission.setFileName(answerSubmissionDto.getFileName());
        answerFileSubmission.setMimeType(answerSubmissionDto.getMimeType());
        answerFileSubmission.setFileUri(answerSubmissionDto.getFileUri());
        answerFileSubmission.setEncryptionMethod(answerSubmissionDto.getEncryptionMethod());
        answerFileSubmission.setEncryptionPhrase(answerSubmissionDto.getEncryptionPhrase());
        Optional<QuestionSubmission> questionSubmission = Optional.ofNullable(questionSubmissionRepository.findByUuid(answerSubmissionDto.getQuestionSubmissionId()));

        if (questionSubmission.isEmpty()) {
            throw new DataServiceException("Question submission for answer submission does not exist.");
        }

        answerFileSubmission.setQuestionSubmission(questionSubmission.get());

        return answerFileSubmission;
    }

    @Override
    public List<AnswerSubmissionDto> getAnswerFileSubmissions(Long questionSubmissionId) throws IOException {
        List<AnswerSubmissionDto> answerSubmissionDtoList = new ArrayList<>();

        for (AnswerFileSubmission answerFileSubmission : answerFileSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionId)) {
            answerSubmissionDtoList.add(toDtoFile(answerFileSubmission));
        }

        return answerSubmissionDtoList;
    }

    private AnswerFileSubmission getAnswerFileSubmission(Long answerSubmissionId) {
        return answerFileSubmissionRepository.findByAnswerFileSubmissionId(answerSubmissionId);
    }

    @Override
    public FileResponseDto getFileResponseDto(long answerSubmissionId) throws IOException {
        AnswerFileSubmission answerFileSubmission = answerFileSubmissionRepository.findByAnswerFileSubmissionId(answerSubmissionId);

        FileResponseDto fileResponseDto = new FileResponseDto();
        fileResponseDto.setFileName(answerFileSubmission.getFileName());
        fileResponseDto.setMimeType(answerFileSubmission.getMimeType());
        fileResponseDto.setFile(fileStorageService.getFileSubmissionLocal(answerFileSubmission.getAnswerFileSubmissionId()));

        return fileResponseDto;
    }

    @Override
    public void updateAnswerFileSubmission(Long id, AnswerSubmissionDto answerSubmissionDto) {
        AnswerFileSubmission answerFileSubmission = getAnswerFileSubmission(id);
        answerFileSubmission.setFileContent(StringUtils.getBytes(answerSubmissionDto.getFileContent(), StandardCharsets.UTF_8));
        answerFileSubmissionRepository.saveAndFlush(answerFileSubmission);
    }

    public AnswerSubmissionDto handleFileAnswerSubmission(AnswerSubmissionDto answerSubmissionDto, MultipartFile file) throws IdInPostException, DataServiceException, TypeNotSupportedException, IOException {
        FileSubmissionLocal fileSubmissionLocal = fileStorageService.saveFileSubmissionLocal(file);
        answerSubmissionDto.setFileName(file.getResource().getFilename());
        answerSubmissionDto.setMimeType(file.getContentType());
        answerSubmissionDto.setFileUri(fileSubmissionLocal.filePath());

        if (fileSubmissionLocal.compressed()) {
            answerSubmissionDto.setEncryptionPhrase(fileSubmissionLocal.encryptionPhrase());
            answerSubmissionDto.setEncryptionMethod(fileSubmissionLocal.encryptionMethod());
        }

        return postAnswerSubmission(answerSubmissionDto, resolveQuestionSubmissionId(answerSubmissionDto.getQuestionSubmissionId()));
    }

    public AnswerSubmissionDto handleFileAnswerSubmissionUpdate(AnswerSubmissionDto answerSubmissionDto, MultipartFile file) throws IdInPostException, DataServiceException, TypeNotSupportedException, IOException {
        // answerSubmissionDto.getQuestionSubmissionId() is a uuid; resolve the entity first since the
        // derived query below is still keyed on the numeric id (no _Uuid variant is added for it)
        QuestionSubmission questionSubmissionForFileLookup = questionSubmissionRepository.findByUuid(answerSubmissionDto.getQuestionSubmissionId());
        List<AnswerFileSubmission> answerFileSubmissions = questionSubmissionForFileLookup != null
            ? answerFileSubmissionRepository.findByQuestionSubmission_QuestionSubmissionId(questionSubmissionForFileLookup.getQuestionSubmissionId())
            : Collections.emptyList();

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

        FileSubmissionLocal fileSubmissionLocal = fileStorageService.saveFileSubmissionLocal(file);
        answerSubmissionDto.setAnswerSubmissionId(null);
        answerSubmissionDto.setFileName(file.getResource().getFilename());
        answerSubmissionDto.setMimeType(file.getContentType());
        answerSubmissionDto.setFileUri(fileSubmissionLocal.filePath());

        if (fileSubmissionLocal.compressed()) {
            answerSubmissionDto.setEncryptionPhrase(fileSubmissionLocal.encryptionPhrase());
            answerSubmissionDto.setEncryptionMethod(fileSubmissionLocal.encryptionMethod());
        }

        return postAnswerSubmission(answerSubmissionDto, resolveQuestionSubmissionId(answerSubmissionDto.getQuestionSubmissionId()));
    }

    private AnswerSubmissionDto toDtoIntegration(AnswerIntegrationSubmission answerIntegrationSubmission) throws IOException {
        AnswerSubmissionDto answerSubmissionDto = AnswerSubmissionDto.builder().build();
        answerSubmissionDto.setAnswerSubmissionId(answerIntegrationSubmission.getUuid());
        answerSubmissionDto.setQuestionSubmissionId(answerIntegrationSubmission.getQuestionSubmission().getUuid());

        return answerSubmissionDto;
    }

    @Override
    public AnswerIntegrationSubmission fromDtoIntegration(AnswerSubmissionDto answerSubmissionDto) throws DataServiceException {
        QuestionSubmission questionSubmission = Optional.ofNullable(questionSubmissionRepository.findByUuid(answerSubmissionDto.getQuestionSubmissionId()))
            .orElseThrow(() -> new DataServiceException("Question submission for answer submission does not exist."));

        return AnswerIntegrationSubmission.builder()
            .questionSubmission(questionSubmission)
            .build();
    }

}
