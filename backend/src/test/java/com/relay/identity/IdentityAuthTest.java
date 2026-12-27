package com.relay.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.relay.MySqlTest;
import com.relay.TestTokens;
import com.relay.reporting.LiveEvents;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityAuthTest extends MySqlTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private LiveEvents liveEvents;

    @BeforeEach
    void cleanTokens() {
        jdbc.sql("DELETE FROM auth_token").update();
    }

    @Test
    void signsInWithTheSeededAdminAndReturnsTheCurrentUser() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":" Admin@Relay.test ","password":"relay-demo-123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value("admin@relay.test"))
                .andExpect(jsonPath("$.user.displayName").value("Demo Admin"))
                .andExpect(jsonPath("$.user.role").value("admin"))
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(body).get("token").asString();

        mvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@relay.test"))
                .andExpect(jsonPath("$.role").value("admin"));

        // Only the hash of the raw token is ever stored.
        String storedHash = jdbc.sql("SELECT token_hash FROM auth_token WHERE kind = 'SESSION'")
                .query(String.class).single();
        assertThat(storedHash).hasSize(64).isNotEqualTo(token);
        assertThat(storedHash).isEqualTo(TokenHash.of(token));
    }

    @Test
    void rejectsAWrongPasswordOrUnknownEmailWithProblemJson() throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin@relay.test","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Email or password is incorrect"));

        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nobody@relay.test","password":"relay-demo-123"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Email or password is incorrect"));
    }

    @Test
    void requiresAValidBearerTokenOnConsoleEndpoints() throws Exception {
        mvc.perform(get("/api/v1/programs"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"));

        mvc.perform(get("/api/v1/programs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void viewersCanReadButOnlyAdminsCanWrite() throws Exception {
        String viewerToken = TestTokens.login(mvc, json, TestTokens.VIEWER, TestTokens.PASSWORD);

        mvc.perform(get("/api/v1/programs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("acme"));

        mvc.perform(post("/api/v1/partners")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + viewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":1,"name":"Viewer Attempt"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Forbidden"));

        String adminToken = TestTokens.adminToken(mvc, json);
        mvc.perform(get("/api/v1/programs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void logoutRevokesTheSessionToken() throws Exception {
        String token = TestTokens.adminToken(mvc, json);

        mvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void streamTokensAreShortLivedAndOnlyWorkInTheQueryString() throws Exception {
        String sessionToken = TestTokens.adminToken(mvc, json);
        String body = mvc.perform(post("/api/v1/auth/stream-token")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessionToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.expiresInSeconds").value(60))
                .andReturn().getResponse().getContentAsString();
        String streamToken = json.readTree(body).get("token").asString();

        // A stream token is not a login token.
        mvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + streamToken))
                .andExpect(status().isUnauthorized());

        // A login token in the URL is not a stream token.
        mvc.perform(get("/api/v1/stream/events").param("token", sessionToken))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

        MvcResult stream = mvc.perform(get("/api/v1/stream/events")
                        .param("token", streamToken)
                        .param("program", "acme"))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(liveEvents.subscriberCount()).isEqualTo(1);
        liveEvents.completeAll();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .asyncDispatch(stream))
                .andExpect(status().isOk());
    }

    @Test
    void anExpiredStreamTokenIsRejected() throws Exception {
        String sessionToken = TestTokens.adminToken(mvc, json);
        String body = mvc.perform(post("/api/v1/auth/stream-token")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + sessionToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String streamToken = json.readTree(body).get("token").asString();
        jdbc.sql("""
                UPDATE auth_token SET expires_at = DATE_SUB(expires_at, INTERVAL 2 MINUTE)
                WHERE kind = 'STREAM'
                """).update();

        mvc.perform(get("/api/v1/stream/events").param("token", streamToken))
                .andExpect(status().isUnauthorized());
    }
}
