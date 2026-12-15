package thesisbench.servlet.offer;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import thesisbench.contracts.OfferAggregateResponse;

@RestController
@Profile("dev")
@RequestMapping("/offers")
class OfferAggregateController {

    private final OfferAggregateService offerAggregateService;

    OfferAggregateController(OfferAggregateService offerAggregateService) {
        this.offerAggregateService = offerAggregateService;
    }

    @GetMapping("/aggregate")
    OfferAggregateResponse aggregate(
            @RequestParam("productId") String productId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs,
            @RequestParam(value = "failRate", required = false) Integer failRate,
            @RequestParam(value = "timeoutMs", required = false) Integer timeoutMs
    ) {
        return offerAggregateService.aggregate(productId, delayMs, failRate, timeoutMs);
    }
}
