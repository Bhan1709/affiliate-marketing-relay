package com.relay.tag;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ConversionRepository {
    private static final String INSERT_CONVERSION = """
            INSERT INTO conversion
              (program_id, event_type_id, order_ref, amount, currency, click_id,
               visitor_key, source, occurred_at)
            VALUES
              (:programId, :eventTypeId, :orderRef, :amount, :currency, :clickId,
               :visitorKey, :source, :occurredAt)
            """;

    private static final String INSERT_ITEM = """
            INSERT INTO conversion_item (conversion_id, sku, quantity, price)
            VALUES (:conversionId, :sku, :quantity, :price)
            """;

    private static final String INSERT_OUTBOX = """
            INSERT INTO outbox_event (event_type, aggregate_id)
            VALUES ('CONVERSION_RECEIVED', :conversionId)
            """;

    private static final String FIND_BY_ORDER_KEY = """
            SELECT id, order_ref, status
            FROM conversion
            WHERE program_id = :programId
              AND event_type_id = :eventTypeId
              AND order_ref = :orderRef
            """;

    private final JdbcClient jdbc;

    public ConversionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long insertConversion(long programId, long eventTypeId, String orderRef,
                                 BigDecimal amount, String currency, String clickId,
                                 String visitorKey, String source, LocalDateTime occurredAtUtc) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.sql(INSERT_CONVERSION)
                .param("programId", programId)
                .param("eventTypeId", eventTypeId)
                .param("orderRef", orderRef)
                .param("amount", amount)
                .param("currency", currency)
                .param("clickId", clickId)
                .param("visitorKey", visitorKey)
                .param("source", source)
                .param("occurredAt", occurredAtUtc)
                .update(key);
        return key.getKey().longValue();
    }

    public void insertItem(long conversionId, ConversionRequest.Item item) {
        jdbc.sql(INSERT_ITEM)
                .param("conversionId", conversionId)
                .param("sku", item.sku())
                .param("quantity", item.quantity())
                .param("price", item.price())
                .update();
    }

    /** One note saying this conversion still needs attributing. */
    public void insertOutboxNote(long conversionId) {
        jdbc.sql(INSERT_OUTBOX)
                .param("conversionId", conversionId)
                .update();
    }

    public Optional<ExistingConversion> findByOrderKey(long programId, long eventTypeId,
                                                       String orderRef) {
        return jdbc.sql(FIND_BY_ORDER_KEY)
                .param("programId", programId)
                .param("eventTypeId", eventTypeId)
                .param("orderRef", orderRef)
                .query((rs, rowNum) -> new ExistingConversion(
                        rs.getLong("id"), rs.getString("order_ref"), rs.getString("status")))
                .optional();
    }

    public record ExistingConversion(long id, String orderRef, String status) {
    }
}
