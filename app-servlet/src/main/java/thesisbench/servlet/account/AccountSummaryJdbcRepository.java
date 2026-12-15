package thesisbench.servlet.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import thesisbench.domain.AccountLimitRecord;
import thesisbench.domain.AccountRecord;
import thesisbench.domain.TransactionRecord;

@Repository
@Profile("dev")
class AccountSummaryJdbcRepository {

    private static final int RECENT_TRANSACTION_LIMIT = 20;

    private final JdbcClient jdbcClient;

    AccountSummaryJdbcRepository(DataSource dataSource) {
        this.jdbcClient = JdbcClient.create(dataSource);
    }

    Optional<AccountRecord> findAccount(long accountId) {
        return jdbcClient.sql("""
                        SELECT id, owner_name, currency, status, available_balance
                        FROM accounts
                        WHERE id = :accountId
                        """)
                .param("accountId", accountId)
                .query(this::mapAccount)
                .optional();
    }

    Optional<AccountLimitRecord> findAccountLimit(long accountId) {
        return jdbcClient.sql("""
                        SELECT account_id, daily_limit, monthly_limit
                        FROM account_limits
                        WHERE account_id = :accountId
                        """)
                .param("accountId", accountId)
                .query(this::mapAccountLimit)
                .optional();
    }

    List<TransactionRecord> findRecentTransactions(long accountId) {
        return jdbcClient.sql("""
                        SELECT id, account_id, direction, amount, title, booking_time
                        FROM transactions
                        WHERE account_id = :accountId
                        ORDER BY booking_time DESC
                        LIMIT :limit
                        """)
                .param("accountId", accountId)
                .param("limit", RECENT_TRANSACTION_LIMIT)
                .query(this::mapTransaction)
                .list();
    }

    void applyDelay(int delayMs) {
        if (delayMs == 0) {
            return;
        }

        jdbcClient.sql("""
                        SELECT 1
                        FROM (
                            SELECT pg_sleep(CAST(:delayMs AS double precision) / 1000.0)
                        ) AS delay
                        """)
                .param("delayMs", delayMs)
                .query((resultSet, rowNum) -> resultSet.getInt(1))
                .single();
    }

    private AccountRecord mapAccount(ResultSet resultSet, int rowNum) throws SQLException {
        return new AccountRecord(
                resultSet.getLong("id"),
                resultSet.getString("owner_name"),
                resultSet.getString("currency"),
                resultSet.getString("status"),
                resultSet.getBigDecimal("available_balance")
        );
    }

    private AccountLimitRecord mapAccountLimit(ResultSet resultSet, int rowNum) throws SQLException {
        return new AccountLimitRecord(
                resultSet.getLong("account_id"),
                resultSet.getBigDecimal("daily_limit"),
                resultSet.getBigDecimal("monthly_limit")
        );
    }

    private TransactionRecord mapTransaction(ResultSet resultSet, int rowNum) throws SQLException {
        OffsetDateTime bookingTime = resultSet.getObject("booking_time", OffsetDateTime.class);
        return new TransactionRecord(
                resultSet.getLong("id"),
                resultSet.getLong("account_id"),
                resultSet.getString("direction"),
                resultSet.getBigDecimal("amount"),
                resultSet.getString("title"),
                bookingTime.toInstant()
        );
    }
}
