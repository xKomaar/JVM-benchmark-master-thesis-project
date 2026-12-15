package thesisbench.reactive.account;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import thesisbench.contracts.AccountSummaryResponse;

@RestController
@Profile("dev")
@RequestMapping("/accounts")
class ReactiveAccountSummaryController {

    private final ReactiveAccountSummaryService accountSummaryService;

    ReactiveAccountSummaryController(ReactiveAccountSummaryService accountSummaryService) {
        this.accountSummaryService = accountSummaryService;
    }

    @GetMapping("/{id}/summary")
    Mono<AccountSummaryResponse> accountSummary(
            @PathVariable("id") long accountId,
            @RequestParam(value = "delayMs", required = false) Integer delayMs
    ) {
        return accountSummaryService.getSummary(accountId, delayMs);
    }
}
