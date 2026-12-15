package thesisbench.contracts;

public record BulkInventoryItemResponse(
        String productId,
        boolean available,
        int availableQuantity
) {
}
