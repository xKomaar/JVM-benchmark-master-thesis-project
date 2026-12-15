package thesisbench.contracts;

import java.math.BigDecimal;
import java.time.Instant;

public record TransactionItemResponse(
        long id,
        String direction,
        BigDecimal amount,
        String title,
        Instant bookingTime
) {
}
