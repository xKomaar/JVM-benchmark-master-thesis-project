package thesisbench.domain;

import java.math.BigDecimal;

public record AccountLimitRecord(
        long accountId,
        BigDecimal dailyLimit,
        BigDecimal monthlyLimit
) {
}
