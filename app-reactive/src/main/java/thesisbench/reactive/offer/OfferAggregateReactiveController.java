package thesisbench.reactive.offer;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import thesisbench.contracts.OfferAggregateResponse;

@RestController
@Profile("dev")
@RequestMapping("/offers")
class OfferAggregateReactiveController {

    private final OfferAggregateReactiveService offerAggregateReactiveService;

    OfferAggregateReactiveController(OfferAggregateReactiveService offerAggregateReactiveService) {
        this.offerAggregateReactiveService = offerAggregateReactiveService;
    }

    @GetMapping("/aggregate")
    Mono<OfferAggregateResponse> aggregate(
            @RequestParam("productId") String productId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs,
            @RequestParam(value = "failRate", required = false) Integer failRate,
            @RequestParam(value = "timeoutMs", required = false) Integer timeoutMs
    ) {
        return offerAggregateReactiveService.aggregate(productId, delayMs, failRate, timeoutMs);
    }
}
