package thesisbench.contracts;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

public record CheckoutRequest(
        @Positive long customerId,
        @Positive long cartId,
        @NotBlank
        @Pattern(regexp = "^[A-Z]{3}$")
        String currency
) {
}
