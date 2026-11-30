package edu.iu.terracotta.controller.app;

import edu.iu.terracotta.security.app.roles.InstructorOrHigher;
import edu.iu.terracotta.security.app.roles.LearnerOrHigher;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.exceptions.ApiException;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiJwtService;
import edu.iu.terracotta.dao.exceptions.ExperimentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ExposureNotMatchingException;
import edu.iu.terracotta.dao.exceptions.OutcomeNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ParticipantNotUpdatedException;
import edu.iu.terracotta.dao.model.dto.OutcomeDto;
import edu.iu.terracotta.dao.model.dto.OutcomePotentialDto;
import edu.iu.terracotta.exceptions.BadTokenException;
import edu.iu.terracotta.exceptions.DataServiceException;
import edu.iu.terracotta.exceptions.IdInPostException;
import edu.iu.terracotta.exceptions.TitleValidationException;
import edu.iu.terracotta.service.app.ExperimentService;
import edu.iu.terracotta.service.app.ExposureService;
import edu.iu.terracotta.service.app.OutcomeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.UUID;
import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
@RequestMapping(value = OutcomeController.REQUEST_ROOT, produces = MediaType.APPLICATION_JSON_VALUE)
public class OutcomeController {

    public static final String REQUEST_ROOT = "api/experiments/{experimentId}";

    private final ApiJwtService apijwtService;
    private final ExperimentService experimentService;
    private final ExposureService exposureService;
    private final OutcomeService outcomeService;

