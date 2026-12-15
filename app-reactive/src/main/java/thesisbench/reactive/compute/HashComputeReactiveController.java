package thesisbench.reactive.compute;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;

@RestController
@Profile("!startup")
@RequestMapping("/compute")
class HashComputeReactiveController {

    private final HashComputeReactiveService hashComputeReactiveService;

    HashComputeReactiveController(HashComputeReactiveService hashComputeReactiveService) {
        this.hashComputeReactiveService = hashComputeReactiveService;
    }

    @PostMapping("/hash")
    Mono<HashComputeResponse> compute(@RequestBody HashComputeRequest request) {
        return hashComputeReactiveService.compute(request);
    }
}
