package thesisbench.servlet.pinning;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import thesisbench.contracts.PinningTestResponse;
import thesisbench.domain.PinningExperimentService;
import thesisbench.scenarios.PinningExperimentUseCase;

@Service
@Profile("virtual")
@ConditionalOnProperty(name = "app.pinning.enabled", havingValue = "true")
class PinningExperimentApplicationService {

    private final PinningExperimentUseCase useCase = new PinningExperimentUseCase(new PinningExperimentService());
    private final String appMode;

    PinningExperimentApplicationService(@Value("${app.mode}") String appMode) {
        this.appMode = appMode;
    }

    PinningTestResponse execute(String mode, Integer delayMs) {
        try {
            return useCase.execute(mode, delayMs, appMode);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
