package thesisbench.reactive.compute;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;
import thesisbench.domain.HashComputationService;
import thesisbench.scenarios.HashComputeUseCase;

@Service
@Profile("!startup")
class HashComputeReactiveService {

    private final HashComputeUseCase hashComputeUseCase = new HashComputeUseCase(new HashComputationService());
    private final Scheduler reactiveWorkloadScheduler;
    private final String appMode;

    HashComputeReactiveService(
            @Qualifier("reactiveWorkloadScheduler") Scheduler reactiveWorkloadScheduler,
            @Value("${app.mode}") String appMode
    ) {
        this.reactiveWorkloadScheduler = reactiveWorkloadScheduler;
        this.appMode = appMode;
    }

    Mono<HashComputeResponse> compute(HashComputeRequest request) {
        return Mono.fromCallable(() -> hashComputeUseCase.compute(request, appMode))
                .subscribeOn(reactiveWorkloadScheduler)
                .onErrorMap(
                        IllegalArgumentException.class,
                        exception -> new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception)
                );
    }
}
