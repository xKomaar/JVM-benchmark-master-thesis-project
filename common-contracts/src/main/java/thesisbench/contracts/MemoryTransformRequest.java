package thesisbench.contracts;

import java.util.List;

public record MemoryTransformRequest(
        Integer topN,
        List<MemoryTransformRecord> records
) {
}
