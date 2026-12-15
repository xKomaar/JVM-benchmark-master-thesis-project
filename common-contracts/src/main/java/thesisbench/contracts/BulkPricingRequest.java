package thesisbench.contracts;

import java.util.List;

public record BulkPricingRequest(
        String currency,
        List<CheckoutUpstreamItemRequest> items,
        int delayMs,
        int failRate
) {
}
