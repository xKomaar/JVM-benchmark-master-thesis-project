package thesisbench.contracts;

import java.math.BigDecimal;

public record BulkPricingItemResponse(
        String productId,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
