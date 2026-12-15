package thesisbench.reactive.checkout;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.scheduler.Scheduler;
import thesisbench.contracts.BulkInventoryItemResponse;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingItemResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.CheckoutRequest;
import thesisbench.contracts.CheckoutResponse;
import thesisbench.contracts.CheckoutUpstreamItemRequest;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;
import thesisbench.domain.CartItemRecord;
import thesisbench.domain.CartRecord;
import thesisbench.domain.CheckoutComputationService;
import thesisbench.domain.CheckoutPreparation;
import thesisbench.domain.CheckoutRequestParameters;
import thesisbench.domain.CheckoutUpstreamFailureType;
import thesisbench.domain.CheckoutUpstreamResult;
import thesisbench.domain.CustomerRecord;
import thesisbench.domain.HashComputationService;
import thesisbench.domain.InventoryCheckResult;
import thesisbench.domain.OrderItemRecord;
import thesisbench.domain.OrderRecord;
import thesisbench.domain.PricedCartLine;
import thesisbench.domain.ShippingQuote;
import thesisbench.scenarios.CheckoutAssembler;
import thesisbench.scenarios.CheckoutRequestValidator;

@Service
@Profile("dev")
class ReactiveCheckoutService {

    private final CheckoutAssembler checkoutAssembler =
            new CheckoutAssembler(new CheckoutComputationService(new HashComputationService()));

    private final ReactiveCheckoutRepository repository;
    private final CheckoutUpstreamWebClient upstreamClient;
    private final TransactionalOperator transactionalOperator;
    private final Scheduler reactiveWorkloadScheduler;
    private final int defaultTimeoutMs;
    private final String appMode;

    ReactiveCheckoutService(
            ReactiveCheckoutRepository repository,
            CheckoutUpstreamWebClient upstreamClient,
            TransactionalOperator transactionalOperator,
            @Qualifier("reactiveWorkloadScheduler") Scheduler reactiveWorkloadScheduler,
            @Value("${app.upstream.default-timeout-ms}") int defaultTimeoutMs,
            @Value("${app.mode}") String appMode
    ) {
        this.repository = repository;
        this.upstreamClient = upstreamClient;
        this.transactionalOperator = transactionalOperator;
        this.reactiveWorkloadScheduler = reactiveWorkloadScheduler;
        this.defaultTimeoutMs = defaultTimeoutMs;
        this.appMode = appMode;
    }

