package thesisbench.domain;

import java.math.BigDecimal;

public record AccountRecord(
        long id,
        String ownerName,
        String currency,
        String status,
        BigDecimal availableBalance
) {
}
