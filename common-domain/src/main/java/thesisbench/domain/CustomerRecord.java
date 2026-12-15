package thesisbench.domain;

public record CustomerRecord(
        long id,
        String fullName,
        String email,
        String region,
        String status
) {
}
