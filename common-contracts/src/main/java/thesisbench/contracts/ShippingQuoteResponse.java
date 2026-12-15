package thesisbench.contracts;

import java.math.BigDecimal;

public record ShippingQuoteResponse(
        String method,
        int estimatedDays,
        BigDecimal cost
) {
}
