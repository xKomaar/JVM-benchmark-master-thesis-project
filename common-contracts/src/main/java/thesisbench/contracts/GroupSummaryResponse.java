package thesisbench.contracts;

import java.math.BigDecimal;
import java.time.Instant;

public record GroupSummaryResponse(
        String category,
        String region,
        int recordCount,
        BigDecimal totalAmount,
        long totalQuantity,
        Instant latestEventTime
) {
}
