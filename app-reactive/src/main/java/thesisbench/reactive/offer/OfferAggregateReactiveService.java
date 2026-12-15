package thesisbench.reactive.offer;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import thesisbench.contracts.OfferAggregateResponse;
import thesisbench.domain.OfferAggregateRequestParameters;
import thesisbench.scenarios.OfferAggregateAssembler;
import thesisbench.scenarios.OfferAggregateRequestValidator;

@Service
@Profile("dev")
class OfferAggregateReactiveService {

    private final OfferUpstreamWebClient upstreamWebClient;
    private final OfferAggregateAssembler assembler = new OfferAggregateAssembler();
    private final int defaultTimeoutMs;

    OfferAggregateReactiveService(
            OfferUpstreamWebClient upstreamWebClient,
            @org.springframework.beans.factory.annotation.Value("${app.upstream.default-timeout-ms}") int defaultTimeoutMs
    ) {
        this.upstreamWebClient = upstreamWebClient;
        this.defaultTimeoutMs = defaultTimeoutMs;
    }

    Mono<OfferAggregateResponse> aggregate(
            String productId,
            Integer delayMs,
            Integer failRate,
            Integer timeoutMs
    ) {
        OfferAggregateRequestParameters parameters = validate(productId, delayMs, failRate, timeoutMs);

        return Mono.zip(
                upstreamWebClient.pricing(parameters),
                upstreamWebClient.inventory(parameters),
                upstreamWebClient.shipping(parameters),
                upstreamWebClient.recommendations(parameters)
        ).map(tuple -> assembler.toResponse(
                parameters.productId(),
                tuple.getT1(),
                tuple.getT2(),
                tuple.getT3(),
                tuple.getT4()
        ));
    }

    private OfferAggregateRequestParameters validate(
            String productId,
            Integer delayMs,
            Integer failRate,
            Integer timeoutMs
    ) {
        try {
            return OfferAggregateRequestValidator.validate(productId, delayMs, failRate, timeoutMs, defaultTimeoutMs);
        }
        catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
    }
}
