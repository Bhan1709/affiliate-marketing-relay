package com.relay.tag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.relay.MySqlTest;

@SpringBootTest
@AutoConfigureMockMvc
public class TagScriptTest extends MySqlTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void servesTheBundledTagUnderTenKilobytes() throws Exception {
        MvcResult result = mvc.perform(get("/tag.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("javascript")))
                .andReturn();

        byte[] body = result.getResponse().getContentAsByteArray();
        assertThat(body.length).isGreaterThan(0).isLessThan(10 * 1024);
        assertThat(new String(body, StandardCharsets.UTF_8))
                .contains("sendBeacon")
                .contains("/api/v1/conversions");
    }
}
