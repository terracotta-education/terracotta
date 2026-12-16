package edu.iu.terracotta.service.app.impl;

import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiContextEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.LtiUserEntity;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiContextRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.LtiUserRepository;
import edu.iu.terracotta.connectors.generic.dao.repository.lti.PlatformDeploymentRepository;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.ConnectionException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiJwtService;
import edu.iu.terracotta.dao.entity.Condition;
import edu.iu.terracotta.dao.entity.ConsentDocument;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.entity.Participant;
import edu.iu.terracotta.dao.exceptions.AssignmentNotEditedException;
import edu.iu.terracotta.dao.exceptions.ExperimentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ParticipantNotUpdatedException;
import edu.iu.terracotta.dao.model.dto.ConditionDto;
import edu.iu.terracotta.dao.model.dto.ConsentDto;
import edu.iu.terracotta.dao.model.dto.ExperimentDto;
import edu.iu.terracotta.dao.model.dto.ExposureDto;
import edu.iu.terracotta.dao.model.enums.DistributionTypes;
import edu.iu.terracotta.dao.model.enums.ExposureTypes;
import edu.iu.terracotta.dao.model.enums.ParticipationTypes;
import edu.iu.terracotta.dao.repository.ConditionRepository;
import edu.iu.terracotta.dao.repository.ConsentDocumentRepository;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.dao.repository.ExposureRepository;
import edu.iu.terracotta.dao.repository.ParticipantRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.exceptions.TitleValidationException;
import edu.iu.terracotta.exceptions.WrongValueException;
import edu.iu.terracotta.runner.lmsassignmentdelete.model.LmsAssignmentDeletion;
import edu.iu.terracotta.service.app.AssignmentService;
import edu.iu.terracotta.service.app.ConditionService;
import edu.iu.terracotta.service.app.ExperimentService;
import edu.iu.terracotta.service.app.async.LmsAssignmentDeletionAsyncService;
import edu.iu.terracotta.service.app.distribute.ExperimentCopyCandidateService;
import edu.iu.terracotta.service.app.ExposureService;
import edu.iu.terracotta.service.app.FeatureService;
import edu.iu.terracotta.service.app.FileStorageService;
import edu.iu.terracotta.service.app.ParticipantService;
import edu.iu.terracotta.service.app.async.LmsAssignmentSyncService;
import edu.iu.terracotta.service.app.async.ParticipantAsyncService;
import edu.iu.terracotta.utils.TextConstants;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
public class ExperimentServiceImpl implements ExperimentService {

    private final ConditionRepository conditionRepository;
    private final ConsentDocumentRepository consentDocumentRepository;
    private final ExperimentRepository experimentRepository;
    private final ExposureRepository exposureRepository;
    private final LtiContextRepository ltiContextRepository;
    private final LtiUserRepository ltiUserRepository;
    private final ParticipantRepository participantRepository;
    private final PlatformDeploymentRepository platformDeploymentRepository;
    private final AssignmentService assignmentService;
    private final ApiJwtService apiJwtService;
    private final LmsAssignmentSyncService lmsAssignmentSyncService;
    private final ExperimentCopyCandidateService experimentCopyCandidateService;
    private final ConditionService conditionService;
    private final ExposureService exposureService;
    private final FeatureService featureService;
    private final FileStorageService fileStorageService;
    private final LmsAssignmentDeletionAsyncService lmsAssignmentDeletionAsyncService;
    private final ParticipantAsyncService participantAsyncService;
    private final ParticipantService participantService;

    @PersistenceContext private EntityManager entityManager;

    @Value("${app.participant.batch.size:500}")
    private int batchSize;

