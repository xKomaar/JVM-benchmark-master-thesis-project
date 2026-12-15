package thesisbench.contracts;

import java.math.BigDecimal;

public record PricingResponse(
        String currency,
        BigDecimal basePrice,
        BigDecimal discountPrice
) {
}
