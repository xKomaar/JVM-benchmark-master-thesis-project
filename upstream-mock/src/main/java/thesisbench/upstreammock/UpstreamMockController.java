package thesisbench.upstreammock;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;

@RestController
@RequestMapping("/mock")
class UpstreamMockController {

    private final UpstreamMockService upstreamMockService;

    UpstreamMockController(UpstreamMockService upstreamMockService) {
        this.upstreamMockService = upstreamMockService;
    }

    @GetMapping("/pricing")
    Mono<PricingResponse> pricing(
            @RequestParam("productId") String productId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs,
            @RequestParam(value = "failRate", required = false) Integer failRate
    ) {
        return upstreamMockService.pricing(productId, delayMs, failRate);
    }

    @GetMapping("/inventory")
    Mono<InventoryResponse> inventory(
            @RequestParam("productId") String productId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs,
            @RequestParam(value = "failRate", required = false) Integer failRate
    ) {
        return upstreamMockService.inventory(productId, delayMs, failRate);
    }

    @GetMapping("/shipping")
    Mono<ShippingResponse> shipping(
            @RequestParam("productId") String productId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs,
            @RequestParam(value = "failRate", required = false) Integer failRate
    ) {
        return upstreamMockService.shipping(productId, delayMs, failRate);
    }

    @GetMapping("/recommendations")
    Mono<RecommendationsResponse> recommendations(
            @RequestParam("productId") String productId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs,
            @RequestParam(value = "failRate", required = false) Integer failRate
    ) {
        return upstreamMockService.recommendations(productId, delayMs, failRate);
    }

    @PostMapping("/pricing/bulk")
    Mono<BulkPricingResponse> bulkPricing(@RequestBody BulkPricingRequest request) {
        return upstreamMockService.bulkPricing(request);
    }

    @PostMapping("/inventory/bulk")
    Mono<BulkInventoryResponse> bulkInventory(@RequestBody BulkInventoryRequest request) {
        return upstreamMockService.bulkInventory(request);
    }

    @PostMapping("/shipping/quote")
    Mono<ShippingQuoteResponse> shippingQuote(@RequestBody ShippingQuoteRequest request) {
        return upstreamMockService.shippingQuote(request);
    }
}
