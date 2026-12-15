package thesisbench.scenarios;

import thesisbench.domain.OfferAggregateRequestParameters;

public final class OfferAggregateRequestValidator {

    public static final int MAX_DELAY_MS = 5_000;
    public static final int MAX_FAIL_RATE = 100;
    public static final int MAX_TIMEOUT_MS = 10_000;

    private OfferAggregateRequestValidator() {
    }

    public static OfferAggregateRequestParameters validate(
            String productId,
            Integer delayMs,
            Integer failRate,
            Integer timeoutMs,
            int defaultTimeoutMs
    ) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("productId must not be blank");
        }

        int effectiveDelayMs = delayMs == null ? 0 : delayMs;
        if (effectiveDelayMs < 0 || effectiveDelayMs > MAX_DELAY_MS) {
            throw new IllegalArgumentException("delayMs must be between 0 and " + MAX_DELAY_MS);
        }

        int effectiveFailRate = failRate == null ? 0 : failRate;
        if (effectiveFailRate < 0 || effectiveFailRate > MAX_FAIL_RATE) {
            throw new IllegalArgumentException("failRate must be between 0 and " + MAX_FAIL_RATE);
        }

        int effectiveTimeoutMs = timeoutMs == null ? defaultTimeoutMs : timeoutMs;
        if (effectiveTimeoutMs <= 0 || effectiveTimeoutMs > MAX_TIMEOUT_MS) {
            throw new IllegalArgumentException("timeoutMs must be between 1 and " + MAX_TIMEOUT_MS);
        }

        return new OfferAggregateRequestParameters(
                productId.trim(),
                effectiveDelayMs,
                effectiveFailRate,
                effectiveTimeoutMs
        );
    }
}