    @GetMapping("/exposures/{exposureId}/outcomes")
    @LearnerOrHigher
    public ResponseEntity<List<OutcomeDto>> allOutcomesByExposure(@PathVariable("experimentId") UUID experimentUuid,
                                                                  @PathVariable("exposureId") UUID exposureUuid,
                                                                  HttpServletRequest req)
            throws ExperimentNotMatchingException, ExposureNotMatchingException, BadTokenException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);

        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);

        List<OutcomeDto> outcomeList = outcomeService.getOutcomesForExposure(exposureId);

        if (outcomeList.isEmpty()) {
            return new ResponseEntity<>(HttpStatus.NO_CONTENT);
        }

        return new ResponseEntity<>(outcomeList, HttpStatus.OK);
    }

    @GetMapping("/exposures/{exposureId}/outcomes/{outcomeId}")
    @LearnerOrHigher
    public ResponseEntity<OutcomeDto> getOutcome(@PathVariable("experimentId") UUID experimentUuid,
                                                 @PathVariable("exposureId") UUID exposureUuid,
                                                 @PathVariable("outcomeId") UUID outcomeUuid,
                                                 @RequestParam(name = "outcome_scores", defaultValue = "false") boolean outcomeScores,
                                                 @RequestParam(name = "update_scores", defaultValue = "true") boolean updateScores,
                                                 HttpServletRequest req)
            throws ExperimentNotMatchingException, ExposureNotMatchingException, OutcomeNotMatchingException, BadTokenException, ApiException, ParticipantNotUpdatedException, IOException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long outcomeId = outcomeService.getOutcomeIdByUuid(outcomeUuid);

        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.outcomeAllowed(securedInfo, experimentId, exposureId, outcomeId);

        if (updateScores) {
            outcomeService.updateOutcomeGrades(outcomeId, securedInfo, true);
        }

        OutcomeDto outcomeDto = outcomeService.toDto(outcomeService.getOutcome(outcomeId), outcomeScores);

        return new ResponseEntity<>(outcomeDto, HttpStatus.OK);
    }

    @PostMapping("/exposures/{exposureId}/outcomes")
    @InstructorOrHigher
    public ResponseEntity<OutcomeDto> postOutcome(@PathVariable("experimentId") UUID experimentUuid,
                                                  @PathVariable("exposureId") UUID exposureUuid,
                                                  @RequestBody OutcomeDto outcomeDto,
                                                  UriComponentsBuilder ucBuilder,
                                                  HttpServletRequest req)
            throws ExperimentNotMatchingException, ExposureNotMatchingException, BadTokenException, TitleValidationException, IdInPostException, DataServiceException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);

        OutcomeDto returnedDto = outcomeService.postOutcome(outcomeDto, exposureId);
        log.debug("Created outcome ID: [{}] for exposure ID: [{}]", returnedDto.getOutcomeId(), exposureUuid);
        HttpHeaders headers = outcomeService.buildHeaders(ucBuilder, experimentUuid, exposureUuid, returnedDto.getOutcomeId());

        return new ResponseEntity<>(returnedDto, headers, HttpStatus.CREATED);
    }

    @PutMapping("/exposures/{exposureId}/outcomes/{outcomeId}")
    @InstructorOrHigher
    public ResponseEntity<Void> updateOutcome(@PathVariable("experimentId") UUID experimentUuid,
                                              @PathVariable("exposureId") UUID exposureUuid,
                                              @PathVariable("outcomeId") UUID outcomeUuid,
                                              @RequestBody OutcomeDto outcomeDto,
                                              HttpServletRequest req)
            throws ExperimentNotMatchingException, ExposureNotMatchingException, OutcomeNotMatchingException, BadTokenException, TitleValidationException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long outcomeId = outcomeService.getOutcomeIdByUuid(outcomeUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.outcomeAllowed(securedInfo, experimentId, exposureId, outcomeId);

            outcomeService.updateOutcome(outcomeId, outcomeDto);
            log.debug("Updated outcome ID: [{}]", outcomeUuid);

            return new ResponseEntity<>(HttpStatus.OK);
    }

    @DeleteMapping("/exposures/{exposureId}/outcomes/{outcomeId}")
    @InstructorOrHigher
    public ResponseEntity<Void> deleteOutcome(@PathVariable("experimentId") UUID experimentUuid,
                                              @PathVariable("exposureId") UUID exposureUuid,
                                              @PathVariable("outcomeId") UUID outcomeUuid,
                                              HttpServletRequest req)
            throws ExperimentNotMatchingException, ExposureNotMatchingException, OutcomeNotMatchingException, BadTokenException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long outcomeId = outcomeService.getOutcomeIdByUuid(outcomeUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.outcomeAllowed(securedInfo, experimentId, exposureId, outcomeId);

        try {
            outcomeService.deleteById(outcomeId);
            return new ResponseEntity<>(HttpStatus.OK);
        } catch (EmptyResultDataAccessException ex) {
            log.warn(ex.getMessage());
            return new ResponseEntity<>(HttpStatus.NOT_FOUND);
        }
    }

    @GetMapping("/outcome_potentials")
    @InstructorOrHigher
    public ResponseEntity<List<OutcomePotentialDto>> outcomePotentials(@PathVariable("experimentId") UUID experimentUuid, HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, DataServiceException, ApiException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);

        List<OutcomePotentialDto> potentialDtoList = outcomeService.potentialOutcomes(experimentId, securedInfo);

        return new ResponseEntity<>(potentialDtoList, HttpStatus.OK);
    }

    @GetMapping("/outcomes")
    @InstructorOrHigher
    public ResponseEntity<List<OutcomeDto>> getOutcomesForExperiment(@PathVariable("experimentId") UUID experimentUuid, HttpServletRequest req)
            throws ExperimentNotMatchingException, OutcomeNotMatchingException, BadTokenException, ApiException, ParticipantNotUpdatedException, IOException, NumberFormatException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);

        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);

        List<OutcomeDto> outcomeDtos = outcomeService.getAllByExperiment(experimentId);

        return new ResponseEntity<>(outcomeDtos, HttpStatus.OK);
    }

    // gradebook outcomes whose LMS assignment no longer exists (deleted, or from another course)
    @GetMapping("/outcomes/missing_lms")
    @InstructorOrHigher
    public ResponseEntity<List<OutcomeDto>> getOutcomesMissingFromLms(@PathVariable("experimentId") UUID experimentUuid, HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, DataServiceException, ApiException, TerracottaConnectorException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);

        return new ResponseEntity<>(outcomeService.getOutcomesMissingFromLms(experimentId, securedInfo), HttpStatus.OK);
    }

}
