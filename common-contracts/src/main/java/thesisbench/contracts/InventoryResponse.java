package thesisbench.contracts;

public record InventoryResponse(
        boolean available,
        int quantity
) {
}
