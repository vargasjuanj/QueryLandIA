package com.querylandia.coach.infrastructure.ollama;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.querylandia.coach.infrastructure.config.OllamaProperties;
import com.querylandia.contracts.AiCoachResponseDto;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

class OllamaLocalAiAdapterTest {

    @Test
    void detectsThinkingCapableModels() {
        assertFalse(OllamaLocalAiAdapter.supportsThinking("qwen2.5-coder:1.5b"));
        assertFalse(OllamaLocalAiAdapter.supportsThinking("qwen2.5-coder:3b"));
        assertFalse(OllamaLocalAiAdapter.supportsThinking("llama3.2:3b"));
        assertFalse(OllamaLocalAiAdapter.supportsThinking(null));
        assertTrue(OllamaLocalAiAdapter.supportsThinking("qwen3:8b"));
        assertTrue(OllamaLocalAiAdapter.supportsThinking("deepseek-r1:8b"));
    }

    @Test
    void omitsThinkFlagForQwen25CoderAndParsesStructuredJson() throws IOException {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/api/chat", exchange -> {
                capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                String innerJson =
                        "{\\\"diagnosis\\\":\\\"Seq Scan alto\\\",\\\"whyItHappened\\\":\\\"Falta indice\\\",\\\"recommendation\\\":\\\"Crear B-Tree\\\",\\\"citedRules\\\":[\\\"PG-R02\\\"],\\\"suggestedIndex\\\":null,\\\"suggestedSql\\\":null}";
                String response = "{\"message\":{\"content\":\"" + innerJson + "\"}}";
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            });
            server.start();

            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            RestClient client = RestClient.builder().baseUrl(baseUrl).build();
            OllamaLocalAiAdapter adapter = new OllamaLocalAiAdapter(
                    client, client, new OllamaProperties(baseUrl, "qwen2.5-coder:3b", 10), new ObjectMapper());

            Optional<AiCoachResponseDto> res = adapter.generateCoaching("sys", "usr", "qwen2.5-coder:3b");
            assertTrue(res.isPresent());
            assertFalse(res.get().degradedMode());
            assertEquals("qwen2.5-coder:3b", res.get().model());
            assertEquals("Seq Scan alto", res.get().diagnosis());
            assertFalse(capturedBody.get().contains("\"think\""));
            assertTrue(capturedBody.get().contains("\"keep_alive\":\"15m\""));
            assertTrue(capturedBody.get().contains("\"num_ctx\":2048"));

            adapter.generateCoaching("sys", "usr", "qwen3:8b");
            assertTrue(capturedBody.get().contains("\"think\":false"));
        } finally {
            server.stop(0);
        }
    }
}
