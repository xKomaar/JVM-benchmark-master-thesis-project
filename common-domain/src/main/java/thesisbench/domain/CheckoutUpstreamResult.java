package thesisbench.domain;

public record CheckoutUpstreamResult<T>(
        String serviceName,
        T value,
        CheckoutUpstreamFailureType failureType
) {

    public static <T> CheckoutUpstreamResult<T> success(String serviceName, T value) {
        return new CheckoutUpstreamResult<>(serviceName, value, CheckoutUpstreamFailureType.NONE);
    }

    public static <T> CheckoutUpstreamResult<T> badGateway(String serviceName) {
        return new CheckoutUpstreamResult<>(serviceName, null, CheckoutUpstreamFailureType.BAD_GATEWAY);
    }

    public static <T> CheckoutUpstreamResult<T> timeout(String serviceName) {
        return new CheckoutUpstreamResult<>(serviceName, null, CheckoutUpstreamFailureType.TIMEOUT);
    }

    public boolean success() {
        return failureType == CheckoutUpstreamFailureType.NONE;
    }
}
