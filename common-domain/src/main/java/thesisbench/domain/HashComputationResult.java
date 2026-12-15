package thesisbench.domain;

public record HashComputationResult(
        String algorithm,
        int payloadSizeKb,
        int iterations,
        String digestHex
) {
}
