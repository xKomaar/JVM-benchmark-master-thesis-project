package thesisbench.servlet.account;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import thesisbench.contracts.AccountSummaryResponse;
import thesisbench.domain.AccountLimitRecord;
import thesisbench.domain.AccountRecord;
import thesisbench.domain.TransactionRecord;
import thesisbench.scenarios.AccountSummaryAssembler;
import thesisbench.scenarios.DbDelayValidator;

@Service
@Profile("dev")
class AccountSummaryService {

    private final AccountSummaryJdbcRepository repository;
    private final AccountSummaryAssembler assembler = new AccountSummaryAssembler();

    AccountSummaryService(AccountSummaryJdbcRepository repository) {
        this.repository = repository;
    }

    AccountSummaryResponse getSummary(long accountId, Integer delayMsValue) {
        int delayMs = validateDelay(delayMsValue);
        repository.applyDelay(delayMs);

        AccountRecord account = repository.findAccount(accountId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));

        AccountLimitRecord accountLimit = repository.findAccountLimit(accountId)
                .orElseThrow(() -> new IllegalStateException("Account limit not found for accountId=" + accountId));

        List<TransactionRecord> recentTransactions = repository.findRecentTransactions(accountId);
        return assembler.toResponse(account, accountLimit, recentTransactions, delayMs);
    }

    private int validateDelay(Integer delayMsValue) {
        try {
            return DbDelayValidator.validate(delayMsValue);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
