package com.relay.click;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.relay.MySqlTest;

import jakarta.servlet.http.Cookie;

@SpringBootTest
@AutoConfigureMockMvc
public class ClickControllerTest extends MySqlTest {
    private static final Instant WHEN = Instant.parse("2026-01-01T12:10:00Z");
    private static final String CLICK_ID = "[0-9A-Z]{26}\\.[A-Za-z0-9_-]{6}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void reset() {
        given(clock.instant()).willReturn(WHEN);
        jdbc.sql("DELETE FROM click").update();
    }

    @Test
    void redirectsToTheDestinationWithAClickId() throws Exception {
        String location = redirectOf(get("/c/demoAcme0001"));

        assertThat(location)
                .matches("https://example\\.com/jackets/alpine\\?relaycid=" + CLICK_ID);
    }

    @Test
    void theSecondClickInsideTheWindowGetsTheSameId() throws Exception {
        String first = relaycidOf(get("/c/demoAcme0001"));
        String second = relaycidOf(get("/c/demoAcme0001"));

        assertThat(second).isEqualTo(first);
        assertThat(clickCount()).isEqualTo(1);
    }

    @Test
    void keepsTheQueryParametersTheDestinationAlreadyHad() throws Exception {
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, active)
                VALUES (1, 1, 1, 'demoAcmeQry1', 'https://example.com/jackets?size=XL', NULL, 1)
                ON DUPLICATE KEY UPDATE active = 1
                """).update();

        assertThat(redirectOf(get("/c/demoAcmeQry1")))
                .matches("https://example\\.com/jackets\\?size=XL&relaycid=" + CLICK_ID);
    }

    @Test
    void returnsNotFoundForAnUnknownToken() throws Exception {
        mvc.perform(get("/c/notARealOne")).andExpect(status().isNotFound());
    }

    @Test
    void returnsNotFoundForAnInactiveLink() throws Exception {
        jdbc.sql("""
                INSERT INTO tracking_link
                  (program_id, partner_id, event_type_id, token, destination_url, campaign, active)
                VALUES (1, 1, 1, 'demoAcmeOff1', 'https://example.com/off', NULL, 0)
                ON DUPLICATE KEY UPDATE active = 0
                """).update();

        mvc.perform(get("/c/demoAcmeOff1")).andExpect(status().isNotFound());
    }

    @Test
    void theCookieMakesTwoAddressesOneVisitor() throws Exception {
        String first = relaycidOf(withAddress(get("/c/demoAcme0001"), "203.0.113.7"));
        String second = relaycidOf(withAddress(get("/c/demoAcme0001"), "198.51.100.9"));

        assertThat(second).isEqualTo(first);
        assertThat(clickCount()).isEqualTo(1);
    }

    @Test
    void survivesAnOversizedUserAgent() throws Exception {
        String location = redirectOf(
                get("/c/demoAcme0001").header("User-Agent", "A".repeat(600)));

        assertThat(location).contains("relaycid=");
        assertThat(jdbc.sql("SELECT CHAR_LENGTH(user_agent) FROM click")
                .query(Integer.class).single()).isEqualTo(512);
    }

    private String redirectOf(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request)
                .andExpect(status().isFound())
                .andReturn().getResponse().getRedirectedUrl();
    }

    private String relaycidOf(MockHttpServletRequestBuilder request) throws Exception {
        String location = redirectOf(request);
        return location.substring(location.indexOf("relaycid=") + "relaycid=".length());
    }

    private MockHttpServletRequestBuilder withAddress(MockHttpServletRequestBuilder request,
                                                      String address) {
        return request.cookie(new Cookie("relay_pid", "profile-1"))
                .with(servletRequest -> {
                    servletRequest.setRemoteAddr(address);
                    return servletRequest;
                });
    }

    private long clickCount() {
        return jdbc.sql("SELECT COUNT(*) FROM click").query(Long.class).single();
    }
}
