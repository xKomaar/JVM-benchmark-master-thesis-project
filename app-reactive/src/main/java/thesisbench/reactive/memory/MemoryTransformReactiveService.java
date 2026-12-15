package thesisbench.reactive.memory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;
import thesisbench.scenarios.MemoryTransformUseCase;

@Service
@Profile("!startup")
class MemoryTransformReactiveService {

    private final MemoryTransformUseCase memoryTransformUseCase =
            new MemoryTransformUseCase(new thesisbench.domain.MemoryTransformService());

    private final Scheduler reactiveWorkloadScheduler;
    private final String appMode;

    MemoryTransformReactiveService(
            @Qualifier("reactiveWorkloadScheduler") Scheduler reactiveWorkloadScheduler,
            @Value("${app.mode}") String appMode
    ) {
        this.reactiveWorkloadScheduler = reactiveWorkloadScheduler;
        this.appMode = appMode;
    }

    Mono<MemoryTransformResponse> transform(MemoryTransformRequest request) {
        return Mono.fromCallable(() -> memoryTransformUseCase.transform(request, appMode))
                .subscribeOn(reactiveWorkloadScheduler)
                .onErrorMap(
                        IllegalArgumentException.class,
                        exception -> new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception)
                );
    }
}
