package thesisbench.contracts;

import java.util.List;

public record OfferAggregateResponse(
        String productId,
        PricingResponse pricing,
        InventoryResponse inventory,
        ShippingResponse shipping,
        RecommendationsResponse recommendations,
        boolean partialFailure,
        List<String> failedServices
) {
}
