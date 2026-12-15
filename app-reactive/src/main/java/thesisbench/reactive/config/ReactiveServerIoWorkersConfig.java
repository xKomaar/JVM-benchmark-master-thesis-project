package thesisbench.reactive.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.reactor.netty.NettyServerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.netty.resources.LoopResources;

@Configuration
class ReactiveServerIoWorkersConfig {

    @Bean(destroyMethod = "dispose")
    LoopResources reactiveServerLoopResources(
            @Value("${app.reactive.server.io-worker-count:}") String configuredIoWorkerCount
    ) {
        int ioWorkerCount = resolveConfiguredValue(
                configuredIoWorkerCount,
                Math.max(4, Runtime.getRuntime().availableProcessors()),
                "app.reactive.server.io-worker-count"
        );
        return LoopResources.create("reactive-server-", ioWorkerCount, true);
    }

    @Bean
    NettyServerCustomizer reactiveServerIoWorkersCustomizer(LoopResources reactiveServerLoopResources) {
        return httpServer -> httpServer.runOn(reactiveServerLoopResources);
    }

    private int resolveConfiguredValue(String configuredValue, int defaultValue, String propertyName) {
        if (configuredValue == null || configuredValue.isBlank()) {
            return defaultValue;
        }

        try {
            int parsedValue = Integer.parseInt(configuredValue.trim());
            if (parsedValue <= 0) {
                throw new IllegalArgumentException(propertyName + " must be > 0");
            }
            return parsedValue;
        }
        catch (NumberFormatException exception) {
            throw new IllegalArgumentException(propertyName + " must be a positive integer", exception);
        }
    }
}
