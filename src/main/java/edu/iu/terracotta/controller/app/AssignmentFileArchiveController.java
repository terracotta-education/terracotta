package edu.iu.terracotta.controller.app;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import edu.iu.terracotta.security.app.roles.InstructorOrHigher;
import edu.iu.terracotta.connectors.generic.dao.model.SecuredInfo;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiJwtService;
import edu.iu.terracotta.dao.entity.Assignment;
import edu.iu.terracotta.dao.exceptions.AssessmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.AssignmentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ExperimentNotMatchingException;
import edu.iu.terracotta.dao.exceptions.ExposureNotMatchingException;
import edu.iu.terracotta.dao.model.dto.AssignmentFileArchiveDto;
import edu.iu.terracotta.exceptions.AssignmentFileArchiveNotFoundException;
import edu.iu.terracotta.exceptions.BadTokenException;
import edu.iu.terracotta.service.app.ExperimentService;
import edu.iu.terracotta.service.app.ExposureService;
import edu.iu.terracotta.service.app.AssignmentFileArchiveService;
import edu.iu.terracotta.service.app.AssignmentService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequiredArgsConstructor
@SuppressWarnings({"PMD.GuardLogStatement"})
@RequestMapping(value = AssignmentFileArchiveController.REQUEST_ROOT, produces = MediaType.APPLICATION_JSON_VALUE)
public class AssignmentFileArchiveController {

    public static final String REQUEST_ROOT = "api/experiments/{experimentId}/exposures/{exposureId}/assignments/{assignmentId}/files";

    private final ApiJwtService apijwtService;
    private final ExperimentService experimentService;
    private final ExposureService exposureService;
    private final AssignmentFileArchiveService assignmentFileArchiveService;
    private final AssignmentService assignmentService;

    @GetMapping
    @InstructorOrHigher
    public ResponseEntity<AssignmentFileArchiveDto> files(@PathVariable("experimentId") UUID experimentUuid,
                                                       @PathVariable("exposureId") UUID exposureUuid,
                                                       @PathVariable("assignmentId") UUID assignmentUuid,
                                                       HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, AssignmentNotMatchingException, AssessmentNotMatchingException, NumberFormatException,
                TerracottaConnectorException, IOException, ExposureNotMatchingException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long assignmentId = assignmentService.getAssignmentIdByUuid(assignmentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);
        Assignment assignment = apijwtService.assignmentAllowed(securedInfo, experimentId, exposureId, assignmentId);

        return new ResponseEntity<>(assignmentFileArchiveService.process(assignment, securedInfo), HttpStatus.ACCEPTED);
    }

    @GetMapping("/poll")
    @InstructorOrHigher
    public ResponseEntity<AssignmentFileArchiveDto> poll(@PathVariable("experimentId") UUID experimentUuid,
                                                       @PathVariable("exposureId") UUID exposureUuid,
                                                       @PathVariable("assignmentId") UUID assignmentUuid,
                                                       @RequestParam(defaultValue = "false") boolean createNewOnOutdated,
                                                       HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, AssignmentNotMatchingException, AssessmentNotMatchingException, NumberFormatException,
                TerracottaConnectorException, IOException, ExposureNotMatchingException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long assignmentId = assignmentService.getAssignmentIdByUuid(assignmentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);
        Assignment assignment = apijwtService.assignmentAllowed(securedInfo, experimentId, exposureId, assignmentId);

        try {
            return new ResponseEntity<>(assignmentFileArchiveService.poll(assignment, securedInfo, createNewOnOutdated), HttpStatus.OK);
        } catch (AssignmentFileArchiveNotFoundException _) {
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }
    }

