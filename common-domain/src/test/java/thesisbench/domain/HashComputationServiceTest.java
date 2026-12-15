package thesisbench.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class HashComputationServiceTest {

    private final HashComputationService service = new HashComputationService();

    @Test
    void shouldProduceSameDigestForSameInput() {
        HashComputationResult first = service.compute(HashComputationService.SHA_256, 8, 250);
        HashComputationResult second = service.compute(HashComputationService.SHA_256, 8, 250);

        assertEquals(first.digestHex(), second.digestHex());
    }

    @Test
    void shouldProduceDifferentDigestForDifferentIterations() {
        HashComputationResult fewerIterations = service.compute(HashComputationService.SHA_256, 8, 200);
        HashComputationResult moreIterations = service.compute(HashComputationService.SHA_256, 8, 201);

        assertNotEquals(fewerIterations.digestHex(), moreIterations.digestHex());
    }

    @Test
    void shouldProduceDifferentDigestForDifferentPayloadSize() {
        HashComputationResult smallerPayload = service.compute(HashComputationService.SHA_256, 8, 250);
        HashComputationResult largerPayload = service.compute(HashComputationService.SHA_256, 16, 250);

        assertNotEquals(smallerPayload.digestHex(), largerPayload.digestHex());
    }

    @Test
    void shouldProduceSameSha256HexForSameTextInput() {
        assertEquals(
                service.sha256Hex("checkout-signature"),
                service.sha256Hex("checkout-signature")
        );
    }
}
