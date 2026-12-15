package thesisbench.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record MemoryGroupSummary(
        String category,
        String region,
        int recordCount,
        BigDecimal totalAmount,
        long totalQuantity,
        Instant latestEventTime
) {
}
