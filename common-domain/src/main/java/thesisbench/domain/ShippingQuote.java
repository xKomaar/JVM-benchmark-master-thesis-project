package thesisbench.domain;

import java.math.BigDecimal;

public record ShippingQuote(
        String method,
        int estimatedDays,
        BigDecimal cost
) {
}
