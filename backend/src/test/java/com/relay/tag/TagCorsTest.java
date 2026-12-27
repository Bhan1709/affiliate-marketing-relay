package com.relay.tag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.relay.MySqlTest;

@SpringBootTest
@AutoConfigureMockMvc
public class TagCorsTest extends MySqlTest {

    private static final String REGISTERED_SHOP = "https://shop.acme.test";
    private static final String DEMO_SHOP = "http://localhost:4173";

    private static final String SALE = """
            {"program":"acme","eventType":"Online Sale","orderRef":"CORS-1",
             "amount":10.00,"currency":"USD"}
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void cleanConversions() {
        jdbc.sql("DELETE FROM outbox_event").update();
        jdbc.sql("DELETE FROM conversion_item").update();
        jdbc.sql("DELETE FROM conversion").update();
    }

    @Test
    void allowsPreflightFromARegisteredShopDomain() throws Exception {
        preflight(REGISTERED_SHOP)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, REGISTERED_SHOP))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS,
                        org.hamcrest.Matchers.containsString("POST")))
                .andExpect(header().exists(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS));
    }

    @Test
    void rejectsPreflightFromAnUnregisteredOrigin() throws Exception {
        preflight("https://evil.test")
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void rejectsPlainHttpForARegisteredDomain() throws Exception {
        preflight("http://shop.acme.test")
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsTheLocalDemoShopOnlyOnConfiguredOrigins() throws Exception {
        preflight(DEMO_SHOP)
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, DEMO_SHOP));

        preflight("http://localhost:9999")
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsANullOrigin() throws Exception {
        preflight("null")
                .andExpect(status().isForbidden());
    }

    @Test
    void allowsAnActualRequestFromARegisteredShop() throws Exception {
        mvc.perform(saleFrom(REGISTERED_SHOP))
                .andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, REGISTERED_SHOP));
    }

    @Test
    void rejectsAnActualRequestFromAnUnregisteredOrigin() throws Exception {
        mvc.perform(saleFrom("https://evil.test"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));

        assertThat(jdbc.sql("SELECT COUNT(*) FROM conversion").query(Long.class).single()).isZero();
    }

    private ResultActions preflight(String origin) throws Exception {
        return mvc.perform(options("/api/v1/conversions")
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type"));
    }

    private MockHttpServletRequestBuilder saleFrom(String origin) {
        return post("/api/v1/conversions")
                .header(HttpHeaders.ORIGIN, origin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(SALE);
    }
}