    Mono<CheckoutResponse> checkout(
            CheckoutRequest request,
            Integer pricingDelayMs,
            Integer inventoryDelayMs,
            Integer shippingDelayMs,
            Integer pricingFailRate,
            Integer inventoryFailRate,
            Integer shippingFailRate,
            Integer timeoutMs
    ) {
        CheckoutRequestParameters parameters;
        try {
            parameters = CheckoutRequestValidator.validate(
                    pricingDelayMs,
                    inventoryDelayMs,
                    shippingDelayMs,
                    pricingFailRate,
                    inventoryFailRate,
                    shippingFailRate,
                    timeoutMs,
                    defaultTimeoutMs
            );
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }

        Mono<CustomerRecord> customerMono = repository.findCustomer(request.customerId())
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found")));
        Mono<CartRecord> cartMono = repository.findCart(request.cartId())
                .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found")));

        return Mono.zip(customerMono, cartMono)
                .flatMap(tuple -> {
                    CustomerRecord customer = tuple.getT1();
                    CartRecord cart = tuple.getT2();

                    if (cart.customerId() != customer.id()) {
                        return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found"));
                    }
                    if (!"OPEN".equals(cart.status())) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Cart is not OPEN"));
                    }

                    return repository.findCartItems(cart.id())
                            .flatMap(cartItems -> checkoutWithCart(request, parameters, customer, cart, cartItems));
                });
    }

    private Mono<CheckoutResponse> checkoutWithCart(
            CheckoutRequest request,
            CheckoutRequestParameters parameters,
            CustomerRecord customer,
            CartRecord cart,
            List<CartItemRecord> cartItems
    ) {
        if (cartItems.isEmpty()) {
            return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Cart is empty"));
        }

        List<CheckoutUpstreamItemRequest> upstreamItems = toUpstreamItems(cartItems);
        Mono<CheckoutUpstreamResult<BulkPricingResponse>> pricingMono = upstreamClient.pricing(
                new BulkPricingRequest(request.currency(), upstreamItems, parameters.pricingDelayMs(), parameters.pricingFailRate()),
                parameters.timeoutMs()
        );
        Mono<CheckoutUpstreamResult<BulkInventoryResponse>> inventoryMono = upstreamClient.inventory(
                new BulkInventoryRequest(upstreamItems, parameters.inventoryDelayMs(), parameters.inventoryFailRate()),
                parameters.timeoutMs()
        );

        return Mono.zip(pricingMono, inventoryMono)
                .flatMap(tuple -> {
                    CheckoutUpstreamResult<BulkPricingResponse> pricingResult = tuple.getT1();
                    CheckoutUpstreamResult<BulkInventoryResponse> inventoryResult = tuple.getT2();

                    ResponseStatusException upstreamFailure = toUpstreamFailure(pricingResult);
                    if (upstreamFailure != null) {
                        return Mono.error(upstreamFailure);
                    }

                    upstreamFailure = toUpstreamFailure(inventoryResult);
                    if (upstreamFailure != null) {
                        return Mono.error(upstreamFailure);
                    }

                    List<PricedCartLine> pricedLines = toPricedLines(cartItems, pricingResult.value());
                    List<InventoryCheckResult> inventoryChecks = toInventoryChecks(inventoryResult.value());
                    List<String> unavailableProducts = checkoutAssembler.findUnavailableProductIds(cartItems, inventoryChecks);
                    if (!unavailableProducts.isEmpty()) {
                        return Mono.error(new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "Inventory unavailable for products: " + String.join(",", unavailableProducts)
                        ));
                    }

                    return upstreamClient.shipping(
                                    new ShippingQuoteRequest(
                                            customer.region(),
                                            checkoutAssembler.calculateItemCount(cartItems),
                                            checkoutAssembler.calculateSubtotal(pricedLines),
                                            parameters.shippingDelayMs(),
                                            parameters.shippingFailRate()
                                    ),
                                    parameters.timeoutMs()
                            )
                            .flatMap(shippingResult -> finishCheckout(
                                    request,
                                    customer,
                                    cart,
                                    cartItems,
                                    pricedLines,
                                    inventoryChecks,
                                    shippingResult
                            ));
                });
    }

    private Mono<CheckoutResponse> finishCheckout(
            CheckoutRequest request,
            CustomerRecord customer,
            CartRecord cart,
            List<CartItemRecord> cartItems,
            List<PricedCartLine> pricedLines,
            List<InventoryCheckResult> inventoryChecks,
            CheckoutUpstreamResult<ShippingQuoteResponse> shippingResult
    ) {
        ResponseStatusException upstreamFailure = toUpstreamFailure(shippingResult);
        if (upstreamFailure != null) {
            return Mono.error(upstreamFailure);
        }

        return Mono.fromCallable(() -> checkoutAssembler.prepare(
                        customer.id(),
                        cart.id(),
                        request.currency(),
                        cartItems,
                        pricedLines,
                        inventoryChecks,
                        toShippingQuote(shippingResult.value())
                ))
                .subscribeOn(reactiveWorkloadScheduler)
                .flatMap(preparation -> repository.nextOrderId()
                        .flatMap(orderId -> persistCheckout(customer, cart, request, preparation, orderId)));
    }

    private Mono<CheckoutResponse> persistCheckout(
            CustomerRecord customer,
            CartRecord cart,
            CheckoutRequest request,
            CheckoutPreparation preparation,
            long orderId
    ) {
        OrderRecord order = checkoutAssembler.toOrderRecord(
                orderId,
                customer.id(),
                cart.id(),
                request.currency(),
                preparation
        );
        List<OrderItemRecord> orderItems = checkoutAssembler.toOrderItems(orderId, preparation);

        Mono<CheckoutResponse> writeFlow = repository.markCartCheckedOutIfOpen(cart.id())
                .flatMap(cartUpdated -> {
                    if (!cartUpdated) {
                        return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT, "Cart is not OPEN"));
                    }

                    return repository.insertOrder(order)
                            .then(repository.insertOrderItems(orderItems))
                            .thenReturn(checkoutAssembler.toResponse(order, orderItems, appMode));
                });

        return transactionalOperator.transactional(writeFlow);
    }

    private ResponseStatusException toUpstreamFailure(CheckoutUpstreamResult<?> result) {
        if (result.success()) {
            return null;
        }

        if (result.failureType() == CheckoutUpstreamFailureType.TIMEOUT) {
            return new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Upstream timeout: " + result.serviceName());
        }

        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Upstream failure: " + result.serviceName());
    }

    private List<CheckoutUpstreamItemRequest> toUpstreamItems(List<CartItemRecord> cartItems) {
        return cartItems.stream()
                .map(item -> new CheckoutUpstreamItemRequest(item.productId(), item.quantity()))
                .toList();
    }

    private List<PricedCartLine> toPricedLines(List<CartItemRecord> cartItems, BulkPricingResponse response) {
        if (response == null || response.items() == null || response.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Empty pricing response");
        }

        Map<String, Integer> quantitiesByProductId = cartItems.stream()
                .collect(java.util.stream.Collectors.toMap(CartItemRecord::productId, CartItemRecord::quantity));

        return response.items().stream()
                .map(item -> toPricedLine(item, quantitiesByProductId))
                .toList();
    }

    private PricedCartLine toPricedLine(BulkPricingItemResponse item, Map<String, Integer> quantitiesByProductId) {
        Integer quantity = quantitiesByProductId.get(item.productId());
        if (quantity == null || item.unitPrice() == null || item.lineTotal() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid pricing response");
        }

        return new PricedCartLine(item.productId(), quantity, item.unitPrice(), item.lineTotal());
    }

    private List<InventoryCheckResult> toInventoryChecks(BulkInventoryResponse response) {
        if (response == null || response.items() == null || response.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Empty inventory response");
        }

        return response.items().stream()
                .map(this::toInventoryCheck)
                .toList();
    }

    private InventoryCheckResult toInventoryCheck(BulkInventoryItemResponse item) {
        return new InventoryCheckResult(item.productId(), item.available(), item.availableQuantity());
    }

    private ShippingQuote toShippingQuote(ShippingQuoteResponse response) {
        if (response == null || response.method() == null || response.cost() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Invalid shipping response");
        }

        return new ShippingQuote(response.method(), response.estimatedDays(), response.cost());
    }
}
