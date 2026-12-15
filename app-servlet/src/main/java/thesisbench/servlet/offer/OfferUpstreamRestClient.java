package thesisbench.servlet.offer;

import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.domain.OfferAggregateRequestParameters;
import thesisbench.domain.ServiceCallResult;

@Component
@Profile("dev")
class OfferUpstreamRestClient {

    private static final String PRICING = "pricing";
    private static final String INVENTORY = "inventory";
    private static final String SHIPPING = "shipping";
    private static final String RECOMMENDATIONS = "recommendations";

    private final String baseUrl;
    private final HttpClient httpClient;

    OfferUpstreamRestClient(
            HttpClient httpClient,
            @Value("${app.upstream.base-url}") String baseUrl
    ) {
        this.httpClient = httpClient;
        this.baseUrl = baseUrl;
    }

    ServiceCallResult<PricingResponse> pricing(OfferAggregateRequestParameters parameters) {
        return get(PRICING, "/mock/pricing", PricingResponse.class, parameters);
    }

    ServiceCallResult<InventoryResponse> inventory(OfferAggregateRequestParameters parameters) {
        return get(INVENTORY, "/mock/inventory", InventoryResponse.class, parameters);
    }

    ServiceCallResult<ShippingResponse> shipping(OfferAggregateRequestParameters parameters) {
        return get(SHIPPING, "/mock/shipping", ShippingResponse.class, parameters);
    }

    ServiceCallResult<RecommendationsResponse> recommendations(OfferAggregateRequestParameters parameters) {
        return get(RECOMMENDATIONS, "/mock/recommendations", RecommendationsResponse.class, parameters);
    }

    private <T> ServiceCallResult<T> get(
            String serviceName,
            String path,
            Class<T> responseType,
            OfferAggregateRequestParameters parameters
    ) {
        try {
            T response = createClient(parameters.timeoutMs())
                    .get()
                    .uri(UriComponentsBuilder.fromPath(path)
                            .queryParam("productId", parameters.productId())
                            .queryParam("delayMs", parameters.delayMs())
                            .queryParam("failRate", parameters.failRate())
                            .build(true)
                            .toUri())
                    .retrieve()
                    .body(responseType);

            return response != null
                    ? ServiceCallResult.success(serviceName, response)
                    : ServiceCallResult.failure(serviceName);
        }
        catch (RestClientException exception) {
            return ServiceCallResult.failure(serviceName);
        }
    }

    private RestClient createClient(int timeoutMs) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(timeoutMs);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }
}
