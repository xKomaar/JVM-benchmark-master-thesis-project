package thesisbench.servlet;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import thesisbench.contracts.AccountSummaryResponse;
import thesisbench.contracts.BulkInventoryItemResponse;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingItemResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.CheckoutLineResponse;
import thesisbench.contracts.CheckoutRequest;
import thesisbench.contracts.CheckoutResponse;
import thesisbench.contracts.CheckoutUpstreamItemRequest;
import thesisbench.contracts.GroupSummaryResponse;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.MemoryTransformRecord;
import thesisbench.contracts.MemoryTransformRequest;
import thesisbench.contracts.MemoryTransformResponse;
import thesisbench.contracts.OfferAggregateResponse;
import thesisbench.contracts.PinningTestResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.ReadyResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.contracts.TransactionItemResponse;

@SpringBootApplication
@RegisterReflectionForBinding({
        AccountSummaryResponse.class,
        BulkInventoryItemResponse.class,
        BulkInventoryRequest.class,
        BulkInventoryResponse.class,
        BulkPricingItemResponse.class,
        BulkPricingRequest.class,
        BulkPricingResponse.class,
        CheckoutLineResponse.class,
        CheckoutRequest.class,
        CheckoutResponse.class,
        CheckoutUpstreamItemRequest.class,
        GroupSummaryResponse.class,
        HashComputeRequest.class,
        HashComputeResponse.class,
        InventoryResponse.class,
        MemoryTransformRecord.class,
        MemoryTransformRequest.class,
        MemoryTransformResponse.class,
        OfferAggregateResponse.class,
        PinningTestResponse.class,
        PricingResponse.class,
        ReadyResponse.class,
        RecommendationsResponse.class,
        ShippingQuoteRequest.class,
        ShippingQuoteResponse.class,
        ShippingResponse.class,
        TransactionItemResponse.class
})
public class ServletApplication {
    public static void main(String[] args) {
        SpringApplication.run(ServletApplication.class, args);
    }
}
