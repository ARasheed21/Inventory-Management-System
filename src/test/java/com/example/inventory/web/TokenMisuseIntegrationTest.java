package com.example.inventory.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntity;
import com.example.inventory.infrastructure.persistence.jpa.AccountJpaEntityRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TokenMisuseIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccountJpaEntityRepository accounts;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String accessToken;
    private String refreshToken;

    @BeforeEach
    void login() throws Exception {
        JsonNode tokens = objectMapper.readTree(mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"customer\",\"password\":\"customer\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        accessToken = tokens.get("accessToken").asText();
        refreshToken = tokens.get("refreshToken").asText();
    }

    @Test
    void refreshTokenIsRefusedAsAnAccessToken() throws Exception {
        mockMvc.perform(get("/api/orders").header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + refreshToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokenDiesWithItsAccountEvenIfTheUsernameIsReused() throws Exception {
        String username = "user-" + UUID.randomUUID();
        AccountJpaEntity first = accounts.save(account(username));
        String oldToken = objectMapper.readTree(mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"s3cret-pass\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asText();

        accounts.delete(first);
        accounts.save(account(username));

        mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + oldToken + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    private AccountJpaEntity account(String username) {
        return new AccountJpaEntity(UUID.randomUUID().toString(), username, username + "@example.com",
                passwordEncoder.encode("s3cret-pass"), List.of("CUSTOMER"));
    }

    @Test
    void accessTokenIsRefusedAsARefreshToken() throws Exception {
        mockMvc.perform(post("/api/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + accessToken + "\"}"))
                .andExpect(status().isUnauthorized());
    }
}