    @Override
    public List<ExperimentDto> getExperiments(SecuredInfo securedInfo, boolean syncWithLms) throws ConnectionException, TerracottaConnectorException {
        List<Experiment> experiments = experimentRepository.findByPlatformDeployment_KeyIdAndLtiContextEntity_ContextId(securedInfo.getPlatformDeploymentId(), securedInfo.getContextId());
        List<ExperimentDto> experimentDtoList = new ArrayList<>();

        for (Experiment experiment : experiments) {
            experimentDtoList.add(toDto(experiment, false, false, false, securedInfo));
        }

        // sync data with LMS, if configured
        if (syncWithLms) {
            try {
                // deferred while copied experiments are still being recreated in this context -
                // see NoticeController's identical guard (a copied assignment's URL still carries
                // the source course's old IDs until recreation re-points it, so this would mark
                // it obsolete)
                if (!experimentCopyCandidateService.hasUnfinishedForContext(securedInfo.getContextId())) {
                    if (experiments.isEmpty() && apiJwtService.isInstructorOrHigher(securedInfo)) {
                        // an instructor in a course with no experiments yet may be in a course
                        // copy no notice reported: check now, so a recreation it starts already
                        // shows in the copy status the page asks for next
                        lmsAssignmentSyncService.sync(securedInfo);
                    } else {
                        lmsAssignmentSyncService.syncInBackground(securedInfo);
                    }
                }

                if (CollectionUtils.isNotEmpty(experiments)) {
                    participantAsyncService.updateParticipantData(securedInfo);
                }
            } catch (ApiException | DataServiceException | ConnectionException | IOException | TerracottaConnectorException e) {
                log.error("Error syncing data with LMS. Context ID: '{}'", securedInfo.getContextId(), e);
            }
        }

        return experimentDtoList;
    }

    @Override
    public Experiment getExperiment(long experimentId) {
        return experimentRepository.findByExperimentId(experimentId);
    }

    @Override
    public Experiment getExperimentByUuid(UUID uuid) throws ExperimentNotMatchingException {
        return Optional.ofNullable(experimentRepository.findByUuid(uuid))
            .orElseThrow(() -> new ExperimentNotMatchingException(TextConstants.EXPERIMENT_NOT_MATCHING));
    }

    @Override
    public long getExperimentIdByUuid(UUID uuid) throws ExperimentNotMatchingException {
        return experimentRepository.findIdByUuid(uuid)
            .orElseThrow(() -> new ExperimentNotMatchingException(TextConstants.EXPERIMENT_NOT_MATCHING));
    }

    @Override
    public ExperimentDto postExperiment(ExperimentDto experimentDto, SecuredInfo securedInfo) throws DataServiceException, TitleValidationException {
        validateTitle(experimentDto.getTitle(), securedInfo.getContextId());

        Experiment experiment;
        experimentDto = fillContextInfo(experimentDto, securedInfo);

        try {
            experiment = fromDto(experimentDto);
        } catch (DataServiceException e) {
            throw new DataServiceException("Error 105: Unable to create the experiment:" + e.getMessage(), e);
        }

        experiment = save(experiment);

        try {
            participantAsyncService.updateParticipantData(securedInfo);
        } catch (ApiException | DataServiceException | ConnectionException | IOException | TerracottaConnectorException e) {
            log.error("Error syncing data with LMS. Experiment ID: '{}'", experiment.getExperimentId(), e);
        }

        return toDto(experiment, false, false, false, securedInfo);
    }

