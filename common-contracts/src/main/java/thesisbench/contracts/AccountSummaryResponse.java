package thesisbench.contracts;

import java.math.BigDecimal;
import java.util.List;

public record AccountSummaryResponse(
        long accountId,
        String ownerName,
        String currency,
        String status,
        BigDecimal availableBalance,
        BigDecimal dailyLimit,
        BigDecimal monthlyLimit,
        BigDecimal totalIncomingLast20,
        BigDecimal totalOutgoingLast20,
        List<TransactionItemResponse> recentTransactions,
        int dbDelayMs
) {
}
