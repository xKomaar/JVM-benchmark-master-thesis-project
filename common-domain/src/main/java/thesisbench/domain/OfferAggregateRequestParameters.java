package thesisbench.domain;

public record OfferAggregateRequestParameters(
        String productId,
        int delayMs,
        int failRate,
        int timeoutMs
) {
}
