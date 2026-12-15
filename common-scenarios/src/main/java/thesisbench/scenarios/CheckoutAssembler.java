package thesisbench.scenarios;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import thesisbench.contracts.CheckoutLineResponse;
import thesisbench.contracts.CheckoutResponse;
import thesisbench.domain.CartItemRecord;
import thesisbench.domain.CheckoutComputationService;
import thesisbench.domain.CheckoutPreparation;
import thesisbench.domain.InventoryCheckResult;
import thesisbench.domain.OrderItemRecord;
import thesisbench.domain.OrderRecord;
import thesisbench.domain.PricedCartLine;
import thesisbench.domain.ShippingQuote;

public final class CheckoutAssembler {

    private final CheckoutComputationService checkoutComputationService;

    public CheckoutAssembler(CheckoutComputationService checkoutComputationService) {
        this.checkoutComputationService = checkoutComputationService;
    }

    public CheckoutPreparation prepare(
            long customerId,
            long cartId,
            String currency,
            List<CartItemRecord> cartItems,
            List<PricedCartLine> pricedLines,
            List<InventoryCheckResult> inventoryChecks,
            ShippingQuote shippingQuote
    ) {
        return checkoutComputationService.prepare(
                customerId,
                cartId,
                currency,
                cartItems,
                pricedLines,
                inventoryChecks,
                shippingQuote
        );
    }

    public List<String> findUnavailableProductIds(
            List<CartItemRecord> cartItems,
            List<InventoryCheckResult> inventoryChecks
    ) {
        return checkoutComputationService.findUnavailableProductIds(cartItems, inventoryChecks);
    }

    public int calculateItemCount(List<CartItemRecord> cartItems) {
        return checkoutComputationService.calculateItemCount(cartItems);
    }

    public BigDecimal calculateSubtotal(List<PricedCartLine> pricedLines) {
        return checkoutComputationService.calculateSubtotal(pricedLines);
    }

    public OrderRecord toOrderRecord(
            long orderId,
            long customerId,
            long cartId,
            String currency,
            CheckoutPreparation preparation
    ) {
        return new OrderRecord(
                orderId,
                customerId,
                cartId,
                currency,
                preparation.subtotal(),
                preparation.shippingCost(),
                preparation.totalAmount(),
                preparation.shippingMethod(),
                preparation.estimatedDays(),
                preparation.orderSignature(),
                "CREATED"
        );
    }

    public List<OrderItemRecord> toOrderItems(long orderId, CheckoutPreparation preparation) {
        List<OrderItemRecord> orderItems = new ArrayList<>(preparation.pricedLines().size());
        for (PricedCartLine pricedLine : preparation.pricedLines()) {
            orderItems.add(new OrderItemRecord(
                    0L,
                    orderId,
                    pricedLine.productId(),
                    pricedLine.quantity(),
                    pricedLine.unitPrice(),
                    pricedLine.lineTotal()
            ));
        }
        return orderItems;
    }

    public CheckoutResponse toResponse(OrderRecord order, List<OrderItemRecord> orderItems, String threadModel) {
        List<CheckoutLineResponse> lines = new ArrayList<>(orderItems.size());
        int itemCount = 0;
        for (OrderItemRecord orderItem : orderItems) {
            itemCount += orderItem.quantity();
            lines.add(new CheckoutLineResponse(
                    orderItem.productId(),
                    orderItem.quantity(),
                    orderItem.unitPrice(),
                    orderItem.lineTotal()
            ));
        }

        return new CheckoutResponse(
                order.id(),
                order.customerId(),
                order.cartId(),
                order.currency(),
                itemCount,
                order.subtotal(),
                order.shippingCost(),
                order.totalAmount(),
                order.shippingMethod(),
                order.estimatedDays(),
                order.signatureHex(),
                order.status(),
                lines,
                threadModel
        );
    }
}
