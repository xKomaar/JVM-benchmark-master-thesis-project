package thesisbench.contracts;

import java.math.BigDecimal;

public record ShippingResponse(
        String method,
        int estimatedDays,
        BigDecimal cost
) {
}
