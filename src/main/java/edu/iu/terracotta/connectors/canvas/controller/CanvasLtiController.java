package edu.iu.terracotta.connectors.canvas.controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import edu.iu.terracotta.connectors.canvas.service.lti.CanvasDynamicRegistrationService;
import edu.iu.terracotta.connectors.canvas.service.lti.CanvasRegistrationException;
import edu.iu.terracotta.connectors.canvas.service.lti.CanvasToolConfigurationService;
import edu.iu.terracotta.connectors.generic.dao.entity.lti.PlatformDeployment;
import edu.iu.terracotta.utils.LtiStrings;

/**
 * The two ways a Canvas admin can add Terracotta without typing its configuration in: a JSON URL
 * for a new developer key, and LTI Dynamic Registration (launches wait for an approved account).
 * Neither needs a Terracotta login: Canvas calls them before Terracotta knows the Canvas.
 * Each is off unless application.yml turns it on (lti13.json.enabled, lti13.dynamicRegistration.enabled).
 */
@Controller
@RequestMapping("/lti/canvas")
public class CanvasLtiController {

    public static final String REGISTRATION_TEMPLATE = "canvasRegistration";
    public static final String DISABLED_MESSAGE = "This feature is currently disabled in Terracotta. Please contact info@terracotta.education with any questions.";

    private final CanvasToolConfigurationService canvasToolConfigurationService;
    private final CanvasDynamicRegistrationService canvasDynamicRegistrationService;
    private final boolean jsonEnabled;
    private final boolean dynamicRegistrationEnabled;

    public CanvasLtiController(
            CanvasToolConfigurationService canvasToolConfigurationService,
            CanvasDynamicRegistrationService canvasDynamicRegistrationService,
            @Value("${lti13.json.enabled:false}") boolean jsonEnabled,
            @Value("${lti13.dynamicRegistration.enabled:false}") boolean dynamicRegistrationEnabled) {
        this.canvasToolConfigurationService = canvasToolConfigurationService;
        this.canvasDynamicRegistrationService = canvasDynamicRegistrationService;
        this.jsonEnabled = jsonEnabled;
        this.dynamicRegistrationEnabled = dynamicRegistrationEnabled;
    }

    /**
     * "1.3 JSON URL": Terracotta's developer key configuration. Public, and holds nothing secret.
     * Turned off, it's a 404 that says so.
     */
    @ResponseBody
    @GetMapping(value = "/config.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> configuration() {
        if (!jsonEnabled) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", DISABLED_MESSAGE));
        }

        return ResponseEntity.ok(canvasToolConfigurationService.developerKeyConfiguration());
    }

    /**
     * "1.3 Dynamic Registration": Canvas opens this with openid_configuration and registration_token.
     * It registers straight away, rather than after a second request: Canvas shows it in a frame,
     * where browsers may block the session cookie a second request would need.
     */
    @GetMapping("/registration")
    public String registration(
            @RequestParam(name = LtiStrings.REGISTRATION_OPENID_CONFIGURATION, required = false) String openidConfiguration,
            @RequestParam(name = LtiStrings.REGISTRATION_TOKEN, required = false) String registrationToken,
            Model model) {
        if (!dynamicRegistrationEnabled) {
            model.addAttribute("disabled", true);

            return REGISTRATION_TEMPLATE;
        }

        try {
            // deepcode ignore Ssrf: openid_configuration comes from the request by design of LTI Dynamic Registration; the service only fetches it after OutboundUrlService.validatePublicUrl
            PlatformDeployment platformDeployment = canvasDynamicRegistrationService.register(openidConfiguration, registrationToken);
            model.addAttribute("registered", true);
            // an address no approved account has: registered, but launches wait for approval
            model.addAttribute("approved", platformDeployment.getLmsApprovedAccount() != null && platformDeployment.getLmsApprovedAccount().isApproved());
        } catch (CanvasRegistrationException e) {
            model.addAttribute("registered", false);
            model.addAttribute("errorMessage", e.getMessage());
        }

        return REGISTRATION_TEMPLATE;
    }

}
