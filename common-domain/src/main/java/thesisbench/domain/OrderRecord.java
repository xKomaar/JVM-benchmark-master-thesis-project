package thesisbench.domain;

import java.math.BigDecimal;

public record OrderRecord(
        long id,
        long customerId,
        long cartId,
        String currency,
        BigDecimal subtotal,
        BigDecimal shippingCost,
        BigDecimal totalAmount,
        String shippingMethod,
        int estimatedDays,
        String signatureHex,
        String status
) {
}