    @GetMapping("/{fileId}/retrieve")
    @InstructorOrHigher
    public ResponseEntity<Resource> retrieve(@PathVariable("experimentId") UUID experimentUuid,
                                                       @PathVariable("exposureId") UUID exposureUuid,
                                                       @PathVariable("assignmentId") UUID assignmentUuid,
                                                       @PathVariable UUID fileId,
                                                       HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, AssignmentNotMatchingException, AssessmentNotMatchingException, NumberFormatException,
                TerracottaConnectorException, IOException, ExposureNotMatchingException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long assignmentId = assignmentService.getAssignmentIdByUuid(assignmentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);
        Assignment assignment = apijwtService.assignmentAllowed(securedInfo, experimentId, exposureId, assignmentId);

        AssignmentFileArchiveDto assignmentFileArchiveDto = assignmentFileArchiveService.retrieve(fileId, assignment, securedInfo);

        if (assignmentFileArchiveDto.getFile() == null) {
            // file archive is outdated; send processing response
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(null);
        }

        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(assignmentFileArchiveDto.getMimeType()))
            .contentLength(assignmentFileArchiveDto.getFile().length())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(assignmentFileArchiveDto.getFileName(), StandardCharsets.UTF_8).build().toString())
            // deepcode ignore PT: the archive file is resolved from its server generated file URI, the request only supplies UUIDs used for lookups
            .body(new InputStreamResource(new FileInputStream(assignmentFileArchiveDto.getFile())));
    }

    // dismisses the "new uploads since the last archive" indicator until there are newer uploads
    @PutMapping("/{fileId}/outdated/acknowledge")
    @InstructorOrHigher
    public ResponseEntity<Void> outdatedAcknowledge(@PathVariable("experimentId") UUID experimentUuid,
                                                    @PathVariable("exposureId") UUID exposureUuid,
                                                    @PathVariable("assignmentId") UUID assignmentUuid,
                                                    @PathVariable UUID fileId,
                                                    HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, AssignmentNotMatchingException, AssessmentNotMatchingException, NumberFormatException,
                TerracottaConnectorException, ExposureNotMatchingException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long assignmentId = assignmentService.getAssignmentIdByUuid(assignmentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);
        Assignment assignment = apijwtService.assignmentAllowed(securedInfo, experimentId, exposureId, assignmentId);

        try {
            assignmentFileArchiveService.outdatedAcknowledge(fileId, assignment);
            return new ResponseEntity<>(HttpStatus.OK);
        } catch (AssignmentFileArchiveNotFoundException _) {
            log.warn("Assignment file archive with ID: [{}] and assignment ID: [{}] not found.", fileId, assignment.getAssignmentId());
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }
    }

    @PutMapping("/{fileId}/error/acknowledge")
    @InstructorOrHigher
    public ResponseEntity<Void> errorAcknowledge(@PathVariable("experimentId") UUID experimentUuid,
                                                       @PathVariable("exposureId") UUID exposureUuid,
                                                       @PathVariable("assignmentId") UUID assignmentUuid,
                                                       @PathVariable UUID fileId,
                                                       HttpServletRequest req)
            throws ExperimentNotMatchingException, BadTokenException, AssignmentNotMatchingException, AssessmentNotMatchingException, NumberFormatException,
                TerracottaConnectorException, IOException, ExposureNotMatchingException {
        long experimentId = experimentService.getExperimentIdByUuid(experimentUuid);
        long exposureId = exposureService.getExposureIdByUuid(exposureUuid);
        long assignmentId = assignmentService.getAssignmentIdByUuid(assignmentUuid);
        SecuredInfo securedInfo = apijwtService.extractValues(req, false);
        apijwtService.experimentAllowed(securedInfo, experimentId);
        apijwtService.exposureAllowed(securedInfo, experimentId, exposureId);
        Assignment assignment = apijwtService.assignmentAllowed(securedInfo, experimentId, exposureId, assignmentId);

        try {
            assignmentFileArchiveService.errorAcknowledge(fileId, assignment);
            return new ResponseEntity<>(HttpStatus.OK);
        } catch (AssignmentFileArchiveNotFoundException _) {
            log.warn("Assignment file archive with ID: [{}] and assignment ID: [{}] not found.", fileId, assignment.getAssignmentId());
            return new ResponseEntity<>(HttpStatus.BAD_REQUEST);
        }
    }

}
