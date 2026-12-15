package thesisbench.scenarios;

import java.util.concurrent.TimeUnit;
import thesisbench.contracts.HashComputeRequest;
import thesisbench.contracts.HashComputeResponse;
import thesisbench.domain.HashComputationResult;
import thesisbench.domain.HashComputationService;

public final class HashComputeUseCase {

    public static final int MAX_PAYLOAD_SIZE_KB = 1_024;
    public static final int MAX_ITERATIONS = 1_000_000;

    private final HashComputationService hashComputationService;

    public HashComputeUseCase(HashComputationService hashComputationService) {
        this.hashComputationService = hashComputationService;
    }

    public HashComputeResponse compute(HashComputeRequest request, String threadModel) {
        validate(request, threadModel);

        long start = System.nanoTime();
        HashComputationResult result = hashComputationService.compute(
                request.algorithm().trim(),
                request.payloadSizeKb(),
                request.iterations()
        );
        long durationMicros = Math.max(1L, TimeUnit.NANOSECONDS.toMicros(System.nanoTime() - start));

        return new HashComputeResponse(
                result.algorithm(),
                result.payloadSizeKb(),
                result.iterations(),
                result.digestHex(),
                durationMicros,
                threadModel
        );
    }

    private void validate(HashComputeRequest request, String threadModel) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        if (request.algorithm() == null || request.algorithm().isBlank()) {
            throw new IllegalArgumentException("algorithm must not be blank");
        }
        if (!HashComputationService.SHA_256.equals(request.algorithm().trim())) {
            throw new IllegalArgumentException("algorithm must be SHA-256");
        }
        if (request.payloadSizeKb() <= 0 || request.payloadSizeKb() > MAX_PAYLOAD_SIZE_KB) {
            throw new IllegalArgumentException("payloadSizeKb must be between 1 and " + MAX_PAYLOAD_SIZE_KB);
        }
        if (request.iterations() <= 0 || request.iterations() > MAX_ITERATIONS) {
            throw new IllegalArgumentException("iterations must be between 1 and " + MAX_ITERATIONS);
        }
        if (threadModel == null || threadModel.isBlank()) {
            throw new IllegalArgumentException("threadModel must not be blank");
        }
    }
}
