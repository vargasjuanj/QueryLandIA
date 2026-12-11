package com.querylandia.analyzerservice.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.querylandia.contracts.AiCoachRequest;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.DiagnosticFindingDto;
import com.querylandia.contracts.ExplainSummaryDto;
import com.querylandia.contracts.IndexMethod;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AiCoachClientResilienceTest {

    @Test
    void returnsRemoteResponseWhenAiServiceIsHealthy() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8082");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        server.expect(requestTo("http://localhost:8082/internal/v1/ai/coach"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {
                          "degradedMode": false,
                          "model": "qwen2.5-coder:3b",
                          "diagnosis": "Seq Scan en orders",
                          "whyItHappened": "Prefijo invertido.",
                          "recommendation": "Crear índice sobre customer_id.",
                          "suggestedIndex": null,
                          "suggestedSql": null,
                          "citedRules": ["PG-R02"]
                        }""", MediaType.APPLICATION_JSON));

        RemoteAiCoachClient client = new RemoteAiCoachClient(
                builder.build(), RemoteAiCoachClient.defaultCircuitBreaker(3, 50.0f), Duration.ofSeconds(5));
        AiCoachResponseDto response = client.askCoach(sampleRequest());

        assertThat(response.degradedMode()).isFalse();
        assertThat(response.model()).isEqualTo("qwen2.5-coder:3b");
        assertThat(response.citedRules()).containsExactly("PG-R02");
        server.verify();
    }

    @Test
    void opensCircuitBreakerAfterRepeatedFailuresAndFallsBackWithoutPropagatingErrors() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:8082");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        for (int i = 0; i < 3; i++) {
            server.expect(requestTo("http://localhost:8082/internal/v1/ai/coach"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withServerError());
        }

        CircuitBreaker cb = RemoteAiCoachClient.defaultCircuitBreaker(3, 50.0f);
        RemoteAiCoachClient client = new RemoteAiCoachClient(builder.build(), cb, Duration.ofSeconds(5));

        AiCoachRequest req = sampleRequest();
        // First 3 failures trip the CircuitBreaker to OPEN
        for (int i = 0; i < 3; i++) {
            AiCoachResponseDto res = client.askCoach(req);
            assertThat(res.degradedMode()).isTrue();
            assertThat(res.suggestedIndex()).isNotNull();
        }
        assertThat(client.circuitState()).isEqualTo(CircuitBreaker.State.OPEN);

        // 4th call fails fast via OPEN circuit without hitting MockRestServiceServer
        AiCoachResponseDto openFallback = client.askCoach(req);
        assertThat(openFallback.degradedMode()).isTrue();
        assertThat(openFallback.model()).contains("OPEN");
        assertThat(openFallback.citedRules()).contains("PG-R02");

        server.verify();
    }

    private static AiCoachRequest sampleRequest() {
        return new AiCoachRequest(
                "SELECT id FROM ql_sandbox.orders WHERE customer_id = 421",
                new ExplainSummaryDto(0.2, 8.0, 320, 0, 320, 19_975, 0, "Seq Scan", true, false, false),
                List.of(new DiagnosticFindingDto(
                        "PG-R02",
                        "HIGH",
                        "Seq Scan en orders",
                        "320 bloques.",
                        "Sin índice.",
                        "Crear índice.",
                        new CreateIndexRequest(
                                "orders", List.of("customer_id"), List.of(), null, null, IndexMethod.BTREE),
                        null)),
                List.of(),
                null);
    }
}
