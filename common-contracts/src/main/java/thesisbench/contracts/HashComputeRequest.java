package thesisbench.contracts;

public record HashComputeRequest(
        String algorithm,
        int payloadSizeKb,
        int iterations
) {
}
