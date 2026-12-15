package thesisbench.contracts;

public record CheckoutUpstreamItemRequest(
        String productId,
        int quantity
) {
}
