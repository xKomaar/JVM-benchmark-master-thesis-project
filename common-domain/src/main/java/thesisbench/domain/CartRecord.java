package thesisbench.domain;

public record CartRecord(
        long id,
        long customerId,
        String status
) {
}
