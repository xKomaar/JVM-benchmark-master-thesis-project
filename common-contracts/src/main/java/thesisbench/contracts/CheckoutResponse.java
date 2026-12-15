package thesisbench.contracts;

import java.math.BigDecimal;
import java.util.List;

public record CheckoutResponse(
        long orderId,
        long customerId,
        long cartId,
        String currency,
        int itemCount,
        BigDecimal subtotal,
        BigDecimal shippingCost,
        BigDecimal totalAmount,
        String shippingMethod,
        int estimatedDays,
        String orderSignature,
        String status,
        List<CheckoutLineResponse> lines,
        String threadModel
) {
}
