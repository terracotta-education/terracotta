package edu.iu.terracotta.service.app.impl;

import edu.iu.terracotta.dao.entity.Condition;
import edu.iu.terracotta.dao.entity.Experiment;
import edu.iu.terracotta.dao.entity.Exposure;
import edu.iu.terracotta.dao.entity.Group;
import edu.iu.terracotta.dao.exceptions.ExposureNotMatchingException;
import edu.iu.terracotta.dao.model.dto.ExposureDto;
import edu.iu.terracotta.dao.model.dto.GroupConditionDto;
import edu.iu.terracotta.dao.model.enums.ExposureTypes;
import edu.iu.terracotta.dao.repository.ExperimentRepository;
import edu.iu.terracotta.dao.repository.ExposureGroupConditionRepository;
import edu.iu.terracotta.dao.repository.ExposureRepository;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.exceptions.ExperimentStartedException;
import edu.iu.terracotta.exceptions.IdInPostException;
import edu.iu.terracotta.exceptions.TitleValidationException;
import edu.iu.terracotta.service.app.ExposureService;
import edu.iu.terracotta.utils.TextConstants;
import lombok.RequiredArgsConstructor;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@SuppressWarnings({"PMD.LambdaCanBeMethodReference"})
public class ExposureServiceImpl implements ExposureService {

    private final ExperimentRepository experimentRepository;
    private final ExposureGroupConditionRepository exposureGroupConditionRepository;
    private final ExposureRepository exposureRepository;

    @Override
    public List<ExposureDto> getExposures(Long experimentId) {
        return CollectionUtils.emptyIfNull(exposureRepository.findByExperiment_ExperimentId(experimentId))
            .stream()
            .map(exposure -> toDto(exposure))
            .toList();
    }

    @Override
    public ExposureDto postExposure(ExposureDto exposureDto, long experimentId) throws IdInPostException, DataServiceException, TitleValidationException{
        if (exposureDto.getExposureId() != null) {
            throw new IdInPostException(TextConstants.ID_IN_POST_ERROR);
        }

        validateTitle(exposureDto.getTitle());
        exposureDto.setExperimentId(experimentRepository.findUuidByExperimentId(experimentId).orElse(null));
        Exposure exposure;

        try {
            exposure = fromDto(exposureDto);
        } catch (DataServiceException e) {
            throw new DataServiceException("Error 105: Unable to create exposure:" + e.getMessage(), e);
        }

        return toDto(save(exposure));
    }

    @Override
    public ExposureDto toDto(Exposure exposure) {
        ExposureDto exposureDto = new ExposureDto();
        exposureDto.setExposureId(exposure.getUuid());
        exposureDto.setExperimentId(exposure.getExperiment().getUuid());
        exposureDto.setTitle(exposure.getTitle());

        exposureDto.setGroupConditionList(
            CollectionUtils.emptyIfNull(exposureGroupConditionRepository.findByExposure_ExposureId(exposure.getExposureId())).stream()
                .map(exposureGroupCondition -> {
                    Group group = exposureGroupCondition.getGroup();
                    Condition condition = exposureGroupCondition.getCondition();
                    GroupConditionDto groupConditionDto = new GroupConditionDto();
                    groupConditionDto.setConditionId(condition.getUuid());
                    groupConditionDto.setConditionName(condition.getName());
                    groupConditionDto.setGroupId(group.getUuid());
                    groupConditionDto.setGroupName(group.getName());

                    return groupConditionDto;
                })
                .toList()
        );

        return exposureDto;
    }

    @Override
    public Exposure fromDto(ExposureDto exposureDto) throws DataServiceException {
        Exposure exposure = new Exposure();
        Experiment experiment = exposureDto.getExperimentId() != null ? experimentRepository.findByUuid(exposureDto.getExperimentId()) : null;

        if (experiment == null) {
            throw new DataServiceException("The experiment for the exposure does not exist");
        }

        exposure.setExperiment(experiment);
        exposure.setTitle(exposureDto.getTitle());

        return exposure;
    }

