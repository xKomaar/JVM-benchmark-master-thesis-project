package thesisbench.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.charset.StandardCharsets;

public final class HashComputationService {

    public static final String SHA_256 = "SHA-256";

    public HashComputationResult compute(String algorithm, int payloadSizeKb, int iterations) {
        if (!SHA_256.equals(algorithm)) {
            throw new IllegalArgumentException("algorithm must be SHA-256");
        }

        byte[] payload = generatePayload(payloadSizeKb);
        byte[] previousDigest = new byte[0];
        MessageDigest messageDigest = createMessageDigest(algorithm);

        for (int iteration = 0; iteration < iterations; iteration++) {
            messageDigest.update(payload);
            if (previousDigest.length > 0) {
                messageDigest.update(previousDigest);
            }
            previousDigest = messageDigest.digest();
        }

        return new HashComputationResult(
                algorithm,
                payloadSizeKb,
                iterations,
                toHex(previousDigest)
        );
    }

    public String sha256Hex(String value) {
        if (value == null) {
            throw new IllegalArgumentException("value must not be null");
        }

        MessageDigest messageDigest = createMessageDigest(SHA_256);
        return toHex(messageDigest.digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private byte[] generatePayload(int payloadSizeKb) {
        byte[] payload = new byte[payloadSizeKb * 1024];
        for (int index = 0; index < payload.length; index++) {
            payload[index] = (byte) ((index * 31 + payloadSizeKb) & 0xFF);
        }
        return payload;
    }

    private MessageDigest createMessageDigest(String algorithm) {
        try {
            return MessageDigest.getInstance(algorithm);
        }
        catch (NoSuchAlgorithmException exception) {
            throw new IllegalArgumentException("Unsupported algorithm: " + algorithm, exception);
        }
    }

    private String toHex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value >> 4) & 0xF, 16));
            builder.append(Character.forDigit(value & 0xF, 16));
        }
        return builder.toString();
    }
}
