package com.relay;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.ObjectMapper;

/** Small helper for console tests that need a real login token. */
public final class TestTokens {

    public static final String ADMIN = "admin@relay.test";
    public static final String VIEWER = "viewer@relay.test";
    public static final String PASSWORD = "relay-demo-123";

    private TestTokens() {
    }

    public static String login(MockMvc mvc, ObjectMapper json, String email, String password)
            throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asString();
    }

    public static String adminToken(MockMvc mvc, ObjectMapper json) throws Exception {
        return login(mvc, json, ADMIN, PASSWORD);
    }

    public static String bearer(String token) {
        return "Bearer " + token;
    }
}
