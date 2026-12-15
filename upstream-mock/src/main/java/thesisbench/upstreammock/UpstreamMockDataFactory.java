package thesisbench.upstreammock;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;
import thesisbench.contracts.BulkInventoryItemResponse;
import thesisbench.contracts.BulkInventoryRequest;
import thesisbench.contracts.BulkInventoryResponse;
import thesisbench.contracts.BulkPricingItemResponse;
import thesisbench.contracts.BulkPricingRequest;
import thesisbench.contracts.BulkPricingResponse;
import thesisbench.contracts.CheckoutUpstreamItemRequest;
import thesisbench.contracts.InventoryResponse;
import thesisbench.contracts.PricingResponse;
import thesisbench.contracts.RecommendationsResponse;
import thesisbench.contracts.ShippingResponse;
import thesisbench.contracts.ShippingQuoteRequest;
import thesisbench.contracts.ShippingQuoteResponse;

@Component
class UpstreamMockDataFactory {

    PricingResponse pricing(String productId) {
        int seed = normalizedSeed(productId);
        BigDecimal basePrice = BigDecimal.valueOf(100 + (seed % 400)).add(BigDecimal.valueOf((seed % 100) / 100.0))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal discountPrice = basePrice.subtract(BigDecimal.valueOf(20 + (seed % 30)))
                .max(BigDecimal.valueOf(1))
                .setScale(2, RoundingMode.HALF_UP);
        return new PricingResponse("PLN", basePrice, discountPrice);
    }

    InventoryResponse inventory(String productId) {
        int seed = normalizedSeed(productId);
        return new InventoryResponse(seed % 2 == 0, 10 + (seed % 90));
    }

    ShippingResponse shipping(String productId) {
        int seed = normalizedSeed(productId);
        String[] methods = {"COURIER", "LOCKER", "PICKUP"};
        return new ShippingResponse(
                methods[seed % methods.length],
                1 + (seed % 5),
                BigDecimal.valueOf(9 + (seed % 20)).add(BigDecimal.valueOf((seed % 100) / 100.0))
                        .setScale(2, RoundingMode.HALF_UP)
        );
    }

    RecommendationsResponse recommendations(String productId) {
        int seed = normalizedSeed(productId);
        return new RecommendationsResponse(List.of(
                "P" + (200 + seed % 50),
                "P" + (201 + seed % 50),
                "P" + (202 + seed % 50)
        ));
    }

    BulkPricingResponse bulkPricing(BulkPricingRequest request) {
        return new BulkPricingResponse(
                request.currency(),
                request.items().stream()
                        .map(this::bulkPricingItem)
                        .toList()
        );
    }

    BulkInventoryResponse bulkInventory(BulkInventoryRequest request) {
        return new BulkInventoryResponse(
                request.items().stream()
                        .map(this::bulkInventoryItem)
                        .toList()
        );
    }

    ShippingQuoteResponse shippingQuote(ShippingQuoteRequest request) {
        String region = request.region().toUpperCase();
        BigDecimal cost;
        String method;
        int estimatedDays;

        if ("EU".equals(region) || "PL".equals(region)) {
            method = "COURIER";
            estimatedDays = 2;
            cost = BigDecimal.valueOf(14.99);
        }
        else {
            method = "AIR";
            estimatedDays = 4;
            cost = BigDecimal.valueOf(24.99);
        }

        return new ShippingQuoteResponse(method, estimatedDays, cost.setScale(2, RoundingMode.HALF_UP));
    }

    private BulkPricingItemResponse bulkPricingItem(CheckoutUpstreamItemRequest item) {
        int seed = normalizedSeed(item.productId());
        BigDecimal unitPrice = BigDecimal.valueOf(25 + (seed % 180))
                .add(BigDecimal.valueOf((seed % 100) / 100.0))
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineTotal = unitPrice.multiply(BigDecimal.valueOf(item.quantity()))
                .setScale(2, RoundingMode.HALF_UP);
        return new BulkPricingItemResponse(item.productId(), unitPrice, lineTotal);
    }

    private BulkInventoryItemResponse bulkInventoryItem(CheckoutUpstreamItemRequest item) {
        int seed = normalizedSeed(item.productId());
        int availableQuantity = item.productId().endsWith("-OOS") ? 0 : 20 + (seed % 40);
        boolean available = availableQuantity >= item.quantity();
        return new BulkInventoryItemResponse(item.productId(), available, availableQuantity);
    }

    private int normalizedSeed(String productId) {
        return Math.floorMod(productId.hashCode(), 10_000);
    }
}
