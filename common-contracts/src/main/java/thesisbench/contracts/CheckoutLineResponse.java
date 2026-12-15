package thesisbench.contracts;

import java.math.BigDecimal;

public record CheckoutLineResponse(
        String productId,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal lineTotal
) {
}
