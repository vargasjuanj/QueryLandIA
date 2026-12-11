package com.querylandia.monolith.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.querylandia.coach.application.usecase.AskAiCoachUseCase;
import com.querylandia.contracts.AiCoachResponseDto;
import com.querylandia.contracts.CreateIndexRequest;
import com.querylandia.contracts.IndexMethod;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = AiCoachController.class)
@Import(GlobalExceptionHandler.class)
class AiCoachControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AskAiCoachUseCase askAiCoachUseCase;

    @Test
    void coachEndpointReturnsAdviceWithSuggestedIndexAndCitedRules() throws Exception {
        AiCoachResponseDto response = new AiCoachResponseDto(
                true,
                "deterministic-fallback",
                "Prefijo invertido [PG-R02]",
                "El índice inicia por region y el WHERE solo filtra por customer_id.",
                "Crear índice B-Tree en (customer_id).",
                new CreateIndexRequest(
                        "orders", List.of("customer_id"), List.of("total_amount"), null, null, IndexMethod.BTREE),
                null,
                List.of("PG-R02", "PG-R04"));
        given(askAiCoachUseCase.ask(any())).willReturn(response);

        mockMvc.perform(post("/api/v1/ai/coach")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sql": "SELECT total_amount FROM ql_sandbox.orders WHERE customer_id = 42",
                                  "summary": {
                                    "planningTimeMs": 0.2,
                                    "executionTimeMs": 11.4,
                                    "totalSharedHitBlocks": 640,
                                    "totalSharedReadBlocks": 0,
                                    "totalSharedBlocks": 640,
                                    "totalRowsRemovedByFilter": 49975,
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
                .andExpect(jsonPath("$.degradedMode").value(true))
                .andExpect(jsonPath("$.suggestedIndex.table").value("orders"))
                .andExpect(jsonPath("$.citedRules[0]").value("PG-R02"));
    }
}
