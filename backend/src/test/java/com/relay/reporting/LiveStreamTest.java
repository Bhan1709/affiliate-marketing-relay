package com.relay.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import com.relay.MySqlTest;
import com.relay.TestTokens;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class LiveStreamTest extends MySqlTest {

    private static final String LINK_TOKEN = "rtLive000001";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private LiveEvents liveEvents;

    @Autowired
    private TransactionTemplate transactions;

    @BeforeEach
    void setUp() {
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, priority)
                VALUES (1, 1, 1, :token, 'https://shop.rt.test/live', 'live-test', 0)
                ON DUPLICATE KEY UPDATE active = 1
                """).param("token", LINK_TOKEN).update();
    }

    @AfterEach
    void tearDown() {
        liveEvents.completeAll();
        jdbc.sql("""
                DELETE c FROM click c
                JOIN tracking_link l ON l.id = c.tracking_link_id
                WHERE l.token = :token
                """).param("token", LINK_TOKEN).update();
        jdbc.sql("DELETE FROM tracking_link WHERE token = :token")
                .param("token", LINK_TOKEN).update();
    }

    @Test
    void clickIsStreamedToWatchersOfThatProgramOnly() throws Exception {
        MvcResult stream = openStream("acme");
        assertThat(liveEvents.subscriberCount()).isEqualTo(1);

        // A real click goes through the public redirect endpoint and publishes after commit.
        mvc.perform(get("/c/" + LINK_TOKEN)).andExpect(status().isFound());

        // An event for a different program never reaches this subscriber.
        liveEvents.broadcast(new LiveEvent(
                "OTHER_PROGRAM_EVENT", Instant.now(), 999_999L, Map.of("marker", "other-program")));
        String body = finishStream(stream);

        assertThat(body)
                .contains("event:ready")
                .contains("event:CLICK")
                .contains("\"destinationUrl\":\"https://shop.rt.test/live\"")
                .contains("\"campaign\":\"live-test\"")
                .contains("\"partnerId\":1")
                .doesNotContain("OTHER_PROGRAM_EVENT")
                .doesNotContain("other-program");
    }

    @Test
    void eventsAreOnlyBroadcastAfterTheirTransactionCommits() throws Exception {
        MvcResult stream = openStream("acme");

        transactions.executeWithoutResult(status -> {
            liveEvents.publishAfterCommit(new LiveEvent(
                    "ROLLED_BACK", Instant.now(), 1, Map.of("marker", "rolled-back-marker")));
            status.setRollbackOnly();
        });
        transactions.executeWithoutResult(status -> liveEvents.publishAfterCommit(
                new LiveEvent("COMMITTED", Instant.now(), 1, Map.of("marker", "committed-marker"))));

        String body = finishStream(stream);
        assertThat(body)
                .doesNotContain("ROLLED_BACK")
                .doesNotContain("rolled-back-marker")
                .contains("event:COMMITTED")
                .contains("committed-marker");
    }

    @Test
    void streamWithoutAProgramReceivesEveryProgram() throws Exception {
        MvcResult stream = openStream(null);

        liveEvents.broadcast(new LiveEvent(
                "ANY_PROGRAM_EVENT", Instant.now(), 424_242L, Map.of("marker", "any-program")));

        assertThat(finishStream(stream))
                .contains("event:ANY_PROGRAM_EVENT")
                .contains("any-program");
    }

    @Test
    void viewersCanOpenAStreamAndUnknownProgramsAreRejected() throws Exception {
        String viewerSession = TestTokens.login(mvc, json, TestTokens.VIEWER, TestTokens.PASSWORD);
        String viewerStreamToken = streamToken(viewerSession);

        MvcResult stream = mvc.perform(get("/api/v1/stream/events")
                        .param("token", viewerStreamToken).param("program", "acme"))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(liveEvents.subscriberCount()).isEqualTo(1);
        liveEvents.completeAll();
        mvc.perform(asyncDispatch(stream)).andExpect(status().isOk());

        mvc.perform(get("/api/v1/stream/events")
                        .param("token", viewerStreamToken).param("program", "no-such-program"))
                .andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/stream/events").param("program", "acme"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/v1/stream/events").param("token", viewerSession))
                .andExpect(status().isUnauthorized());
    }

    private MvcResult openStream(String program) throws Exception {
        String session = TestTokens.adminToken(mvc, json);
        String streamToken = streamToken(session);
        var request = get("/api/v1/stream/events").param("token", streamToken);
        if (program != null) {
            request.param("program", program);
        }
        return mvc.perform(request)
                .andExpect(request().asyncStarted())
                .andReturn();
    }

    private String streamToken(String sessionToken) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/stream-token")
                        .header(HttpHeaders.AUTHORIZATION, TestTokens.bearer(sessionToken)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asString();
    }

    private String finishStream(MvcResult stream) throws Exception {
        liveEvents.completeAll();
        return mvc.perform(asyncDispatch(stream))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }
}
