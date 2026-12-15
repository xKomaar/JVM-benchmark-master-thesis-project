package thesisbench.reactive.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

@Configuration
@Profile("!startup")
class ReactiveWorkloadSchedulerConfig {

    @Bean(name = "reactiveWorkloadScheduler", destroyMethod = "dispose")
    Scheduler reactiveWorkloadScheduler(
            @Value("${app.workload.scheduler-parallelism:}") String configuredSchedulerParallelism
    ) {
        int schedulerParallelism = resolveConfiguredValue(
                configuredSchedulerParallelism,
                Math.max(4, Runtime.getRuntime().availableProcessors()),
                "app.workload.scheduler-parallelism"
        );
        ExecutorService executorService = Executors.newFixedThreadPool(
                schedulerParallelism,
                Thread.ofPlatform().name("reactive-workload-", 0).factory()
        );
        return Schedulers.fromExecutorService(executorService);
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
