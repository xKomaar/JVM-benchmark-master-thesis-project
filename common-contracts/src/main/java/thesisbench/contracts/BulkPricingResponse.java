package thesisbench.contracts;

import java.util.List;

public record BulkPricingResponse(
        String currency,
        List<BulkPricingItemResponse> items
) {
}
