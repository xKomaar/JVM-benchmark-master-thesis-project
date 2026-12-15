package thesisbench.domain;

public record ServiceCallResult<T>(
        String serviceName,
        T value,
        boolean success
) {

    public static <T> ServiceCallResult<T> success(String serviceName, T value) {
        return new ServiceCallResult<>(serviceName, value, true);
    }

    public static <T> ServiceCallResult<T> failure(String serviceName) {
        return new ServiceCallResult<>(serviceName, null, false);
    }
}
