package thesisbench.upstreammock;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.CheckoutUpstreamItemRequest;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;

@Service
class UpstreamMockService {

    private static final String PRICING = "pricing";
    private static final String INVENTORY = "inventory";
    private static final String SHIPPING = "shipping";
    private static final String RECOMMENDATIONS = "recommendations";
    private static final String PRICING_BULK = "pricing-bulk";
    private static final String INVENTORY_BULK = "inventory-bulk";
    private static final String SHIPPING_QUOTE = "shipping-quote";

    private final UpstreamMockDataFactory dataFactory;

    UpstreamMockService(UpstreamMockDataFactory dataFactory) {
        this.dataFactory = dataFactory;
    }

    Mono<PricingResponse> pricing(String productId, Integer delayMs, Integer failRate) {
        RequestParameters parameters = validateAndPrepare(productId, delayMs, failRate);
        return serve(
                parameters,
                singleFailureKey(PRICING, parameters.productId()),
                () -> dataFactory.pricing(parameters.productId())
        );
    }

    Mono<InventoryResponse> inventory(String productId, Integer delayMs, Integer failRate) {
        RequestParameters parameters = validateAndPrepare(productId, delayMs, failRate);
        return serve(
                parameters,
                singleFailureKey(INVENTORY, parameters.productId()),
                () -> dataFactory.inventory(parameters.productId())
        );
    }

    Mono<ShippingResponse> shipping(String productId, Integer delayMs, Integer failRate) {
        RequestParameters parameters = validateAndPrepare(productId, delayMs, failRate);
        return serve(
                parameters,
                singleFailureKey(SHIPPING, parameters.productId()),
                () -> dataFactory.shipping(parameters.productId())
        );
    }

    Mono<RecommendationsResponse> recommendations(String productId, Integer delayMs, Integer failRate) {
        RequestParameters parameters = validateAndPrepare(productId, delayMs, failRate);
        return serve(
                parameters,
                singleFailureKey(RECOMMENDATIONS, parameters.productId()),
                () -> dataFactory.recommendations(parameters.productId())
        );
    }

    Mono<BulkPricingResponse> bulkPricing(BulkPricingRequest request) {
        BulkPricingRequest validatedRequest = validateBulkPricingRequest(request);
        return serve(
                new RequestParameters(PRICING_BULK, validatedRequest.delayMs(), validatedRequest.failRate()),
                bulkPricingFailureKey(validatedRequest),
                () -> dataFactory.bulkPricing(validatedRequest)
        );
    }

    Mono<BulkInventoryResponse> bulkInventory(BulkInventoryRequest request) {
        BulkInventoryRequest validatedRequest = validateBulkInventoryRequest(request);
        return serve(
                new RequestParameters(INVENTORY_BULK, validatedRequest.delayMs(), validatedRequest.failRate()),
                bulkInventoryFailureKey(validatedRequest),
                () -> dataFactory.bulkInventory(validatedRequest)
        );
    }

    Mono<ShippingQuoteResponse> shippingQuote(ShippingQuoteRequest request) {
        ShippingQuoteRequest validatedRequest = validateShippingQuoteRequest(request);
        return serve(
                new RequestParameters(SHIPPING_QUOTE, validatedRequest.delayMs(), validatedRequest.failRate()),
                shippingQuoteFailureKey(validatedRequest),
                () -> dataFactory.shippingQuote(validatedRequest)
        );
    }

    private RequestParameters validateAndPrepare(String productId, Integer delayMs, Integer failRate) {
        try {
            return new RequestParameters(
                    MockRequestValidator.validateProductId(productId),
                    MockRequestValidator.validateDelayMs(delayMs),
                    MockRequestValidator.validateFailRate(failRate)
            );
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private <T> Mono<T> serve(
            RequestParameters parameters,
            String failureKey,
            ResponseFactory<T> responseFactory
    ) {
        return delayed(parameters.delayMs())
                .then(Mono.defer(() -> {
                    maybeFail(parameters.failRate(), failureKey);
                    return Mono.fromSupplier(responseFactory::create);
                }));
    }

    private Mono<Long> delayed(int delayMs) {
        if (delayMs == 0) {
            return Mono.just(0L);
        }
        return Mono.delay(Duration.ofMillis(delayMs));
    }

    // Keep fail injection reproducible: the same normalized request always lands
    // in the same 0..99 bucket, so reruns with the same failRate behave identically.
    private void maybeFail(int failRate, String failureKey) {
        if (failRate == 0) {
            return;
        }

        if (Math.floorMod(failureKey.hashCode(), 100) < failRate) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Forced upstream failure");
        }
    }

    private String singleFailureKey(String serviceName, String productId) {
        return serviceName + "|" + productId;
    }

    private String bulkPricingFailureKey(BulkPricingRequest request) {
        return PRICING_BULK + "|" + request.currency() + "|" + itemsFailureKey(request.items());
    }

    private String bulkInventoryFailureKey(BulkInventoryRequest request) {
        return INVENTORY_BULK + "|" + itemsFailureKey(request.items());
    }

    private String shippingQuoteFailureKey(ShippingQuoteRequest request) {
        return SHIPPING_QUOTE
                + "|"
                + request.region()
                + "|"
                + request.itemCount()
                + "|"
                + request.subtotal().toPlainString();
    }

    private String itemsFailureKey(List<CheckoutUpstreamItemRequest> items) {
        List<String> normalizedItems = new ArrayList<>(items.size());
        for (CheckoutUpstreamItemRequest item : items) {
            normalizedItems.add(item.productId() + ":" + item.quantity());
        }
        normalizedItems.sort(String::compareTo);
        return String.join(",", normalizedItems);
    }

    private record RequestParameters(String productId, int delayMs, int failRate) {
    }

    private BulkPricingRequest validateBulkPricingRequest(BulkPricingRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request must not be null");
        }

        try {
            validateItems(request.items());
            return new BulkPricingRequest(
                    MockRequestValidator.validateRequiredText("currency", request.currency()),
                    request.items(),
                    MockRequestValidator.validateDelayMs(request.delayMs()),
                    MockRequestValidator.validateFailRate(request.failRate())
            );
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private BulkInventoryRequest validateBulkInventoryRequest(BulkInventoryRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request must not be null");
        }

        try {
            validateItems(request.items());
            return new BulkInventoryRequest(
                    request.items(),
                    MockRequestValidator.validateDelayMs(request.delayMs()),
                    MockRequestValidator.validateFailRate(request.failRate())
            );
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private ShippingQuoteRequest validateShippingQuoteRequest(ShippingQuoteRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "request must not be null");
        }

        try {
            if (request.itemCount() <= 0) {
                throw new IllegalArgumentException("itemCount must be > 0");
            }
            if (request.subtotal() == null) {
                throw new IllegalArgumentException("subtotal must not be null");
            }
            return new ShippingQuoteRequest(
                    MockRequestValidator.validateRequiredText("region", request.region()),
                    request.itemCount(),
                    request.subtotal(),
                    MockRequestValidator.validateDelayMs(request.delayMs()),
                    MockRequestValidator.validateFailRate(request.failRate())
            );
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }

    private void validateItems(java.util.List<CheckoutUpstreamItemRequest> items) {
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("items must not be empty");
        }

        for (CheckoutUpstreamItemRequest item : items) {
            if (item == null) {
                throw new IllegalArgumentException("item must not be null");
            }
            MockRequestValidator.validateProductId(item.productId());
            if (item.quantity() <= 0) {
                throw new IllegalArgumentException("item.quantity must be > 0");
            }
        }
    }

    @FunctionalInterface
    private interface ResponseFactory<T> {
        T create();
    }
}
