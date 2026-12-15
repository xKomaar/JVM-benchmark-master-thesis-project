package thesisbench.scenarios;

import java.math.BigDecimal;
import java.util.List;
import thesisbench.contracts.AccountSummaryResponse;
import thesisbench.contracts.TransactionItemResponse;
import thesisbench.domain.AccountLimitRecord;
import thesisbench.domain.AccountRecord;
import thesisbench.domain.TransactionRecord;

public class AccountSummaryAssembler {

    public AccountSummaryResponse toResponse(
            AccountRecord account,
            AccountLimitRecord accountLimit,
            List<TransactionRecord> recentTransactions,
            int dbDelayMs
    ) {
        List<TransactionItemResponse> transactionItems = recentTransactions.stream()
                .map(this::toTransactionItem)
                .toList();

        return new AccountSummaryResponse(
                account.id(),
                account.ownerName(),
                account.currency(),
                account.status(),
                account.availableBalance(),
                accountLimit.dailyLimit(),
                accountLimit.monthlyLimit(),
                totalIncomingLast20(recentTransactions),
                totalOutgoingLast20(recentTransactions),
                transactionItems,
                dbDelayMs
        );
    }

    public BigDecimal totalIncomingLast20(List<TransactionRecord> recentTransactions) {
        return sumByDirection(recentTransactions, "INCOMING");
    }

    public BigDecimal totalOutgoingLast20(List<TransactionRecord> recentTransactions) {
        return sumByDirection(recentTransactions, "OUTGOING");
    }

    private TransactionItemResponse toTransactionItem(TransactionRecord transaction) {
        return new TransactionItemResponse(
                transaction.id(),
                transaction.direction(),
                transaction.amount(),
                transaction.title(),
                transaction.bookingTime()
        );
    }

    private BigDecimal sumByDirection(List<TransactionRecord> recentTransactions, String direction) {
        return recentTransactions.stream()
                .filter(transaction -> direction.equals(transaction.direction()))
                .map(TransactionRecord::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
