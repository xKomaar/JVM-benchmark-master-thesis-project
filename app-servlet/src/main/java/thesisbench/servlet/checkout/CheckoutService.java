package thesisbench.servlet.checkout;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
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
class CheckoutService {

    private static final String PRICING = "pricing";
    private static final String INVENTORY = "inventory";

    private final CheckoutAssembler checkoutAssembler =
            new CheckoutAssembler(new CheckoutComputationService(new HashComputationService()));

    private final CheckoutJdbcRepository repository;
    private final CheckoutWriteService checkoutWriteService;
    private final CheckoutUpstreamRestClient upstreamClient;
    private final ExecutorService upstreamFanoutExecutor;
    private final int defaultTimeoutMs;
    private final String appMode;

    CheckoutService(
            CheckoutJdbcRepository repository,
            CheckoutWriteService checkoutWriteService,
            CheckoutUpstreamRestClient upstreamClient,
            @Qualifier("upstreamFanoutExecutor") ExecutorService upstreamFanoutExecutor,
            @Value("${app.upstream.default-timeout-ms}") int defaultTimeoutMs,
            @Value("${app.mode}") String appMode
    ) {
        this.repository = repository;
        this.checkoutWriteService = checkoutWriteService;
        this.upstreamClient = upstreamClient;
        this.upstreamFanoutExecutor = upstreamFanoutExecutor;
        this.defaultTimeoutMs = defaultTimeoutMs;
        this.appMode = appMode;
    }

    CheckoutResponse checkout(
            CheckoutRequest request,
            Integer pricingDelayMs,
            Integer inventoryDelayMs,
            Integer shippingDelayMs,
            Integer pricingFailRate,
            Integer inventoryFailRate,
            Integer shippingFailRate,
            Integer timeoutMs
    ) {
        try {
            CheckoutRequestParameters parameters = CheckoutRequestValidator.validate(
                    pricingDelayMs,
                    inventoryDelayMs,
                    shippingDelayMs,
                    pricingFailRate,
                    inventoryFailRate,
                    shippingFailRate,
                    timeoutMs,
                    defaultTimeoutMs
            );

            CustomerRecord customer = repository.findCustomer(request.customerId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer not found"));
            CartRecord cart = repository.findCart(request.cartId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found"));

            if (cart.customerId() != customer.id()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart not found");
            }
            if (!"OPEN".equals(cart.status())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Cart is not OPEN");
            }

            List<CartItemRecord> cartItems = repository.findCartItems(cart.id());
            if (cartItems.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Cart is empty");
            }

            List<CheckoutUpstreamItemRequest> upstreamItems = toUpstreamItems(cartItems);
            Future<CheckoutUpstreamResult<BulkPricingResponse>> pricingFuture = upstreamFanoutExecutor.submit(() -> upstreamClient.pricing(
                    new BulkPricingRequest(request.currency(), upstreamItems, parameters.pricingDelayMs(), parameters.pricingFailRate()),
                    parameters.timeoutMs()
            ));
            Future<CheckoutUpstreamResult<BulkInventoryResponse>> inventoryFuture = upstreamFanoutExecutor.submit(() -> upstreamClient.inventory(
                    new BulkInventoryRequest(upstreamItems, parameters.inventoryDelayMs(), parameters.inventoryFailRate()),
                    parameters.timeoutMs()
            ));

            CheckoutUpstreamResult<BulkPricingResponse> pricingResult = await(PRICING, pricingFuture);
            CheckoutUpstreamResult<BulkInventoryResponse> inventoryResult = await(INVENTORY, inventoryFuture);
            ensureSuccess(pricingResult);
            ensureSuccess(inventoryResult);

            List<PricedCartLine> pricedLines = toPricedLines(cartItems, pricingResult.value());
            List<InventoryCheckResult> inventoryChecks = toInventoryChecks(inventoryResult.value());
            List<String> unavailableProducts = checkoutAssembler.findUnavailableProductIds(cartItems, inventoryChecks);
            if (!unavailableProducts.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Inventory unavailable for products: " + String.join(",", unavailableProducts)
                );
            }

            CheckoutUpstreamResult<ShippingQuoteResponse> shippingResult = upstreamClient.shipping(
                    new ShippingQuoteRequest(
                            customer.region(),
                            checkoutAssembler.calculateItemCount(cartItems),
                            checkoutAssembler.calculateSubtotal(pricedLines),
                            parameters.shippingDelayMs(),
                            parameters.shippingFailRate()
                    ),
                    parameters.timeoutMs()
            );
            ensureSuccess(shippingResult);

            CheckoutPreparation preparation = checkoutAssembler.prepare(
                    customer.id(),
                    cart.id(),
                    request.currency(),
                    cartItems,
                    pricedLines,
                    inventoryChecks,
                    toShippingQuote(shippingResult.value())
            );

            long orderId = repository.nextOrderId();
            OrderRecord order = checkoutAssembler.toOrderRecord(
                    orderId,
                    customer.id(),
                    cart.id(),
                    request.currency(),
                    preparation
            );
            List<OrderItemRecord> orderItems = checkoutAssembler.toOrderItems(orderId, preparation);

            checkoutWriteService.persist(order, orderItems, cart.id());
            return checkoutAssembler.toResponse(order, orderItems, appMode);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private <T> CheckoutUpstreamResult<T> await(String serviceName, Future<CheckoutUpstreamResult<T>> future) {
        try {
            return future.get();
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return CheckoutUpstreamResult.timeout(serviceName);
        }
        catch (ExecutionException exception) {
            return CheckoutUpstreamResult.badGateway(serviceName);
        }
    }

    private void ensureSuccess(CheckoutUpstreamResult<?> result) {
        if (result.success()) {
            return;
        }

        if (result.failureType() == CheckoutUpstreamFailureType.TIMEOUT) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Upstream timeout: " + result.serviceName());
        }

        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Upstream failure: " + result.serviceName());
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

        return new PricedCartLine(
                item.productId(),
                quantity,
                item.unitPrice(),
                item.lineTotal()
        );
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
