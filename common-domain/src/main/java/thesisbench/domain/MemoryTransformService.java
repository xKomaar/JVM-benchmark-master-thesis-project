package thesisbench.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import thesisbench.contracts.MemoryTransformRecord;

public final class MemoryTransformService {

    private static final Comparator<MemoryGroupSummary> GROUP_COMPARATOR =
            Comparator.comparing(MemoryGroupSummary::totalAmount, Comparator.reverseOrder())
                    .thenComparing(MemoryGroupSummary::totalQuantity, Comparator.reverseOrder())
                    .thenComparing(MemoryGroupSummary::category)
                    .thenComparing(MemoryGroupSummary::region);

    public MemoryTransformResult transform(List<MemoryTransformRecord> records, int topN) {
        Map<MemoryGroupKey, MemoryGroupAggregate> groups = new HashMap<>();
        int inputRecords = records.size();
        int filteredRecords = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        long totalQuantity = 0L;

        for (MemoryTransformRecord record : records) {
            if (!shouldInclude(record)) {
                continue;
            }

            filteredRecords++;
            totalAmount = totalAmount.add(record.amount());
            totalQuantity += record.quantity();

            MemoryGroupKey key = new MemoryGroupKey(record.category(), record.region());
            groups.computeIfAbsent(key, ignored -> new MemoryGroupAggregate(record.category(), record.region()))
                    .add(record.amount(), record.quantity(), record.eventTime());
        }

        List<MemoryGroupSummary> sortedGroups = new ArrayList<>(groups.size());
        for (MemoryGroupAggregate aggregate : groups.values()) {
            sortedGroups.add(aggregate.toSummary());
        }
        sortedGroups.sort(GROUP_COMPARATOR);

        int limit = Math.min(topN, sortedGroups.size());
        List<MemoryGroupSummary> topGroups = new ArrayList<>(sortedGroups.subList(0, limit));

        return new MemoryTransformResult(
                inputRecords,
                filteredRecords,
                inputRecords - filteredRecords,
                groups.size(),
                totalAmount,
                totalQuantity,
                topGroups
        );
    }

    private boolean shouldInclude(MemoryTransformRecord record) {
        return Boolean.TRUE.equals(record.active()) && record.amount().compareTo(BigDecimal.ZERO) > 0;
    }
}
