package thesisbench.reactive.account;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;
import thesisbench.domain.AccountLimitRecord;
import thesisbench.domain.AccountRecord;
import thesisbench.domain.TransactionRecord;

@Repository
@Profile("dev")
class ReactiveAccountSummaryRepository {

    private static final int RECENT_TRANSACTION_LIMIT = 20;

    private final DatabaseClient databaseClient;

    ReactiveAccountSummaryRepository(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    Mono<AccountRecord> findAccount(long accountId) {
        return databaseClient.sql("""
                        SELECT id, owner_name, currency, status, available_balance
                        FROM accounts
                        WHERE id = :accountId
                        """)
                .bind("accountId", accountId)
                .map((row, metadata) -> new AccountRecord(
                        row.get("id", Long.class),
                        row.get("owner_name", String.class),
                        row.get("currency", String.class),
                        row.get("status", String.class),
                        row.get("available_balance", java.math.BigDecimal.class)
                ))
                .one();
    }

    Mono<AccountLimitRecord> findAccountLimit(long accountId) {
        return databaseClient.sql("""
                        SELECT account_id, daily_limit, monthly_limit
                        FROM account_limits
                        WHERE account_id = :accountId
                        """)
                .bind("accountId", accountId)
                .map((row, metadata) -> new AccountLimitRecord(
                        row.get("account_id", Long.class),
                        row.get("daily_limit", java.math.BigDecimal.class),
                        row.get("monthly_limit", java.math.BigDecimal.class)
                ))
                .one();
    }

    Mono<List<TransactionRecord>> findRecentTransactions(long accountId) {
        return databaseClient.sql("""
                        SELECT id, account_id, direction, amount, title, booking_time
                        FROM transactions
                        WHERE account_id = :accountId
                        ORDER BY booking_time DESC
                        LIMIT :limit
                        """)
                .bind("accountId", accountId)
                .bind("limit", RECENT_TRANSACTION_LIMIT)
                .map((row, metadata) -> {
                    OffsetDateTime bookingTime = row.get("booking_time", OffsetDateTime.class);
                    return new TransactionRecord(
                            row.get("id", Long.class),
                            row.get("account_id", Long.class),
                            row.get("direction", String.class),
                            row.get("amount", java.math.BigDecimal.class),
                            row.get("title", String.class),
                            bookingTime.toInstant()
                    );
                })
                .all()
                .collectList();
    }

    Mono<Void> applyDelay(int delayMs) {
        if (delayMs == 0) {
            return Mono.empty();
        }

        return databaseClient.sql("""
                        SELECT 1
                        FROM (
                            SELECT pg_sleep(CAST(:delayMs AS double precision) / 1000.0)
                        ) AS delay
                        """)
                .bind("delayMs", delayMs)
                .map((row, metadata) -> row.get(0, Integer.class))
                .one()
                .then();
    }
}
