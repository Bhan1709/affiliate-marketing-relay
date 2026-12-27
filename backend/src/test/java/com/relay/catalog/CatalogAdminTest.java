package com.relay.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.AfterEach;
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

import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogAdminTest extends MySqlTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private JdbcClient jdbc;

    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        cleanTestPrograms();
        adminToken = TestTokens.adminToken(mvc, json);
    }

    @AfterEach
    void tearDown() {
        cleanTestPrograms();
    }

    @Test
    void listsTheSeededProgramAndItsSetup() throws Exception {
        mvc.perform(get("/api/v1/programs").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("acme"))
                .andExpect(jsonPath("$[0].defaultCreditPolicy").value("LAST_CLICK"))
                .andExpect(jsonPath("$[0].referralWindowDays").value(30));

        mvc.perform(get("/api/v1/event-types").param("program", "acme")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Online Sale"))
                .andExpect(jsonPath("$[0].payoutType").value("PERCENT"))
                .andExpect(jsonPath("$[0].defaultPayout").value(8.0));

        mvc.perform(get("/api/v1/links").param("program", "acme")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.token == 'demoAcme0001')].url")
                        .value(org.hamcrest.Matchers.hasItem("http://localhost:8080/c/demoAcme0001")))
                .andExpect(jsonPath("$[?(@.token == 'demoAcme0001')].tagSnippet")
                        .value(org.hamcrest.Matchers.hasItem(containsString("data-program','acme'"))));
    }

    @Test
    void createsAndUpdatesAProgram() throws Exception {
        long id = createProgram("it-outdoors");
        mvc.perform(put("/api/v1/programs/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"It Outdoors Club","trackingDomain":"go.it-outdoors.test",
                                 "siteDomain":"shop.it-outdoors.test","referralWindowDays":21,
                                 "defaultCreditPolicy":"FIRST_CLICK"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("It Outdoors Club"))
                .andExpect(jsonPath("$.referralWindowDays").value(21))
                .andExpect(jsonPath("$.defaultCreditPolicy").value("FIRST_CLICK"))
                .andExpect(jsonPath("$.slug").value("it-outdoors"));

        assertThat(jdbc.sql("SELECT referral_window_days FROM program WHERE id = :id")
                .param("id", id).query(Integer.class).single()).isEqualTo(21);

        mvc.perform(post("/api/v1/programs")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(programJson("it-outdoors")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("A program with slug 'it-outdoors' already exists"));
    }

    @Test
    void addsPartnersWithGeneratedSlugsAndCanPauseThem() throws Exception {
        long programId = createProgram("it-partners");
        String first = """
                {"programId":%d,"name":"Trail Guides"}
                """.formatted(programId);
        MvcResult created = mvc.perform(post("/api/v1/partners")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(first))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Trail Guides"))
                .andExpect(jsonPath("$.slug").value("trail-guides"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        long partnerId = json.readTree(created.getResponse().getContentAsString())
                .get("id").asLong();

        mvc.perform(post("/api/v1/partners")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(first))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("trail-guides-2"));

        mvc.perform(put("/api/v1/partners/{id}", partnerId)
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Trail Guides","status":"PAUSED"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"));

        mvc.perform(get("/api/v1/partners").param("program", "it-partners")
                        .header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void addsAndEditsEventTypesWithPayoutRules() throws Exception {
        long programId = createProgram("it-events");
        String valid = """
                {"programId":%d,"name":"Demo Sale","kind":"SALE",
                 "defaultPayout":12.5,"payoutType":"PERCENT"}
                """.formatted(programId);
        MvcResult created = mvc.perform(post("/api/v1/event-types")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payoutType").value("PERCENT"))
                .andExpect(jsonPath("$.payoutCurrency").value("USD"))
                .andReturn();
        long eventTypeId = json.readTree(created.getResponse().getContentAsString())
                .get("id").asLong();
        assertThat(jdbc.sql("SELECT default_payout FROM event_type WHERE id = :id")
                .param("id", eventTypeId).query(BigDecimal.class).single())
                .isEqualByComparingTo("12.5");

        mvc.perform(post("/api/v1/event-types")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(valid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("An event type named 'Demo Sale' already exists for this program"));

        mvc.perform(post("/api/v1/event-types")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":%d,"name":"Impossible","kind":"LEAD",
                                 "defaultPayout":120,"payoutType":"PERCENT"}
                                """.formatted(programId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("A percentage payout must be between 0 and 100"));

        mvc.perform(put("/api/v1/event-types/{id}", eventTypeId)
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Demo Sale","kind":"SALE",
                                 "defaultPayout":5,"payoutType":"FLAT"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payoutType").value("FLAT"))
                .andExpect(jsonPath("$.defaultPayout").value(5.0));
    }

    @Test
    void createsTrackingLinksWithUrlAndTagSnippet() throws Exception {
        long programId = createProgram("it-links");
        long partnerId = createPartner(programId, "Link Partner");
        long eventTypeId = createEventType(programId, "Link Event");

        MvcResult created = mvc.perform(post("/api/v1/links")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":%d,"partnerId":%d,"eventTypeId":%d,
                                 "destinationUrl":"https://shop.acme.test/landing?x=1",
                                 "campaign":"spring","priority":7}
                                """.formatted(programId, partnerId, eventTypeId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.priority").value(7))
                .andExpect(jsonPath("$.campaign").value("spring"))
                .andExpect(jsonPath("$.url").value(containsString("/c/")))
                .andExpect(jsonPath("$.tagSnippet").value(containsString("data-program','it-links'")))
                .andExpect(jsonPath("$.tagSnippet").value(containsString("data-event-type','Link Event'")))
                .andReturn();
        var body = json.readTree(created.getResponse().getContentAsString());
        String token = body.get("token").asString();
        assertThat(token).hasSize(12);
        assertThat(body.get("url").asString()).endsWith("/c/" + token);
        assertThat(jdbc.sql("SELECT COUNT(*) FROM tracking_link WHERE token = :token")
                .param("token", token).query(Long.class).single()).isEqualTo(1);

        mvc.perform(post("/api/v1/links")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":%d,"partnerId":%d,"eventTypeId":%d,
                                 "destinationUrl":"javascript:alert(1)"}
                                """.formatted(programId, partnerId, eventTypeId)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail")
                        .value("destinationUrl must be an absolute http or https URL"));

        // Seeded partner 1 belongs to acme, not to this test program.
        mvc.perform(post("/api/v1/links")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":%d,"partnerId":1,"eventTypeId":%d,
                                 "destinationUrl":"https://shop.acme.test/landing"}
                                """.formatted(programId, eventTypeId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Partner 1 does not belong to this program"));
    }

    private long createProgram(String slug) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/programs")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(programJson(slug)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value(slug))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private static String programJson(String slug) {
        return """
                {"name":"Integration Program","slug":"%s",
                 "trackingDomain":"go.%s.test","siteDomain":"shop.%s.test",
                 "referralWindowDays":14,"defaultCreditPolicy":"LAST_CLICK",
                 "currencyCode":"USD"}
                """.formatted(slug, slug, slug);
    }

    private long createPartner(long programId, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/partners")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":%d,"name":"%s"}
                                """.formatted(programId, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createEventType(long programId, String name) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/event-types")
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"programId":%d,"name":"%s","kind":"SALE",
                                 "defaultPayout":5,"payoutType":"FLAT"}
                                """.formatted(programId, name)))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private void cleanTestPrograms() {
        String testPrograms = "SELECT id FROM program WHERE slug LIKE 'it-%'";
        jdbc.sql("DELETE FROM tracking_link WHERE program_id IN (" + testPrograms + ")").update();
        jdbc.sql("DELETE FROM event_type WHERE program_id IN (" + testPrograms + ")").update();
        jdbc.sql("DELETE FROM partner WHERE program_id IN (" + testPrograms + ")").update();
        jdbc.sql("DELETE FROM program WHERE slug LIKE 'it-%'").update();
    }

    private String bearer() {
        return TestTokens.bearer(adminToken);
    }
}
