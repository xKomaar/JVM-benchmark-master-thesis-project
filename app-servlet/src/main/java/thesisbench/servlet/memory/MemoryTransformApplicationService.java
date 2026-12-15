package thesisbench.servlet.memory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;
import thesisbench.scenarios.MemoryTransformUseCase;

@Service
@Profile("!startup")
class MemoryTransformApplicationService {

    private final MemoryTransformUseCase memoryTransformUseCase =
            new MemoryTransformUseCase(new thesisbench.domain.MemoryTransformService());

    private final String appMode;

    MemoryTransformApplicationService(@Value("${app.mode}") String appMode) {
        this.appMode = appMode;
    }

    MemoryTransformResponse transform(MemoryTransformRequest request) {
        try {
            return memoryTransformUseCase.transform(request, appMode);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
