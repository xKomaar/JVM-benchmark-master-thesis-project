package thesisbench.scenarios;

import java.util.ArrayList;
import java.util.List;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.OfferAggregateResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.domain.ServiceCallResult;

public class OfferAggregateAssembler {

    public OfferAggregateResponse toResponse(
            String productId,
            ServiceCallResult<PricingResponse> pricing,
            ServiceCallResult<InventoryResponse> inventory,
            ServiceCallResult<ShippingResponse> shipping,
            ServiceCallResult<RecommendationsResponse> recommendations
    ) {
        List<String> failedServices = new ArrayList<>();
        collectFailure(pricing, failedServices);
        collectFailure(inventory, failedServices);
        collectFailure(shipping, failedServices);
        collectFailure(recommendations, failedServices);

        return new OfferAggregateResponse(
                productId,
                pricing.value(),
                inventory.value(),
                shipping.value(),
                recommendations.value(),
                !failedServices.isEmpty(),
                List.copyOf(failedServices)
        );
    }

    private void collectFailure(ServiceCallResult<?> result, List<String> failedServices) {
        if (!result.success()) {
            failedServices.add(result.serviceName());
        }
    }
}