    @Override
    // READ_COMMITTED: after waiting on the experiment lock below, the second of two overlapping
    // requests must see what the first committed. Under REPEATABLE READ its reads would still come
    // from the snapshot taken at its first read, before the wait
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createExposures(Long experimentId) throws DataServiceException, ExperimentStartedException {
        // two calls at once (a double click on the design step) would both find no exposure sets and
        // both create them. The second now waits here for the first to commit, then finds them
        experimentRepository.lockByExperimentId(experimentId);
        Optional<Experiment> experiment = experimentRepository.findById(experimentId);

        if (experiment.isEmpty()) {
            throw new DataServiceException("The experiment for the exposure does not exist");
        }

        int exposuresToCreate = 1;

        if (ExposureTypes.WITHIN.equals(experiment.get().getExposureType())) {
            exposuresToCreate = experiment.get().getConditions().size();
        }

        List<Exposure> exposures = experiment.get().getExposures();

        if (CollectionUtils.isNotEmpty(exposures)) {
            if (exposures.size() == exposuresToCreate) {
                return;
            }

            if (experiment.get().isStarted()) {
                throw new ExperimentStartedException("Error 110: The experiment has already started. We can't modify it");
            }

            // delete the existing exposures. That means delete the exposureGroupConditions too.
            exposureGroupConditionRepository.deleteByExposure_Experiment_ExperimentId(experimentId);
            exposureRepository.deleteByExperiment_ExperimentId(experimentId);
        }

        for (int order = 1; order <= exposuresToCreate; order++) {
            Exposure exposure = new Exposure();
            exposure.setExperiment(experiment.get());
            exposure.setTitle("Exposure " + order);
            save(exposure);
        }
    }

    private Exposure save(Exposure exposure) {
        return exposureRepository.save(exposure);
    }

    @Override
    public Exposure getExposure(Long id) {
        return exposureRepository.findByExposureId(id);
    }

    @Override
    public Exposure getExposureByUuid(UUID uuid) throws ExposureNotMatchingException {
        return Optional.ofNullable(exposureRepository.findByUuid(uuid))
            .orElseThrow(() -> new ExposureNotMatchingException(TextConstants.EXPOSURE_NOT_MATCHING));
    }

    @Override
    public long getExposureIdByUuid(UUID uuid) throws ExposureNotMatchingException {
        return exposureRepository.findIdByUuid(uuid)
            .orElseThrow(() -> new ExposureNotMatchingException(TextConstants.EXPOSURE_NOT_MATCHING));
    }

    @Override
    public void updateExposure(Long exposureId, ExposureDto exposureDto) throws TitleValidationException {
        Exposure exposure = exposureRepository.findByExposureId(exposureId);

        if (StringUtils.isAllBlank(exposureDto.getTitle(), exposure.getTitle())) {
            throw new TitleValidationException("Error 100: Please give the exposure a title.");
        }

        if (StringUtils.isNotBlank(exposureDto.getTitle()) && exposureDto.getTitle().length() > 255) {
            throw new TitleValidationException("Error 101: Title must be 255 characters or less.");
        }

        exposure.setTitle(exposureDto.getTitle());
        exposureRepository.saveAndFlush(exposure);
    }

    @Override
    public void deleteById(Long id) throws EmptyResultDataAccessException {
        exposureRepository.deleteByExposureId(id);
    }

    @Override
    public void validateTitle(String title) throws TitleValidationException{
        if (StringUtils.isNotBlank(title) && title.length() > 255) {
            throw new TitleValidationException("Title must be 255 characters or less.");
        }
    }

    @Override
    public HttpHeaders buildHeaders(UriComponentsBuilder ucBuilder, UUID experimentId, UUID exposureId) {
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(ucBuilder.path("/api/experiments/{experimentId}/exposures/{id}").buildAndExpand(experimentId, exposureId).toUri());

        return headers;
    }

}
