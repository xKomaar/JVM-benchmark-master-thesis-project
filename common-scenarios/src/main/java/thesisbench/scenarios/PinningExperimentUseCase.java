package thesisbench.scenarios;

import thesisbench.contracts.PinningTestResponse;
import thesisbench.domain.PinningExperimentService;

public final class PinningExperimentUseCase {

    private static final int DEFAULT_DELAY_MS = 100;
    private static final int MAX_DELAY_MS = 5_000;
    private static final String SYNC_BAD = "sync-bad";
    private static final String SYNC_GOOD = "sync-good";
    private static final String NATIVE_PIN = "native-pin";

    private final PinningExperimentService pinningExperimentService;

    public PinningExperimentUseCase(PinningExperimentService pinningExperimentService) {
        this.pinningExperimentService = pinningExperimentService;
    }

    public PinningTestResponse execute(String mode, Integer delayMs, String threadModel) {
        String normalizedMode = validateMode(mode);
        int effectiveDelayMs = validateDelay(delayMs);
        validateThreadModel(threadModel);

        if (SYNC_BAD.equals(normalizedMode)) {
            pinningExperimentService.runBad(effectiveDelayMs);
        }
        else if (SYNC_GOOD.equals(normalizedMode)) {
            pinningExperimentService.runGood(effectiveDelayMs);
        }
        else {
            pinningExperimentService.runNativePin(effectiveDelayMs);
        }

        return new PinningTestResponse(
                normalizedMode,
                effectiveDelayMs,
                threadModel,
                "pinning experiment executed"
        );
    }

    private String validateMode(String mode) {
        if (mode == null || mode.isBlank()) {
            throw new IllegalArgumentException("mode must be one of: sync-bad, sync-good, native-pin");
        }

        String normalizedMode = mode.trim().toLowerCase();
        return switch (normalizedMode) {
            case "bad", "legacy-bad", SYNC_BAD -> SYNC_BAD;
            case "good", "legacy-good", SYNC_GOOD -> SYNC_GOOD;
            case "native-bad", NATIVE_PIN -> NATIVE_PIN;
            default -> throw new IllegalArgumentException("mode must be one of: sync-bad, sync-good, native-pin");
        };
    }

    private int validateDelay(Integer delayMs) {
        int effectiveDelayMs = delayMs == null ? DEFAULT_DELAY_MS : delayMs;
        if (effectiveDelayMs < 0 || effectiveDelayMs > MAX_DELAY_MS) {
            throw new IllegalArgumentException("delayMs must be between 0 and " + MAX_DELAY_MS);
        }
        return effectiveDelayMs;
    }

    private void validateThreadModel(String threadModel) {
        if (threadModel == null || threadModel.isBlank()) {
            throw new IllegalArgumentException("threadModel must not be blank");
        }
    }
}
