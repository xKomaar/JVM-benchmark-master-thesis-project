package thesisbench.domain;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class CheckoutComputationServiceTest {

    private final CheckoutComputationService service =
            new CheckoutComputationService(new HashComputationService());

    @Test
    void shouldProduceDeterministicPreparationForSameInput() {
        CheckoutPreparation first = service.prepare(
                1L,
                1001L,
                "PLN",
                cartItems(),
                pricedLines(),
                inventoryChecks(true),
                shippingQuote()
        );
        CheckoutPreparation second = service.prepare(
                1L,
                1001L,
                "PLN",
                cartItems(),
                pricedLines(),
                inventoryChecks(true),
                shippingQuote()
        );

        assertEquals(first.subtotal(), second.subtotal());
        assertEquals(first.totalAmount(), second.totalAmount());
        assertEquals(first.orderSignature(), second.orderSignature());
    }

    @Test
    void shouldDetectUnavailableInventory() {
        assertEquals(
                List.of("P100"),
                service.findUnavailableProductIds(cartItems(), inventoryChecks(false))
        );
    }

    @Test
    void shouldCalculateSubtotalAndItemCount() {
        assertEquals(BigDecimal.valueOf(249.97).setScale(2), service.calculateSubtotal(pricedLines()));
        assertEquals(3, service.calculateItemCount(cartItems()));
    }

    @Test
    void shouldChangeSignatureWhenPricesChange() {
        CheckoutPreparation baseline = service.prepare(
                1L,
                1001L,
                "PLN",
                cartItems(),
                pricedLines(),
                inventoryChecks(true),
                shippingQuote()
        );
        CheckoutPreparation changed = service.prepare(
                1L,
                1001L,
                "PLN",
                cartItems(),
                List.of(
                        new PricedCartLine("P100", 1, BigDecimal.valueOf(109.99).setScale(2), BigDecimal.valueOf(109.99).setScale(2)),
                        new PricedCartLine("P101", 2, BigDecimal.valueOf(74.99).setScale(2), BigDecimal.valueOf(149.98).setScale(2))
                ),
                inventoryChecks(true),
                shippingQuote()
        );

        assertNotEquals(baseline.orderSignature(), changed.orderSignature());
    }

    private List<CartItemRecord> cartItems() {
        return List.of(
                new CartItemRecord(1L, 1001L, "P100", 1),
                new CartItemRecord(2L, 1001L, "P101", 2)
        );
    }

    private List<PricedCartLine> pricedLines() {
        return List.of(
                new PricedCartLine("P100", 1, BigDecimal.valueOf(99.99).setScale(2), BigDecimal.valueOf(99.99).setScale(2)),
                new PricedCartLine("P101", 2, BigDecimal.valueOf(74.99).setScale(2), BigDecimal.valueOf(149.98).setScale(2))
        );
    }

    private List<InventoryCheckResult> inventoryChecks(boolean available) {
        return List.of(
                new InventoryCheckResult("P100", available, available ? 5 : 0),
                new InventoryCheckResult("P101", true, 5)
        );
    }

    private ShippingQuote shippingQuote() {
        return new ShippingQuote("COURIER", 2, BigDecimal.valueOf(14.99).setScale(2));
    }
}
