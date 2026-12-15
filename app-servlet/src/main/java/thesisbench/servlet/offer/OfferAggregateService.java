package thesisbench.servlet.offer;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import thesisbench.contracts.OfferAggregateResponse;
import thesisbench.domain.OfferAggregateRequestParameters;
import thesisbench.scenarios.OfferAggregateAssembler;
import thesisbench.scenarios.OfferAggregateRequestValidator;

@Service
@Profile("dev")
class OfferAggregateService {

    private final OfferUpstreamRestClient upstreamRestClient;
    private final OfferAggregateAssembler assembler = new OfferAggregateAssembler();
    private final ExecutorService upstreamFanoutExecutor;
    private final int defaultTimeoutMs;

    OfferAggregateService(
            OfferUpstreamRestClient upstreamRestClient,
            @Qualifier("upstreamFanoutExecutor") ExecutorService upstreamFanoutExecutor,
            @org.springframework.beans.factory.annotation.Value("${app.upstream.default-timeout-ms}") int defaultTimeoutMs
    ) {
        this.upstreamRestClient = upstreamRestClient;
        this.upstreamFanoutExecutor = upstreamFanoutExecutor;
        this.defaultTimeoutMs = defaultTimeoutMs;
    }

    OfferAggregateResponse aggregate(
            String productId,
            Integer delayMs,
            Integer failRate,
            Integer timeoutMs
    ) {
        OfferAggregateRequestParameters parameters = validate(productId, delayMs, failRate, timeoutMs);
        Future<thesisbench.domain.ServiceCallResult<thesisbench.contracts.PricingResponse>> pricingFuture =
                upstreamFanoutExecutor.submit(() -> upstreamRestClient.pricing(parameters));
        Future<thesisbench.domain.ServiceCallResult<thesisbench.contracts.InventoryResponse>> inventoryFuture =
                upstreamFanoutExecutor.submit(() -> upstreamRestClient.inventory(parameters));
        Future<thesisbench.domain.ServiceCallResult<thesisbench.contracts.ShippingResponse>> shippingFuture =
                upstreamFanoutExecutor.submit(() -> upstreamRestClient.shipping(parameters));
        Future<thesisbench.domain.ServiceCallResult<thesisbench.contracts.RecommendationsResponse>> recommendationsFuture =
                upstreamFanoutExecutor.submit(() -> upstreamRestClient.recommendations(parameters));

        return assembler.toResponse(
                parameters.productId(),
                await("pricing", pricingFuture),
                await("inventory", inventoryFuture),
                await("shipping", shippingFuture),
                await("recommendations", recommendationsFuture)
        );
    }

    private <T> thesisbench.domain.ServiceCallResult<T> await(String serviceName, Future<thesisbench.domain.ServiceCallResult<T>> future) {
        try {
            return future.get();
        }
        catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return thesisbench.domain.ServiceCallResult.failure(serviceName);
        }
        catch (ExecutionException exception) {
            return thesisbench.domain.ServiceCallResult.failure(serviceName);
        }
    }

    private OfferAggregateRequestParameters validate(
            String productId,
            Integer delayMs,
            Integer failRate,
            Integer timeoutMs
    ) {
        try {
            return OfferAggregateRequestValidator.validate(productId, delayMs, failRate, timeoutMs, defaultTimeoutMs);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
