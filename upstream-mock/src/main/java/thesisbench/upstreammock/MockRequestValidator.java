package thesisbench.upstreammock;

public final class MockRequestValidator {

    private static final int MAX_DELAY_MS = 5_000;

    private MockRequestValidator() {
    }

    public static String validateProductId(String productId) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("productId must not be blank");
        }
        return productId.trim();
    }

    public static int validateDelayMs(Integer delayMs) {
        int effectiveDelayMs = delayMs == null ? 0 : delayMs;
        if (effectiveDelayMs < 0 || effectiveDelayMs > MAX_DELAY_MS) {
            throw new IllegalArgumentException("delayMs must be between 0 and " + MAX_DELAY_MS);
        }
        return effectiveDelayMs;
    }

    public static int validateFailRate(Integer failRate) {
        int effectiveFailRate = failRate == null ? 0 : failRate;
        if (effectiveFailRate < 0 || effectiveFailRate > 100) {
            throw new IllegalArgumentException("failRate must be between 0 and 100");
        }
        return effectiveFailRate;
    }

    public static String validateRequiredText(String fieldName, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " must not be blank");
        }
        return value.trim();
    }
}
