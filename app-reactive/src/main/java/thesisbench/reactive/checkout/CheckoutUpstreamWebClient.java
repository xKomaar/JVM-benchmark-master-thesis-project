package thesisbench.reactive.checkout;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;
import thesisbench.domain.CheckoutUpstreamResult;

@Component
@Profile("dev")
class CheckoutUpstreamWebClient {

    private static final String PRICING = "pricing";
    private static final String INVENTORY = "inventory";
    private static final String SHIPPING = "shipping";

    private final WebClient.Builder webClientBuilder;
    private final HttpClient httpClient;
    private final String baseUrl;

    CheckoutUpstreamWebClient(
            WebClient.Builder webClientBuilder,
            HttpClient httpClient,
            @Value("${app.upstream.base-url}") String baseUrl
    ) {
        this.webClientBuilder = webClientBuilder;
        this.httpClient = httpClient;
        this.baseUrl = baseUrl;
    }

    Mono<CheckoutUpstreamResult<BulkPricingResponse>> pricing(BulkPricingRequest request, int timeoutMs) {
        return post(PRICING, "/mock/pricing/bulk", request, BulkPricingResponse.class, timeoutMs);
    }

    Mono<CheckoutUpstreamResult<BulkInventoryResponse>> inventory(BulkInventoryRequest request, int timeoutMs) {
        return post(INVENTORY, "/mock/inventory/bulk", request, BulkInventoryResponse.class, timeoutMs);
    }

    Mono<CheckoutUpstreamResult<ShippingQuoteResponse>> shipping(ShippingQuoteRequest request, int timeoutMs) {
        return post(SHIPPING, "/mock/shipping/quote", request, ShippingQuoteResponse.class, timeoutMs);
    }

    private <T> Mono<CheckoutUpstreamResult<T>> post(
            String serviceName,
            String path,
            Object request,
            Class<T> responseType,
            int timeoutMs
    ) {
        return createClient(timeoutMs)
                .build()
                .post()
                .uri(path)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(responseType)
                .map(response -> CheckoutUpstreamResult.success(serviceName, response))
                .switchIfEmpty(Mono.just(CheckoutUpstreamResult.badGateway(serviceName)))
                .onErrorResume(exception -> Mono.just(mapFailure(serviceName, exception)));
    }

    private WebClient.Builder createClient(int timeoutMs) {
        JdkClientHttpConnector connector = new JdkClientHttpConnector(httpClient);
        connector.setReadTimeout(Duration.ofMillis(timeoutMs));

        return webClientBuilder.clone()
                .baseUrl(baseUrl)
                .clientConnector(connector);
    }

    private <T> CheckoutUpstreamResult<T> mapFailure(String serviceName, Throwable throwable) {
        return isTimeout(throwable)
                ? CheckoutUpstreamResult.timeout(serviceName)
                : CheckoutUpstreamResult.badGateway(serviceName);
    }

    private boolean isTimeout(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof HttpTimeoutException) {
                return true;
            }
            if (current.getMessage() != null && current.getMessage().toLowerCase().contains("timed out")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
