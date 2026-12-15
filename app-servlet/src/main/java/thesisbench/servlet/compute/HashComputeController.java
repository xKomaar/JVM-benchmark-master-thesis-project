package thesisbench.servlet.compute;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;

@RestController
@Profile("!startup")
@RequestMapping("/compute")
class HashComputeController {

    private final HashComputeService hashComputeService;

    HashComputeController(HashComputeService hashComputeService) {
        this.hashComputeService = hashComputeService;
    }

    @PostMapping("/hash")
    HashComputeResponse compute(@RequestBody HashComputeRequest request) {
        return hashComputeService.compute(request);
    }
}
