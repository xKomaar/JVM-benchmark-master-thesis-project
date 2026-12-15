package thesisbench.contracts;

public record HashComputeResponse(
        String algorithm,
        int payloadSizeKb,
        int iterations,
        String digestHex,
        long durationMicros,
        String threadModel
) {
}
