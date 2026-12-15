package thesisbench.contracts;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record MemoryTransformRecord(
        Long id,
        String category,
        String region,
        BigDecimal amount,
        Integer quantity,
        Boolean active,
        Instant eventTime,
        List<String> tags,
        Map<String, String> attributes
) {
}
