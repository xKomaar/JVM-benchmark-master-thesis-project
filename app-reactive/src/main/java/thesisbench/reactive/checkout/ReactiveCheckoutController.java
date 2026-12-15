package thesisbench.reactive.checkout;

import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import thesisbench.contracts.CheckoutRequest;
import thesisbench.contracts.CheckoutResponse;

@RestController
@Profile("dev")
@RequestMapping("/orders")
class ReactiveCheckoutController {

    private final ReactiveCheckoutService checkoutService;

    ReactiveCheckoutController(ReactiveCheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    Mono<CheckoutResponse> checkout(
            @Valid @RequestBody CheckoutRequest request,
            @RequestParam(value = "pricingDelayMs", required = false) Integer pricingDelayMs,
            @RequestParam(value = "inventoryDelayMs", required = false) Integer inventoryDelayMs,
            @RequestParam(value = "shippingDelayMs", required = false) Integer shippingDelayMs,
            @RequestParam(value = "pricingFailRate", required = false) Integer pricingFailRate,
            @RequestParam(value = "inventoryFailRate", required = false) Integer inventoryFailRate,
            @RequestParam(value = "shippingFailRate", required = false) Integer shippingFailRate,
            @RequestParam(value = "timeoutMs", required = false) Integer timeoutMs
    ) {
        return checkoutService.checkout(
                request,
                pricingDelayMs,
                inventoryDelayMs,
                shippingDelayMs,
                pricingFailRate,
                inventoryFailRate,
                shippingFailRate,
                timeoutMs
        );
    }
}