    @Override
    public void updateExperiment(long experimentId, long contextId, ExperimentDto experimentDto, SecuredInfo securedInfo) throws TitleValidationException, WrongValueException, ParticipantNotUpdatedException, ExperimentNotMatchingException, IOException, NumberFormatException, TerracottaConnectorException {
        Experiment experimentToChange = getExperiment(experimentId);

        if (StringUtils.isAllBlank(experimentDto.getTitle(), experimentToChange.getTitle())) {
            throw new TitleValidationException(
                "Error 100: Please give the experiment a title.",
                String.format("Error 100: No title was given for experiment ID: [%s]", experimentId)
            );
        }

        if (StringUtils.isNotBlank(experimentDto.getTitle())) {
            if (experimentDto.getTitle().length() > 255) {
                throw new TitleValidationException("Error 101: Experiment title must be 255 characters or less.");
            }

            if (titleAlreadyExists(experimentDto.getTitle(), contextId, experimentId)) {
                throw new TitleValidationException("Error 102: Unable to create the experiment. An experiment with title \"" + experimentDto.getTitle() + "\" already exists in this course.");
            }
        }

        experimentToChange.setTitle(experimentDto.getTitle());
        experimentToChange.setDescription(experimentDto.getDescription());

        if (experimentToChange.isStarted() && !experimentDto.getExposureType().equals(experimentToChange.getExposureType().name())) {
            throw new WrongValueException("Error 110: The experiment has started. The Exposure Type can't be changed");
        }

        if (experimentToChange.isStarted() && !experimentDto.getDistributionType().equals(experimentToChange.getDistributionType().name())) {
            throw new WrongValueException("Error 110: The experiment has started. The Distribution Type can't be changed");
        }

        if (experimentToChange.isStarted()
                && !experimentDto.getParticipationType().equals(experimentToChange.getParticipationType().name())
                && experimentToChange.getParticipationType().equals(ParticipationTypes.CONSENT)) {
            throw new WrongValueException("Error 110: The experiment has started. The Participation Type can't be changed from 'Consent' to " + experimentDto.getParticipationType());
        }

        // students who have already done an assignment can't consent any more, and their data would be lost
        if (experimentToChange.isStarted()
                && ParticipationTypes.CONSENT.name().equals(experimentDto.getParticipationType())
                && !ParticipationTypes.CONSENT.equals(experimentToChange.getParticipationType())) {
            throw new WrongValueException("Error 110: The experiment has started. The Participation Type can't be changed to 'Consent'");
        }

        if (!experimentToChange.canSetExposureType()) {
            // cannot change exposure type after initial creation
            if (experimentToChange.getExposureType() != EnumUtils.getEnum(ExposureTypes.class, experimentDto.getExposureType())) {
                throw new WrongValueException("Error 110: The experiment has an existing exposure type. The Exposure Type can't be changed.");
            }
        }

        if (experimentDto.getExposureType() != null) {
            if (!EnumUtils.isValidEnum(ExposureTypes.class, experimentDto.getExposureType())) {
                throw new WrongValueException("Error 134: " + experimentDto.getExposureType() + " is not a valid Exposure value");
            }

            experimentToChange.setExposureType(EnumUtils.getEnum(ExposureTypes.class, experimentDto.getExposureType()));
        }

        if (experimentDto.getDistributionType() != null) {
            if (!EnumUtils.isValidEnum(DistributionTypes.class, experimentDto.getDistributionType())) {
                throw new WrongValueException("Error 134: " + experimentDto.getDistributionType() + " is not a valid Distribution value");
            }

            experimentToChange.setDistributionType(EnumUtils.getEnum(DistributionTypes.class, experimentDto.getDistributionType()));
        }

        if (experimentDto.getShowConsentToPending() != null) {
            experimentToChange.setShowConsentToPending(experimentDto.getShowConsentToPending());
        }

        if (experimentDto.getParticipationType() != null) {
            if (!EnumUtils.isValidEnum(ParticipationTypes.class, experimentDto.getParticipationType())) {
                throw new WrongValueException("Error 134: " + experimentDto.getParticipationType() + " is not a valid Participation value");
            }

            if (!experimentToChange.getParticipationType().name().equals(experimentDto.getParticipationType())) {
                if (ParticipationTypes.CONSENT.equals(experimentToChange.getParticipationType())) {
                    try {
                        fileStorageService.deleteConsentAssignment(experimentId, securedInfo);

                        if (experimentToChange.getConsentDocument()!=null) {
                            consentDocumentRepository.delete(experimentToChange.getConsentDocument());
                            experimentToChange.setConsentDocument(null);
                        }
                    } catch (ApiException | AssignmentNotEditedException e) {
                        log.warn("Consent from experiment {} was not deleted", experimentId);
                    }
                }

                changeParticipantionType(experimentDto.getParticipationType(), experimentId);
                experimentToChange.setParticipationType(EnumUtils.getEnum(ParticipationTypes.class, experimentDto.getParticipationType()));
            }
        }

        experimentToChange.setClosed(experimentDto.getClosed());
        experimentToChange.setStarted(experimentDto.getStarted());
        save(experimentToChange);
    }

