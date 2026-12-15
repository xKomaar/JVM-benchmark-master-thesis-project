package thesisbench.scenarios;

public final class DbDelayValidator {

    public static final int MAX_DELAY_MS = 5_000;

    private DbDelayValidator() {
    }

    public static int validate(Integer delayMs) {
        int effectiveDelayMs = delayMs == null ? 0 : delayMs;
        if (effectiveDelayMs < 0 || effectiveDelayMs > MAX_DELAY_MS) {
            throw new IllegalArgumentException("delayMs must be between 0 and " + MAX_DELAY_MS);
        }
        return effectiveDelayMs;
    }
}
