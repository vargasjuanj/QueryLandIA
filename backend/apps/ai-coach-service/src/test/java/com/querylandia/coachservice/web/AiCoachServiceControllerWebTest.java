package com.querylandia.coachservice.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.querylandia.coach.application.port.out.LlmClientPort;
import com.querylandia.coach.application.usecase.AskAiCoachUseCase;
import com.querylandia.contracts.AiCoachResponseDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = InternalAiCoachController.class)
class AiCoachServiceControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AskAiCoachUseCase askAiCoachUseCase;

    @MockitoBean
    private LlmClientPort llmClientPort;

    @Test
    void internalCoachAndHealthEndpointsWorkCleanly() throws Exception {
        given(askAiCoachUseCase.ask(any()))
                .willReturn(new AiCoachResponseDto(
                        false,
                        "qwen2.5-coder:3b",
                        "Seq Scan",
                        "Sin índice.",
                        "Crear índice.",
                        null,
                        null,
                        List.of("PG-R02")));
        given(llmClientPort.isAvailable()).willReturn(true);
        given(llmClientPort.configuredModel()).willReturn("qwen2.5-coder:3b");

        mockMvc.perform(post("/internal/v1/ai/coach")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sql": "SELECT id FROM ql_sandbox.orders",
                                  "summary": {
                                    "planningTimeMs": 0.1,
                                    "executionTimeMs": 5.0,
                                    "totalSharedHitBlocks": 640,
                                    "totalSharedReadBlocks": 0,
                                    "totalSharedBlocks": 640,
                                    "totalRowsRemovedByFilter": 0,
                                    "totalHeapFetches": 0,
                                    "rootNodeType": "Seq Scan",
                                    "hasSeqScan": true,
                                    "hasSort": false,
                                    "hasIndexOnlyScan": false
                                  },
                                  "diagnostics": [],
                                  "schema": []
                                }"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.degradedMode").value(false))
                .andExpect(jsonPath("$.citedRules[0]").value("PG-R02"));

        mockMvc.perform(get("/internal/v1/ai/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("ai-coach-service"))
                .andExpect(jsonPath("$.ollamaAvailable").value(true));
    }
}
