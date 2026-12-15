package thesisbench.domain;

import java.math.BigDecimal;

public record OrderItemRecord(
        long id,
        long orderId,
        String productId,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
