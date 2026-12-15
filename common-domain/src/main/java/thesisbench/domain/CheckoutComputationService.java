package thesisbench.domain;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CheckoutComputationService {

    private final HashComputationService hashComputationService;

    public CheckoutComputationService(HashComputationService hashComputationService) {
        this.hashComputationService = hashComputationService;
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
        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException("currency must not be blank");
        }
        if (cartItems == null || cartItems.isEmpty()) {
            throw new IllegalArgumentException("cartItems must not be empty");
        }
        if (pricedLines == null || pricedLines.isEmpty()) {
            throw new IllegalArgumentException("pricedLines must not be empty");
        }
        if (inventoryChecks == null || inventoryChecks.isEmpty()) {
            throw new IllegalArgumentException("inventoryChecks must not be empty");
        }
        if (shippingQuote == null) {
            throw new IllegalArgumentException("shippingQuote must not be null");
        }

        Map<String, CartItemRecord> cartItemsByProductId = new HashMap<>();
        for (CartItemRecord cartItem : cartItems) {
            cartItemsByProductId.put(cartItem.productId(), cartItem);
        }

        Map<String, InventoryCheckResult> inventoryByProductId = new HashMap<>();
        for (InventoryCheckResult inventoryCheck : inventoryChecks) {
            inventoryByProductId.put(inventoryCheck.productId(), inventoryCheck);
        }

        List<PricedCartLine> normalizedLines = new ArrayList<>(pricedLines.size());
        int itemCount = 0;
        BigDecimal subtotal = BigDecimal.ZERO;

        for (PricedCartLine pricedLine : pricedLines) {
            CartItemRecord cartItem = cartItemsByProductId.get(pricedLine.productId());
            if (cartItem == null) {
                throw new IllegalArgumentException("Missing cart item for productId=" + pricedLine.productId());
            }

            InventoryCheckResult inventoryCheck = inventoryByProductId.get(pricedLine.productId());
            if (inventoryCheck == null) {
                throw new IllegalArgumentException("Missing inventory result for productId=" + pricedLine.productId());
            }
            if (!inventoryCheck.available() || inventoryCheck.availableQuantity() < pricedLine.quantity()) {
                throw new IllegalArgumentException("Inventory unavailable for productId=" + pricedLine.productId());
            }

            normalizedLines.add(pricedLine);
            itemCount += pricedLine.quantity();
            subtotal = subtotal.add(pricedLine.lineTotal());
        }

        if (normalizedLines.size() != cartItems.size()) {
            throw new IllegalArgumentException("Missing priced line for at least one cart item");
        }

        normalizedLines.sort(Comparator.comparing(PricedCartLine::productId));
        BigDecimal shippingCost = shippingQuote.cost();
        BigDecimal totalAmount = subtotal.add(shippingCost);
        String signatureSource = signatureSource(
                customerId,
                cartId,
                currency,
                normalizedLines,
                subtotal,
                shippingCost,
                totalAmount
        );

        return new CheckoutPreparation(
                itemCount,
                subtotal,
                shippingCost,
                totalAmount,
                shippingQuote.method(),
                shippingQuote.estimatedDays(),
                hashComputationService.sha256Hex(signatureSource),
                List.copyOf(normalizedLines)
        );
    }

    public List<String> findUnavailableProductIds(
            List<CartItemRecord> cartItems,
            List<InventoryCheckResult> inventoryChecks
    ) {
        Map<String, InventoryCheckResult> inventoryByProductId = new HashMap<>();
        for (InventoryCheckResult inventoryCheck : inventoryChecks) {
            inventoryByProductId.put(inventoryCheck.productId(), inventoryCheck);
        }

        List<String> unavailableProductIds = new ArrayList<>();
        for (CartItemRecord cartItem : cartItems) {
            InventoryCheckResult inventoryCheck = inventoryByProductId.get(cartItem.productId());
            if (inventoryCheck == null
                    || !inventoryCheck.available()
                    || inventoryCheck.availableQuantity() < cartItem.quantity()) {
                unavailableProductIds.add(cartItem.productId());
            }
        }

        unavailableProductIds.sort(String::compareTo);
        return unavailableProductIds;
    }

    public int calculateItemCount(List<CartItemRecord> cartItems) {
        int itemCount = 0;
        for (CartItemRecord cartItem : cartItems) {
            itemCount += cartItem.quantity();
        }
        return itemCount;
    }

    public BigDecimal calculateSubtotal(List<PricedCartLine> pricedLines) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (PricedCartLine pricedLine : pricedLines) {
            subtotal = subtotal.add(pricedLine.lineTotal());
        }
        return subtotal;
    }

    private String signatureSource(
            long customerId,
            long cartId,
            String currency,
            List<PricedCartLine> pricedLines,
            BigDecimal subtotal,
            BigDecimal shippingCost,
            BigDecimal totalAmount
    ) {
        StringBuilder builder = new StringBuilder();
        builder.append(customerId)
                .append('|')
                .append(cartId)
                .append('|')
                .append(currency);

        for (PricedCartLine pricedLine : pricedLines) {
            builder.append('|')
                    .append(pricedLine.productId())
                    .append(':')
                    .append(pricedLine.quantity())
                    .append(':')
                    .append(pricedLine.unitPrice().toPlainString())
                    .append(':')
                    .append(pricedLine.lineTotal().toPlainString());
        }

        builder.append('|')
                .append(subtotal.toPlainString())
                .append('|')
                .append(shippingCost.toPlainString())
                .append('|')
                .append(totalAmount.toPlainString());

        return builder.toString();
    }
}
