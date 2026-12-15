package thesisbench.domain;

import java.math.BigDecimal;
import java.util.List;

public record MemoryTransformResult(
        int inputRecords,
        int filteredRecords,
        int droppedRecords,
        int distinctGroups,
        BigDecimal totalAmount,
        long totalQuantity,
        List<MemoryGroupSummary> topGroups
) {
}
