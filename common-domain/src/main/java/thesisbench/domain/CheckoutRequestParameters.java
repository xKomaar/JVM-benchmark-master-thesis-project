package thesisbench.domain;

public record CheckoutRequestParameters(
        int pricingDelayMs,
        int inventoryDelayMs,
        int shippingDelayMs,
        int pricingFailRate,
        int inventoryFailRate,
        int shippingFailRate,
        int timeoutMs
) {
}
