package thesisbench.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionRecord(
        long id,
        long accountId,
        String direction,
        BigDecimal amount,
        String title,
        Instant bookingTime
) {
}
