package thesisbench.servlet.checkout;

import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.net.SocketTimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;
import thesisbench.domain.CheckoutUpstreamResult;

@Component
@Profile("dev")
class CheckoutUpstreamRestClient {

    private static final String PRICING = "pricing";
    private static final String INVENTORY = "inventory";
    private static final String SHIPPING = "shipping";

    private final String baseUrl;
    private final HttpClient httpClient;

    CheckoutUpstreamRestClient(
            HttpClient httpClient,
            @Value("${app.upstream.base-url}") String baseUrl
    ) {
        this.httpClient = httpClient;
        this.baseUrl = baseUrl;
    }

    CheckoutUpstreamResult<BulkPricingResponse> pricing(BulkPricingRequest request, int timeoutMs) {
        return post(PRICING, "/mock/pricing/bulk", request, BulkPricingResponse.class, timeoutMs);
    }

    CheckoutUpstreamResult<BulkInventoryResponse> inventory(BulkInventoryRequest request, int timeoutMs) {
        return post(INVENTORY, "/mock/inventory/bulk", request, BulkInventoryResponse.class, timeoutMs);
    }

    CheckoutUpstreamResult<ShippingQuoteResponse> shipping(ShippingQuoteRequest request, int timeoutMs) {
        return post(SHIPPING, "/mock/shipping/quote", request, ShippingQuoteResponse.class, timeoutMs);
    }

    private <T> CheckoutUpstreamResult<T> post(
            String serviceName,
            String path,
            Object request,
            Class<T> responseType,
            int timeoutMs
    ) {
        try {
            T response = createClient(timeoutMs)
                    .post()
                    .uri(path)
                    .body(request)
                    .retrieve()
                    .body(responseType);

            return response != null
                    ? CheckoutUpstreamResult.success(serviceName, response)
                    : CheckoutUpstreamResult.badGateway(serviceName);
        }
        catch (ResourceAccessException exception) {
            return isTimeout(exception)
                    ? CheckoutUpstreamResult.timeout(serviceName)
                    : CheckoutUpstreamResult.badGateway(serviceName);
        }
        catch (RestClientException exception) {
            return isTimeout(exception)
                    ? CheckoutUpstreamResult.timeout(serviceName)
                    : CheckoutUpstreamResult.badGateway(serviceName);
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

    private boolean isTimeout(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SocketTimeoutException || current instanceof HttpTimeoutException) {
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
