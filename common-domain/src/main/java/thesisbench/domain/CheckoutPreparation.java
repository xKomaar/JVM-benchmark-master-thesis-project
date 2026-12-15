package thesisbench.domain;

import java.math.BigDecimal;
import java.util.List;

public record CheckoutPreparation(
        int itemCount,
        BigDecimal subtotal,
        BigDecimal shippingCost,
        BigDecimal totalAmount,
        String shippingMethod,
        int estimatedDays,
        String orderSignature,
        List<PricedCartLine> pricedLines
) {
}
