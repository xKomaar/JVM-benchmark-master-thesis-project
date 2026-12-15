package thesisbench.reactive.account;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import thesisbench.contracts.AccountSummaryResponse;
import thesisbench.scenarios.AccountSummaryAssembler;
import thesisbench.scenarios.DbDelayValidator;

@Service
@Profile("dev")
class ReactiveAccountSummaryService {

    private final ReactiveAccountSummaryRepository repository;
    private final AccountSummaryAssembler assembler = new AccountSummaryAssembler();

    ReactiveAccountSummaryService(ReactiveAccountSummaryRepository repository) {
        this.repository = repository;
    }

    Mono<AccountSummaryResponse> getSummary(long accountId, Integer delayMsValue) {
        int delayMs = validateDelay(delayMsValue);

        return repository.applyDelay(delayMs)
                .then(repository.findAccount(accountId)
                        .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"))))
                .flatMap(account -> repository.findAccountLimit(accountId)
                        .switchIfEmpty(Mono.error(new IllegalStateException("Account limit not found for accountId=" + accountId)))
                        .flatMap(accountLimit -> repository.findRecentTransactions(accountId)
                                .map(recentTransactions -> assembler.toResponse(account, accountLimit, recentTransactions, delayMs))));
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
