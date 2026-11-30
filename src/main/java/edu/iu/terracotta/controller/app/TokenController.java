package edu.iu.terracotta.controller.app;

import edu.iu.terracotta.security.app.roles.NoRoleRequired;
import edu.iu.terracotta.connectors.generic.exceptions.TerracottaConnectorException;
import edu.iu.terracotta.connectors.generic.service.api.ApiJwtService;
import io.micrometer.common.util.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.security.GeneralSecurityException;

@Slf4j
@RestController
@RequiredArgsConstructor
@SuppressWarnings({"rawtypes", "PMD.GuardLogStatement"})
@RequestMapping(value = "/api/oauth", produces = MediaType.APPLICATION_JSON_VALUE)
public class TokenController {

    private final ApiJwtService apiJwtService;

    @PostMapping("/trade")
    @NoRoleRequired("exchanges a launch token for an API token, before any role is known")
    public ResponseEntity getTimedToken(HttpServletRequest req) throws NumberFormatException, TerracottaConnectorException {
        return apiJwtService.getTimedToken(req);
    }

    @PostMapping("/refresh")
    @NoRoleRequired("refreshes the caller's own API token")
    public ResponseEntity refreshToken(HttpServletRequest req) throws NumberFormatException, TerracottaConnectorException {
        String token = apiJwtService.extractJwtStringValue(req, true);

        try {
            String refreshToken = apiJwtService.refreshToken(token);

            if (StringUtils.isBlank(refreshToken)) {
                return new ResponseEntity<>("Error generating token", HttpStatus.BAD_REQUEST);
            }

            return new ResponseEntity<>(refreshToken, HttpStatus.OK);
        } catch (GeneralSecurityException | IOException e) {
            log.error(e.getMessage(), e);
            return new ResponseEntity<>("Error generating token", HttpStatus.INTERNAL_SERVER_ERROR);
        } catch (Exception e) {
            return new ResponseEntity<>(e.getMessage(), HttpStatus.BAD_REQUEST);
        }
    }

}
