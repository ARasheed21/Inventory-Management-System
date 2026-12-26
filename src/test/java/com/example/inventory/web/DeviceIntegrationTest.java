package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Every test has a customer and phones of its own. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DeviceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private final String phone = "phone-" + UUID.randomUUID();

    @Test
    void aLoginReceivesMessagesOnItsPhone() throws Exception {
        String customer = "user-" + UUID.randomUUID();

        register(logIn(customer), phone).andExpect(status().isNoContent());

        assertThat(ownersOf(phone)).containsExactly(customer);
    }

    @Test
    void registeringAgainChangesNothing() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());

        register(login, phone).andExpect(status().isNoContent());
        register(login, phone).andExpect(status().isNoContent());

        assertThat(ownersOf(phone)).hasSize(1);
    }

    @Test
    void aNewAddressReplacesTheOldOne() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());
        register(login, phone);

        register(login, phone + "-new").andExpect(status().isNoContent());

        assertThat(ownersOf(phone)).isEmpty();
        assertThat(ownersOf(phone + "-new")).hasSize(1);
    }

    @Test
    void aPhoneBelongsToWhoeverLoggedInLast() throws Exception {
        register(logIn("first-" + phone), phone);

        register(logIn("second-" + phone), phone).andExpect(status().isNoContent());

        assertThat(ownersOf(phone)).containsExactly("second-" + phone);
    }

    @Test
    void refreshingTheLoginKeepsThePhone() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());
        register(login, phone);

        JsonNode renewed = json(send("refresh", login).andExpect(status().isOk()));

        assertThat(ownersOf(phone)).hasSize(1);
        register(renewed, phone + "-new").andExpect(status().isNoContent());
        assertThat(ownersOf(phone)).isEmpty();
    }

    @Test
    void afterLogoutThePhoneReceivesNothing() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());
        register(login, phone);

        send("logout", login).andExpect(status().isNoContent());

        assertThat(ownersOf(phone)).isEmpty();
    }

    /** The access token still works for some minutes after a logout. */
    @Test
    void anEndedLoginCannotRegisterAPhone() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());
        send("logout", login);

        register(login, phone).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.status").value(401));

        assertThat(ownersOf(phone)).isEmpty();
    }

    @Test
    void messagesCanBeTurnedOff() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());
        register(login, phone);

        turnOff(login).andExpect(status().isNoContent());
        turnOff(login).andExpect(status().isNoContent());

        assertThat(ownersOf(phone)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"installationId\":\" \"}", "{\"installationId\":" })
    void anAddressIsRequired(String body) throws Exception {
        register(logIn("user-" + UUID.randomUUID()).get("accessToken").asText(), body)
                .andExpect(status().isBadRequest());
    }

    @Test
    void anAddressThatIsTooLongIsRefused() throws Exception {
        register(logIn("user-" + UUID.randomUUID()), "x".repeat(256)).andExpect(status().isBadRequest());
    }

    @Test
    void aLoginIsRequired() throws Exception {
        mockMvc.perform(put("/api/devices/current").contentType(MediaType.APPLICATION_JSON)
                .content("{\"installationId\":\"x\"}")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/devices/current")).andExpect(status().isUnauthorized());
    }

    @Test
    void registeringTheSamePhoneTwiceAtOnceWorks() throws Exception {
        JsonNode login = logIn("user-" + UUID.randomUUID());
        JsonNode other = logIn("other-" + UUID.randomUUID());
        CyclicBarrier start = new CyclicBarrier(4);
        try (ExecutorService threads = Executors.newFixedThreadPool(4)) {
            List<Callable<Integer>> calls = List.of(login, login, other, other).stream()
                    .<Callable<Integer>>map(who -> () -> {
                        start.await();
                        return register(who, phone).andReturn().getResponse().getStatus();
                    }).toList();
            for (Future<Integer> answer : threads.invokeAll(calls)) {
                assertThat(answer.get()).isEqualTo(204);
            }
        }

        assertThat(ownersOf(phone)).hasSize(1);
    }

    private List<String> ownersOf(String installationId) {
        return jdbc.queryForList("SELECT a.username FROM push_devices d JOIN login_sessions s ON s.id = d.session_id"
                + " JOIN accounts a ON a.external_id = s.account_id WHERE d.installation_id = ?", String.class,
                installationId);
    }

    private JsonNode logIn(String username) throws Exception {
        return json(mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"email\":\"%s@example.com\",\"password\":\"s3cret-pass\"}"
                        .formatted(username, username)))
                .andExpect(status().isCreated()));
    }

    private ResultActions send(String action, JsonNode login) throws Exception {
        return mockMvc.perform(post("/api/auth/" + action).contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + login.get("refreshToken").asText() + "\"}"));
    }

    private ResultActions register(JsonNode login, String installationId) throws Exception {
        return register(login.get("accessToken").asText(), "{\"installationId\":\"" + installationId + "\"}");
    }

    private ResultActions register(String accessToken, String body) throws Exception {
        return mockMvc.perform(put("/api/devices/current").header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions turnOff(JsonNode login) throws Exception {
        return mockMvc.perform(delete("/api/devices/current")
                .header("Authorization", "Bearer " + login.get("accessToken").asText()));
    }

    private JsonNode json(ResultActions answer) throws Exception {
        return objectMapper.readTree(answer.andReturn().getResponse().getContentAsString());
    }
}
