package thesisbench.servlet.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("dev")
class UpstreamFanoutExecutorConfig {

    @Bean(name = "upstreamFanoutExecutor", destroyMethod = "shutdown")
    @Profile("platform")
    ExecutorService platformUpstreamFanoutExecutor(
            @Value("${app.upstream.fanout.platform-threads:10}") int platformThreads
    ) {
        if (platformThreads <= 0) {
            throw new IllegalArgumentException("app.upstream.fanout.platform-threads must be > 0");
        }

        return Executors.newFixedThreadPool(platformThreads);
    }

    @Bean(name = "upstreamFanoutExecutor", destroyMethod = "shutdown")
    @Profile("virtual")
    ExecutorService virtualUpstreamFanoutExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
