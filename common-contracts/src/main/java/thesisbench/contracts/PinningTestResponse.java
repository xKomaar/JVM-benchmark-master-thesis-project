package thesisbench.contracts;

public record PinningTestResponse(
        String mode,
        int delayMs,
        String threadModel,
        String message
) {
}
