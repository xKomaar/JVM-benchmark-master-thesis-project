package thesisbench.domain;

public record CartItemRecord(
        long id,
        long cartId,
        String productId,
        int quantity
) {
}
