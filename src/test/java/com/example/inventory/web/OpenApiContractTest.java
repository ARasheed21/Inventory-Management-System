package com.example.inventory.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Clients generate their API code from the contract, so it must say exactly what the answers look like. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpenApiContractTest {

    private static final String SCHEMAS = "#/components/schemas/";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private JsonNode contract;

    private record Answer(String endpoint, String status, JsonNode content) {
    }

    @BeforeEach
    void readContract() throws Exception {
        contract = objectMapper.readTree(mockMvc.perform(get("/api/v3/api-docs"))
                .andReturn().getResponse().getContentAsString());
    }

    @Test
    void everyAnswerNamesItsMediaType() {
        List<String> unnamed = answers().stream()
                .filter(answer -> answer.content().has("*/*"))
                .map(answer -> answer.endpoint() + " " + answer.status())
                .toList();

        assertEquals(List.of(), unnamed);
    }

    @Test
    void onlyThePlainTextEndpointsAndPhotosAreNotJson() {
        List<String> notJson = answers().stream()
                .filter(answer -> !answer.content().isEmpty() && !answer.content().has("application/json"))
                .map(answer -> answer.endpoint() + " " + answer.content().fieldNames().next())
                .sorted()
                .toList();

        assertEquals(List.of("get /admin/inventory text/plain", "get /health text/plain",
                "get /images/{imageId}/{size} image/jpeg", "get /info text/plain"), notJson);
    }

    @Test
    void everyErrorHasTheStandardBody() {
        List<String> others = answers().stream()
                .filter(answer -> answer.status().startsWith("4"))
                .filter(answer -> !(SCHEMAS + "ApiError").equals(
                        answer.content().at("/application~1json/schema/$ref").asText()))
                .map(answer -> answer.endpoint() + " " + answer.status())
                .toList();

        assertEquals(List.of(), others);
    }

    @Test
    void theProfileHasAType() {
        assertEquals(SCHEMAS + "UserProfileResponse", contract.at(
                "/paths/~1auth~1me/get/responses/200/content/application~1json/schema/$ref").asText());
    }

    @Test
    void answersSayWhichFieldsAreAlwaysThere() {
        Set<String> optional = new TreeSet<>();
        for (String name : schemasInAnswers()) {
            JsonNode schema = contract.at("/components/schemas/" + name);
            Set<String> required = new HashSet<>();
            schema.path("required").forEach(field -> required.add(field.asText()));
            schema.path("properties").fieldNames().forEachRemaining(field -> {
                if (!required.contains(field)) {
                    optional.add(name + "." + field);
                }
            });
        }

        // These are null when nothing was entered, or when nothing came before. Everything else always has a value.
        assertEquals(new TreeSet<>(Set.of("AuditEntryResponse.author", "AuditEntryResponse.previous",
                "ProductResponse.category", "ProductResponse.description", "ShippingAddress.phone",
                "ShippingAddress.postalCode", "ShippingAddress.recipientName", "ShippingAddress.state")), optional);
    }

    private List<Answer> answers() {
        List<Answer> answers = new ArrayList<>();
        contract.path("paths").fields().forEachRemaining(path -> path.getValue().fields()
                .forEachRemaining(method -> method.getValue().path("responses").fields()
                        .forEachRemaining(response -> answers.add(new Answer(method.getKey() + " " + path.getKey(),
                                response.getKey(), response.getValue().path("content"))))));
        return answers;
    }

    private Set<String> schemasInAnswers() {
        Set<String> names = new TreeSet<>();
        answers().forEach(answer -> collectSchemas(answer.content(), names));
        return names;
    }

    private void collectSchemas(JsonNode node, Set<String> names) {
        node.findValuesAsText("$ref").forEach(ref -> {
            String name = ref.substring(SCHEMAS.length());
            if (names.add(name)) {
                collectSchemas(contract.at("/components/schemas/" + name), names);
            }
        });
    }
}
