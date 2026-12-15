package thesisbench.servlet.pinning;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import thesisbench.contracts.PinningTestResponse;

@RestController
@Profile("virtual")
@ConditionalOnProperty(name = "app.pinning.enabled", havingValue = "true")
@RequestMapping("/pinning")
class PinningExperimentController {

    private final PinningExperimentApplicationService applicationService;

    PinningExperimentController(PinningExperimentApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @GetMapping("/test")
    PinningTestResponse test(
            @RequestParam("mode") String mode,
            @RequestParam(value = "delayMs", required = false) Integer delayMs
    ) {
        return applicationService.execute(mode, delayMs);
    }
}
