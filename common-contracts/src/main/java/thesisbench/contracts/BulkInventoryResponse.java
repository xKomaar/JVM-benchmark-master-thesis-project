package thesisbench.contracts;

import java.util.List;

public record BulkInventoryResponse(
        List<BulkInventoryItemResponse> items
) {
}