    private void changeParticipantionType(String toPT, Long experimentId) throws ParticipantNotUpdatedException, ExperimentNotMatchingException, TerracottaConnectorException {
        // consent mapping must match buildAndSaveParticipant/resetParticipantConsentIfExperimentNotStarted:
        // MANUAL has no consent process (null), CONSENT starts unanswered (false), AUTO is pre-consented (true)
        switch (EnumUtils.getEnum(ParticipationTypes.class, toPT)) {
            case MANUAL:
            case NOSET:
                participantService.setAllToNull(experimentId);
                break;
            case AUTO:
                participantService.setAllToTrue(experimentId);
                break;
            case CONSENT:
                participantService.setAllToFalse(experimentId);
                break;
            default:
                break;
        }
    }

    @Override
    public ExperimentDto toDto(Experiment experiment, boolean conditions, boolean exposures, boolean participants, SecuredInfo securedInfo) {
        ExperimentDto experimentDto = new ExperimentDto();
        experimentDto.setExperimentId(experiment.getUuid());
        experimentDto.setTitle(experiment.getTitle());
        experimentDto.setDescription(experiment.getDescription());
        experimentDto.setExposureType(experiment.getExposureType().name());
        experimentDto.setParticipationType(experiment.getParticipationType().name());
        experimentDto.setDistributionType(experiment.getDistributionType().name());
        experimentDto.setShowConsentToPending(experiment.isShowConsentToPending());
        experimentDto.setStarted(experiment.getStarted());
        experimentDto.setClosed(experiment.getClosed());
        experimentDto.setCreatedAt(experiment.getCreatedAt());
        experimentDto.setUpdatedAt(experiment.getUpdatedAt());
        experimentDto.setCreatedBy(experiment.getCreatedBy().getUserId());
        experimentDto.setCreatedByEmail(experiment.getCreatedBy().getEmail());
        experimentDto.setFeatures(featureService.toDto(experiment.getPlatformDeployment().getFeatures()));
        List<ConditionDto> conditionDtoList = new ArrayList<>();

        if (conditions) {
            List<Condition> conditionList = conditionRepository.findByExperiment_ExperimentIdOrderByConditionIdAsc(experiment.getExperimentId());

            conditionDtoList = conditionList.stream()
                .map(condition -> conditionService.toDto(condition))
                .toList();
        }

        experimentDto.setConditions(conditionDtoList);

        List<ExposureDto> exposureDtoList = new ArrayList<>();

        if (exposures) {
            List<Exposure> exposureList = exposureRepository.findByExperiment_ExperimentId(experiment.getExperimentId());

            exposureDtoList = exposureList.stream()
                .map(exposure -> exposureService.toDto(exposure))
                .toList();
        }

        experimentDto.setExposures(exposureDtoList);

        if (participants) {
            List<Long> publishedExperimentAssignmentIds = participantService.calculatedPublishedAssignmentIds(experiment.getExperimentId(), securedInfo, experiment.getCreatedBy());

            experimentDto.setParticipants(
                CollectionUtils.emptyIfNull(participantRepository.findByExperiment_ExperimentId(experiment.getExperimentId())).stream()
                    .filter(participant -> !participant.isTestStudent())
                    .map(participant -> participantService.toDto(participant, publishedExperimentAssignmentIds, securedInfo))
                    .toList()
            );
        } else {
            experimentDto.setParticipants(Collections.emptyList());
        }

        int countAnswered = 0;
        int countAccepted = 0;
        int countRejected = 0;

        int page = 0;
        PageRequest pageRequest = PageRequest.of(page, batchSize);
        List<Participant> participantsList = participantRepository.findByExperiment_ExperimentId(experiment.getExperimentId(), pageRequest).stream()
            .filter(participant -> !participant.getLtiUserEntity().isTestStudent())
            .toList();
        int participantCount = participantsList.size();

        while (CollectionUtils.isNotEmpty(participantsList)) {
            for (Participant participant : participantsList) {
                if (participant.getDateGiven() != null || participant.getDateRevoked() != null) {
                    countAnswered++;

                    if (BooleanUtils.isTrue(participant.getConsent())) {
                        countAccepted++;
                    } else {
                        countRejected++;
                    }
                }
            }

            page++;
            pageRequest = PageRequest.of(page, batchSize);
            participantsList = participantRepository.findByExperiment_ExperimentId(experiment.getExperimentId(), pageRequest).stream()
                .filter(participant -> !participant.getLtiUserEntity().isTestStudent())
                .toList();
            participantCount += participantsList.size();
        }

        experimentDto.setPotentialParticipants(participantCount);
        experimentDto.setAcceptedParticipants(countAccepted);
        experimentDto.setRejectedParticipants(countRejected);

        ConsentDocument consentDocument = experiment.getConsentDocument();

        if (consentDocument != null) {
            ConsentDto consentDto = new ConsentDto();
            consentDto.setConsentDocumentId(consentDocument.getUuid());
            consentDto.setFilePointer(consentDocument.getFilePointer());
            consentDto.setTitle(consentDocument.getTitle());
            consentDto.setFileName(consentDocument.getFileName());
            consentDto.setHtml(fileStorageService.parseHTMLFiles(consentDocument.getHtml(), experiment.getPlatformDeployment().getLocalUrl()));
            // not participantsList.size() - the pagination while loop above only exits once
            // participantsList holds the empty terminating page, so its size here is always 0.
            // participantCount is the correct running total across every page (already used
            // for experimentDto.setPotentialParticipants above).
            consentDto.setExpectedConsent(participantCount);
            consentDto.setAnsweredConsentCount(countAnswered);
            experimentDto.setConsent(consentDto);
        }

        return experimentDto;
    }

