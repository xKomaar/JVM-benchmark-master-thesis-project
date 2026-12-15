package thesisbench.contracts;

import java.math.BigDecimal;
import java.util.List;

public record MemoryTransformResponse(
        int inputRecords,
        int filteredRecords,
        int droppedRecords,
        int distinctGroups,
        BigDecimal totalAmount,
        long totalQuantity,
        List<GroupSummaryResponse> topGroups,
        String threadModel
) {
}
