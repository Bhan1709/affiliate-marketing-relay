package com.relay;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.mysql.MySQLContainer;

public abstract class MySqlTest {
    private static final MySQLContainer MYSQL = newMysql();

    static {
        MYSQL.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        // Test classes call the worker directly so no background tick races their asserts.
        registry.add("relay.attribution.worker.enabled", () -> "false");
    }

    // Defined separately to prevent the leaked closeable warning from the @Container field.
    private static MySQLContainer newMysql() {
        MySQLContainer container = new MySQLContainer("mysql:8.4");
        container.withDatabaseName("relay");
        container.withUsername("relay");
        container.withPassword("relaypw");
        return container;
    }
}
