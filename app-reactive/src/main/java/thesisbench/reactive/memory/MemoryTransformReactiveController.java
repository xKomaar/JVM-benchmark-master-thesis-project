package thesisbench.reactive.memory;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;

@RestController
@Profile("!startup")
@RequestMapping("/memory")
class MemoryTransformReactiveController {

    private final MemoryTransformReactiveService memoryTransformReactiveService;

    MemoryTransformReactiveController(MemoryTransformReactiveService memoryTransformReactiveService) {
        this.memoryTransformReactiveService = memoryTransformReactiveService;
    }

    @PostMapping("/transform")
    Mono<MemoryTransformResponse> transform(@RequestBody MemoryTransformRequest request) {
        return memoryTransformReactiveService.transform(request);
    }
}
