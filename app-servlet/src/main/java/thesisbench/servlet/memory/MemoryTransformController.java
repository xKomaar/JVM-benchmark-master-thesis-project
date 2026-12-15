package thesisbench.servlet.memory;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;

@RestController
@Profile("!startup")
@RequestMapping("/memory")
class MemoryTransformController {

    private final MemoryTransformApplicationService memoryTransformApplicationService;

    MemoryTransformController(MemoryTransformApplicationService memoryTransformApplicationService) {
        this.memoryTransformApplicationService = memoryTransformApplicationService;
    }

    @PostMapping("/transform")
    MemoryTransformResponse transform(@RequestBody MemoryTransformRequest request) {
        return memoryTransformApplicationService.transform(request);
    }
}
