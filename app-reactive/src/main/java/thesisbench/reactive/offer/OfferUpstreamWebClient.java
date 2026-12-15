package thesisbench.reactive.offer;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.domain.OfferAggregateRequestParameters;
import thesisbench.domain.ServiceCallResult;
import reactor.core.publisher.Mono;

@Component
@Profile("dev")
class OfferUpstreamWebClient {

    private static final String PRICING = "pricing";
    private static final String INVENTORY = "inventory";
    private static final String SHIPPING = "shipping";
    private static final String RECOMMENDATIONS = "recommendations";

    private final WebClient.Builder webClientBuilder;
    private final HttpClient httpClient;
    private final String baseUrl;

    OfferUpstreamWebClient(
            WebClient.Builder webClientBuilder,
            HttpClient httpClient,
            @org.springframework.beans.factory.annotation.Value("${app.upstream.base-url}") String baseUrl
    ) {
        this.webClientBuilder = webClientBuilder;
        this.httpClient = httpClient;
        this.baseUrl = baseUrl;
    }

    Mono<ServiceCallResult<PricingResponse>> pricing(OfferAggregateRequestParameters parameters) {
        return get(PRICING, "/mock/pricing", PricingResponse.class, parameters);
    }

    Mono<ServiceCallResult<InventoryResponse>> inventory(OfferAggregateRequestParameters parameters) {
        return get(INVENTORY, "/mock/inventory", InventoryResponse.class, parameters);
    }

    Mono<ServiceCallResult<ShippingResponse>> shipping(OfferAggregateRequestParameters parameters) {
        return get(SHIPPING, "/mock/shipping", ShippingResponse.class, parameters);
    }

    Mono<ServiceCallResult<RecommendationsResponse>> recommendations(OfferAggregateRequestParameters parameters) {
        return get(RECOMMENDATIONS, "/mock/recommendations", RecommendationsResponse.class, parameters);
    }

    private <T> Mono<ServiceCallResult<T>> get(
            String serviceName,
            String path,
            Class<T> responseType,
            OfferAggregateRequestParameters parameters
    ) {
        return createClient(parameters.timeoutMs())
                .build()
                .get()
                .uri(uriBuilder -> uriBuilder.path(path)
                        .queryParam("productId", parameters.productId())
                        .queryParam("delayMs", parameters.delayMs())
                        .queryParam("failRate", parameters.failRate())
                        .build())
                .retrieve()
                .bodyToMono(responseType)
                .map(response -> ServiceCallResult.success(serviceName, response))
                .switchIfEmpty(Mono.just(ServiceCallResult.failure(serviceName)))
                .onErrorResume(exception -> Mono.just(ServiceCallResult.failure(serviceName)));
    }

    private WebClient.Builder createClient(int timeoutMs) {
        JdkClientHttpConnector connector = new JdkClientHttpConnector(httpClient);
        connector.setReadTimeout(Duration.ofMillis(timeoutMs));

        return webClientBuilder.clone()
                .baseUrl(baseUrl)
                .clientConnector(connector);
    }
}
