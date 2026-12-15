package thesisbench.reactive;

import org.springframework.beans.factory.annotation.Value;
import thesisbench.contracts.ReadyResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
class HealthController {

    private final String appName;
    private final String mode;

    HealthController(
            @Value("${spring.application.name}") String appName,
            @Value("${app.mode}") String mode
    ) {
        this.appName = appName;
        this.mode = mode;
    }

    @GetMapping("/health/ready")
    Mono<ReadyResponse> ready() {
        return Mono.just(new ReadyResponse("UP", appName, mode));
    }
}
