package thesisbench.domain;

public record InventoryCheckResult(
        String productId,
        boolean available,
        int availableQuantity
) {
}
