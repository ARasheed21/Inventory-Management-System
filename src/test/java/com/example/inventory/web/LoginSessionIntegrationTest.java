package com.example.inventory.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LoginSessionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private String username;
    private String registered;

    @BeforeEach
    void register() throws Exception {
        username = "user-" + UUID.randomUUID();
        registered = refreshToken(send("register", "{\"username\":\"%s\",\"email\":\"%s@example.com\",\"password\":\"s3cret-pass\"}"
                .formatted(username, username)).andExpect(status().isCreated()));
    }

    @Test
    void refreshingKeepsTheCustomerLoggedIn() throws Exception {
        JsonNode second = json(refresh(registered).andExpect(status().isOk()));
        String third = refreshToken(refresh(second.get("refreshToken").asText()).andExpect(status().isOk()));

        assertThat(third).isNotEqualTo(registered);
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + second.get("accessToken").asText()))
                .andExpect(status().isOk());
    }

    @Test
    void logoutStopsRefreshing() throws Exception {
        logout(registered);

        refresh(registered).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWithATokenThatWasAlreadyRefreshedStillLogsOut() throws Exception {
        String current = refreshToken(refresh(registered));

        logout(registered);

        refresh(current).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutLeavesOtherDevicesAlone() throws Exception {
        String phone = login();

        logout(registered);
        logout(registered);
        logout("not-a-token");

        refresh(phone).andExpect(status().isOk());
    }

    /** Apps add their access token to every request, and it has often expired by now. */
    @ParameterizedTest
    @CsvSource({ "refresh, 200", "logout, 204" })
    void anExpiredAccessTokenDoesNotGetInTheWay(String action, int expected) throws Exception {
        mockMvc.perform(post("/api/auth/" + action).header("Authorization", "Bearer expired")
                .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + registered + "\"}"))
                .andExpect(status().is(expected));
    }

    @Test
    void logoutNeedsAToken() throws Exception {
        send("logout", "{\"refreshToken\":\"\"}").andExpect(status().isBadRequest());
    }

    @Test
    void usingAnOldTokenAgainEndsThatLoginOnly() throws Exception {
        String phone = login();
        String current = refreshToken(refresh(registered));
        passTime(31);

        refresh(registered).andExpect(status().isUnauthorized());

        refresh(current).andExpect(status().isUnauthorized());
        refresh(phone).andExpect(status().isOk());
    }

    @Test
    void aTokenFromTwoRefreshesAgoIsOldEvenWithinThirtySeconds() throws Exception {
        String current = refreshToken(refresh(refreshToken(refresh(registered))));

        refresh(registered).andExpect(status().isUnauthorized());

        refresh(current).andExpect(status().isUnauthorized());
    }

    /** The answer to the first refresh got lost on the way to the phone. */
    @Test
    void aRepeatedRefreshIsAcceptedForThirtySeconds() throws Exception {
        String lost = refreshToken(refresh(registered));
        passTime(25);

        String received = refreshToken(refresh(registered).andExpect(status().isOk()));
        passTime(60);

        refresh(received).andExpect(status().isOk());
        refresh(lost).andExpect(status().isOk());
    }

    @Test
    void bothOfTwoRefreshesAtOnceGetTokensThatKeepWorking() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<String> refresh = () -> {
            start.await();
            return refreshToken(refresh(registered).andExpect(status().isOk()));
        };
        List<Future<String>> tokens;
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            tokens = threads.invokeAll(List.of(refresh, refresh));
        }
        passTime(60);

        refresh(tokens.get(0).get()).andExpect(status().isOk());
        refresh(tokens.get(1).get()).andExpect(status().isOk());
    }

    @Test
    void aLoginEndsSevenDaysAfterTheLastRefresh() throws Exception {
        passTime(7 * 24 * 60 * 60 + 1);
        refresh(registered).andExpect(status().isUnauthorized());

        login();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM login_sessions WHERE account_id = " + ACCOUNT_ID,
                Integer.class, username)).isEqualTo(1);
    }

    private static final String ACCOUNT_ID = "(SELECT external_id FROM accounts WHERE username = ?)";

    /** Moves the stored times of this customer's logins into the past. */
    private void passTime(int seconds) {
        jdbc.update("UPDATE login_sessions SET rotated_at = rotated_at - INTERVAL '1' SECOND * " + seconds
                + ", expires_at = expires_at - INTERVAL '1' SECOND * " + seconds
                + " WHERE account_id = " + ACCOUNT_ID, username);
    }

    private String login() throws Exception {
        return refreshToken(send("login", "{\"username\":\"%s\",\"password\":\"s3cret-pass\"}".formatted(username))
                .andExpect(status().isOk()));
    }

    private ResultActions refresh(String token) throws Exception {
        return send("refresh", "{\"refreshToken\":\"" + token + "\"}");
    }

    private void logout(String token) throws Exception {
        send("logout", "{\"refreshToken\":\"" + token + "\"}").andExpect(status().isNoContent());
    }

    private ResultActions send(String action, String body) throws Exception {
        return mockMvc.perform(post("/api/auth/" + action).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String refreshToken(ResultActions result) throws Exception {
        return json(result).get("refreshToken").asText();
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