    @Override
    public Experiment fromDto(ExperimentDto experimentDto) throws DataServiceException {
        // experimentDto.getExperimentId() (now a uuid) is intentionally not set on a new
        // Experiment here - the controller already rejects a create request that carries one
        // (IdInPostException), and the real numeric id/uuid are both IDENTITY/@PrePersist
        // generated at insert time regardless.
        Experiment experiment = new Experiment();
        Optional<LtiContextEntity> ltiContextEntity = ltiContextRepository.findById(experimentDto.getContextId());

        if (ltiContextEntity.isEmpty()) {
            throw new DataServiceException("The course defined in the experiment dto does not exist");
        }

        experiment.setLtiContextEntity(ltiContextEntity.get());
        Optional<PlatformDeployment> platformDeployment = platformDeploymentRepository.findById(experimentDto.getPlatformDeploymentId());

        if (platformDeployment.isEmpty()) {
            throw new DataServiceException("The platform deployment defined in the experiment dto does not exist");
        }

        experiment.setPlatformDeployment(platformDeployment.get());
        experiment.setTitle(experimentDto.getTitle());
        experiment.setDescription(experimentDto.getDescription());
        experiment.setExposureType(EnumUtils.getEnum(ExposureTypes.class, experimentDto.getExposureType(), ExposureTypes.NOSET));
        experiment.setParticipationType(EnumUtils.getEnum(ParticipationTypes.class, experimentDto.getParticipationType(), ParticipationTypes.NOSET));
        experiment.setDistributionType(EnumUtils.getEnum(DistributionTypes.class, experimentDto.getDistributionType(), DistributionTypes.NOSET));
        experiment.setShowConsentToPending(Boolean.TRUE.equals(experimentDto.getShowConsentToPending()));
        experiment.setStarted(experimentDto.getStarted());
        experiment.setClosed(experimentDto.getClosed());
        LtiUserEntity user = ltiUserRepository.findFirstByUserIdAndPlatformDeployment_KeyId(experimentDto.getCreatedBy(),platformDeployment.get().getKeyId());

        if (user == null) {
            throw new DataServiceException("The user specified to create the experiment does not exist or does not belong to this course");
        }

        experiment.setCreatedBy(user);

        return experiment;
    }

    private Experiment save(Experiment experiment) {
        return experimentRepository.save(experiment);
    }

    @Override
    public void deleteById(Long id, SecuredInfo securedInfo) throws EmptyResultDataAccessException, IOException, TerracottaConnectorException {
        // read what the LMS deletes need before the rows are gone; they run in the background
        // afterwards, so the instructor doesn't wait on the LMS for each assignment, and nothing is
        // deleted in the LMS if deleting the experiment fails
        List<LmsAssignmentDeletion> lmsDeletions = new ArrayList<>(assignmentService.lmsDeletionsForExperiment(id, securedInfo));
        consentLmsDeletion(id, securedInfo).ifPresent(lmsDeletions::add);

        fileStorageService.deleteConsentDocument(id);
        experimentRepository.deleteByExperimentId(id);

        lmsAssignmentDeletionAsyncService.deleteLater(lmsDeletions);
    }

