package thesisbench.scenarios;

import java.util.ArrayList;
import java.util.List;
import thesisbench.contracts.GroupSummaryResponse;
import thesisbench.contracts.MemoryTransformRecord;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;
import thesisbench.domain.MemoryGroupSummary;
import thesisbench.domain.MemoryTransformResult;
import thesisbench.domain.MemoryTransformService;

public final class MemoryTransformUseCase {

    public static final int MAX_TOP_N = 1_000;

    private final MemoryTransformService memoryTransformService;

    public MemoryTransformUseCase(MemoryTransformService memoryTransformService) {
        this.memoryTransformService = memoryTransformService;
    }

    public MemoryTransformResponse transform(MemoryTransformRequest request, String threadModel) {
        validate(request, threadModel);

        MemoryTransformResult result = memoryTransformService.transform(request.records(), request.topN());
        List<GroupSummaryResponse> topGroups = new ArrayList<>(result.topGroups().size());
        for (MemoryGroupSummary group : result.topGroups()) {
            topGroups.add(new GroupSummaryResponse(
                    group.category(),
                    group.region(),
                    group.recordCount(),
                    group.totalAmount(),
                    group.totalQuantity(),
                    group.latestEventTime()
            ));
        }

        return new MemoryTransformResponse(
                result.inputRecords(),
                result.filteredRecords(),
                result.droppedRecords(),
                result.distinctGroups(),
                result.totalAmount(),
                result.totalQuantity(),
                topGroups,
                threadModel
        );
    }

    private void validate(MemoryTransformRequest request, String threadModel) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        if (request.topN() == null || request.topN() <= 0 || request.topN() > MAX_TOP_N) {
            throw new IllegalArgumentException("topN must be between 1 and " + MAX_TOP_N);
        }
        if (request.records() == null || request.records().isEmpty()) {
            throw new IllegalArgumentException("records must not be empty");
        }
        if (threadModel == null || threadModel.isBlank()) {
            throw new IllegalArgumentException("threadModel must not be blank");
        }

        for (MemoryTransformRecord record : request.records()) {
            validateRecord(record);
        }
    }

    private void validateRecord(MemoryTransformRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("record must not be null");
        }
        if (record.id() == null) {
            throw new IllegalArgumentException("record.id must not be null");
        }
        if (record.category() == null || record.category().isBlank()) {
            throw new IllegalArgumentException("record.category must not be blank");
        }
        if (record.region() == null || record.region().isBlank()) {
            throw new IllegalArgumentException("record.region must not be blank");
        }
        if (record.amount() == null) {
            throw new IllegalArgumentException("record.amount must not be null");
        }
        if (record.quantity() == null || record.quantity() < 0) {
            throw new IllegalArgumentException("record.quantity must be >= 0");
        }
        if (record.active() == null) {
            throw new IllegalArgumentException("record.active must not be null");
        }
        if (record.eventTime() == null) {
            throw new IllegalArgumentException("record.eventTime must not be null");
        }
        if (record.tags() == null) {
            throw new IllegalArgumentException("record.tags must not be null");
        }
        if (record.attributes() == null) {
            throw new IllegalArgumentException("record.attributes must not be null");
        }
    }
}
