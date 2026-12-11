package com.querylandia.analyzerservice.client;

import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.DiagnosticFindingDto;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Resilient HTTP client from query-analyzer-service (Fast Path) to ai-coach-service (Slow Path)
 * protected by Resilience4j CircuitBreaker + TimeLimiter with deterministic fallback.
 */
@Component
public class RemoteAiCoachClient {

    private final RestClient restClient;
    private final CircuitBreaker circuitBreaker;
    private final TimeLimiter timeLimiter;
    private final ScheduledExecutorService scheduler;

    @Autowired
    public RemoteAiCoachClient(
            @Value("${querylandia.ai-service.base-url:http://localhost:8082}") String baseUrl,
            @Value("${querylandia.ai-service.timeout-seconds:65}") int timeoutSeconds) {
        this(
                buildClient(baseUrl, timeoutSeconds),
                defaultCircuitBreaker(3, 50.0f),
                Duration.ofSeconds(Math.max(5, timeoutSeconds)));
    }

    public RemoteAiCoachClient(RestClient restClient, CircuitBreaker circuitBreaker, Duration timeout) {
        this.restClient = restClient;
        this.circuitBreaker = circuitBreaker;
        this.timeLimiter = TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(timeout)
                .cancelRunningFuture(true)
                .build());
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ai-coach-timelimiter");
            t.setDaemon(true);
            return t;
        });
    }

    public AiCoachResponseDto askCoach(AiCoachRequest request) {
        try {
            var decorated = CircuitBreaker.decorateCompletionStage(
                    circuitBreaker,
                    () -> timeLimiter
                            .executeCompletionStage(
                                    scheduler,
                                    () -> CompletableFuture.supplyAsync(() -> restClient
                                            .post()
                                            .uri("/internal/v1/ai/coach")
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .body(request)
                                            .retrieve()
                                            .body(AiCoachResponseDto.class)))
                            .toCompletableFuture());
            AiCoachResponseDto response = decorated.get().toCompletableFuture().join();
            return response != null ? response : fallbackResponse(request, "empty-response");
        } catch (Exception ex) {
            return fallbackResponse(request, circuitBreaker.getState().name());
        }
    }

    public RemoteAiHealth health() {
        try {
            Map<?, ?> body =
                    restClient.get().uri("/internal/v1/ai/health").retrieve().body(Map.class);
            if (body != null) {
                boolean ollamaUp = Boolean.TRUE.equals(body.get("ollamaAvailable"));
                String model = String.valueOf(body.get("model"));
                return new RemoteAiHealth(true, ollamaUp, model);
            }
        } catch (Exception ignored) {
            // Best-effort health probe
        }
        return new RemoteAiHealth(false, false, "fallback-deterministic");
    }

    public CircuitBreaker.State circuitState() {
        return circuitBreaker.getState();
    }

    static CircuitBreaker defaultCircuitBreaker(int minimumNumberOfCalls, float failureRateThreshold) {
        CircuitBreakerConfig cfg = CircuitBreakerConfig.custom()
                .slidingWindowSize(Math.max(minimumNumberOfCalls, 5))
                .minimumNumberOfCalls(minimumNumberOfCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(Duration.ofSeconds(15))
                .build();
        return CircuitBreaker.of("ai-coach-service", cfg);
    }

    private static RestClient buildClient(String baseUrl, int timeoutSeconds) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    private static AiCoachResponseDto fallbackResponse(AiCoachRequest request, String state) {
        List<DiagnosticFindingDto> findings = request.diagnostics();
        if (findings.isEmpty()) {
            return new AiCoachResponseDto(
                    true,
                    "resilience4j-fallback (" + state + ")",
                    "Servicio ai-coach no disponible; análisis determinista local activo.",
                    "El plan " + request.summary().rootNodeType() + " consumió "
                            + request.summary().totalSharedBlocks() + " bloques.",
                    "Revisar métricas de I/O y comparador Antes vs. Después.",
                    null,
                    null,
                    List.of("PG-R02"));
        }
        DiagnosticFindingDto primary = findings.getFirst();
        return new AiCoachResponseDto(
                true,
                "resilience4j-fallback (" + state + ")",
                primary.title() + " [" + primary.ruleCode() + "]",
                primary.evidence() + " " + primary.explanation(),
                primary.suggestedAction(),
                findings.stream()
                        .map(DiagnosticFindingDto::suggestedIndex)
                        .filter(i -> i != null)
                        .findFirst()
                        .orElse(null),
                findings.stream()
                        .map(DiagnosticFindingDto::suggestedSql)
                        .filter(s -> s != null)
                        .findFirst()
                        .orElse(null),
                findings.stream().map(DiagnosticFindingDto::ruleCode).distinct().toList());
    }

    public record RemoteAiHealth(boolean serviceReachable, boolean ollamaAvailable, String model) {}
}
