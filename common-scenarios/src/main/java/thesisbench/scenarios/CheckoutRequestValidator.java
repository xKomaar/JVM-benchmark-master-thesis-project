package thesisbench.scenarios;

import thesisbench.domain.CheckoutRequestParameters;

public final class CheckoutRequestValidator {

    public static final int MAX_DELAY_MS = 5_000;
    public static final int MAX_FAIL_RATE = 100;
    public static final int MAX_TIMEOUT_MS = 10_000;
    private CheckoutRequestValidator() {
    }

    public static CheckoutRequestParameters validate(
            Integer pricingDelayMs,
            Integer inventoryDelayMs,
            Integer shippingDelayMs,
            Integer pricingFailRate,
            Integer inventoryFailRate,
            Integer shippingFailRate,
            Integer timeoutMs,
            int defaultTimeoutMs
    ) {
        return new CheckoutRequestParameters(
                validateDelay("pricingDelayMs", pricingDelayMs),
                validateDelay("inventoryDelayMs", inventoryDelayMs),
                validateDelay("shippingDelayMs", shippingDelayMs),
                validateFailRate("pricingFailRate", pricingFailRate),
                validateFailRate("inventoryFailRate", inventoryFailRate),
                validateFailRate("shippingFailRate", shippingFailRate),
                validateTimeout(timeoutMs, defaultTimeoutMs)
        );
    }

    private static int validateDelay(String fieldName, Integer value) {
        int delayMs = value == null ? 0 : value;
        if (delayMs < 0 || delayMs > MAX_DELAY_MS) {
            throw new IllegalArgumentException(fieldName + " must be between 0 and " + MAX_DELAY_MS);
        }
        return delayMs;
    }

    private static int validateFailRate(String fieldName, Integer value) {
        int failRate = value == null ? 0 : value;
        if (failRate < 0 || failRate > MAX_FAIL_RATE) {
            throw new IllegalArgumentException(fieldName + " must be between 0 and " + MAX_FAIL_RATE);
        }
        return failRate;
    }

    private static int validateTimeout(Integer value, int defaultTimeoutMs) {
        int timeoutMs = value == null ? defaultTimeoutMs : value;
        if (timeoutMs <= 0 || timeoutMs > MAX_TIMEOUT_MS) {
            throw new IllegalArgumentException("timeoutMs must be between 1 and " + MAX_TIMEOUT_MS);
        }
        return timeoutMs;
    }
}
