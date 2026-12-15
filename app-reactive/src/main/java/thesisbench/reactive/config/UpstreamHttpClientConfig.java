package thesisbench.reactive.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("dev")
class UpstreamHttpClientConfig {

    @Bean
    HttpClient upstreamHttpClient(
            @Value("${app.upstream.connect-timeout-ms:${app.upstream.default-timeout-ms:3000}}") int connectTimeoutMs
    ) {
        if (connectTimeoutMs <= 0) {
            throw new IllegalArgumentException("app.upstream.connect-timeout-ms must be > 0");
        }

        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }
}
