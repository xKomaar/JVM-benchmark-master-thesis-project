package thesisbench.domain;

import java.math.BigDecimal;

public record PricedCartLine(
        String productId,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