    private Optional<LmsAssignmentDeletion> consentLmsDeletion(Long experimentId, SecuredInfo securedInfo) {
        Experiment experiment = experimentRepository.findByExperimentId(experimentId);
        ConsentDocument consentDocument = experiment != null ? experiment.getConsentDocument() : null;

        if (consentDocument == null || StringUtils.isBlank(consentDocument.getLmsAssignmentId())) {
            return Optional.empty();
        }

        LtiUserEntity instructorUser = ltiUserRepository.findFirstByUserKeyAndPlatformDeployment_KeyId(securedInfo.getUserId(), securedInfo.getPlatformDeploymentId());

        if (instructorUser == null) {
            return Optional.empty();
        }

        return Optional.of(new LmsAssignmentDeletion(
            instructorUser.getUserId(),
            securedInfo.getLmsCourseId(),
            consentDocument.getLmsAssignmentId(),
            consentDocument.getTitle(),
            consentDocument.getMetadata()
        ));
    }

    @Override
    public ExperimentDto fillContextInfo(ExperimentDto experimentDto, SecuredInfo securedInfo) {
        //Doing this ALWAYS for security reasons. In this way we will never edit or create experiments on other context
        //than the one in the token.
        experimentDto.setContextId(securedInfo.getContextId());
        experimentDto.setPlatformDeploymentId(securedInfo.getPlatformDeploymentId());
        LtiUserEntity user = ltiUserRepository.findFirstByUserKeyAndPlatformDeployment_KeyId(securedInfo.getUserId(), securedInfo.getPlatformDeploymentId());

        if (user != null) {
            experimentDto.setCreatedBy(user.getUserId());
        }

        return experimentDto;
    }

    @Override
    public ExperimentDto getEmptyExperiment(SecuredInfo securedInfo, ExperimentDto experimentDto) {
        if (StringUtils.isNotBlank(experimentDto.getTitle())) {
            return null;
        }

        List<Experiment> experimentList = experimentRepository.findByPlatformDeployment_KeyIdAndLtiContextEntity_ContextIdAndCreatedBy_UserKey(securedInfo.getPlatformDeploymentId(), securedInfo.getContextId(), securedInfo.getUserId());

        for (Experiment experiment : experimentList) {
            if (StringUtils.isBlank(experiment.getTitle())) {
                return toDto(experiment, false, false, false, securedInfo);
            }
        }

        return null;
    }

    private boolean titleAlreadyExists(String title, Long contextId, Long experimentId) {
        return experimentRepository.existsByTitleAndLtiContextEntity_ContextIdAndExperimentIdIsNot(title, contextId, experimentId);
    }

    @Override
    public void copyDto(ExperimentDto existingEmpty, ExperimentDto experimentDto) {
        existingEmpty.setDescription(experimentDto.getDescription());
        existingEmpty.setDistributionType(experimentDto.getDistributionType());
        existingEmpty.setParticipationType(experimentDto.getParticipationType());
        existingEmpty.setExposureType(experimentDto.getExposureType());
        existingEmpty.setTitle(experimentDto.getTitle());
        existingEmpty.setStarted(experimentDto.getStarted());
    }

    @Override
    public HttpHeaders buildHeaders(UriComponentsBuilder ucBuilder, UUID experimentId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(ucBuilder.path("/api/experiment/{id}").buildAndExpand(experimentId).toUri());

        return headers;
    }

    @Override
    public void validateTitle(String title, long contextId) throws TitleValidationException {
        if (StringUtils.isNotBlank(title)) {
            if (title.length() > 255) {
                throw new TitleValidationException("Error 101: Experiment title must be 255 characters or less.");
            }

            if (titleAlreadyExists(title, contextId, 0L)) {
                throw new TitleValidationException("Error 102: Unable to create the experiment. An experiment with title \"" + title + "\" already exists in this course.");
            }
        }
    }

}
