package thesisbench.servlet.compute;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;
import thesisbench.domain.HashComputationService;
import thesisbench.scenarios.HashComputeUseCase;

@Service
@Profile("!startup")
class HashComputeService {

    private final HashComputeUseCase hashComputeUseCase = new HashComputeUseCase(new HashComputationService());
    private final String appMode;

    HashComputeService(@Value("${app.mode}") String appMode) {
        this.appMode = appMode;
    }

    HashComputeResponse compute(HashComputeRequest request) {
        try {
            return hashComputeUseCase.compute(request, appMode);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
