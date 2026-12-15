package thesisbench.contracts;

import java.math.BigDecimal;

public record ShippingQuoteRequest(
        String region,
        int itemCount,
        BigDecimal subtotal,
        int delayMs,
        int failRate
) {
}
