package thesisbench.domain;

import java.math.BigDecimal;
import java.time.Instant;

public final class MemoryGroupAggregate {

    private final String category;
    private final String region;
    private int recordCount;
    private BigDecimal totalAmount = BigDecimal.ZERO;
    private long totalQuantity;
    private Instant latestEventTime;

    public MemoryGroupAggregate(String category, String region) {
        this.category = category;
        this.region = region;
    }

    public void add(BigDecimal amount, int quantity, Instant eventTime) {
        recordCount++;
        totalAmount = totalAmount.add(amount);
        totalQuantity += quantity;
        if (latestEventTime == null || eventTime.isAfter(latestEventTime)) {
            latestEventTime = eventTime;
        }
    }

    public MemoryGroupSummary toSummary() {
        return new MemoryGroupSummary(
                category,
                region,
                recordCount,
                totalAmount,
                totalQuantity,
                latestEventTime
        );
    }
}
