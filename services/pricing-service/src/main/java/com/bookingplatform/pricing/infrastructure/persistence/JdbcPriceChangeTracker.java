package com.bookingplatform.pricing.infrastructure.persistence;

import com.bookingplatform.pricing.domain.model.PriceFrom;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPriceChangeTracker implements PriceChangeTracker {

    /**
     * Giá một đêm thấp nhất của khách sạn = nhỏ nhất của (giá gốc, giá riêng thấp
     * nhất từ ngày "from") qua mọi rate plan.
     */
    private static final String PRICE_FROM_SQL = """
            SELECT rp.currency AS currency,
                   min(LEAST(rp.base_amount_minor, COALESCE(d.min_amount, rp.base_amount_minor))) AS price_from
              FROM rate_plan rp
              LEFT JOIN (SELECT rate_plan_id, min(amount_minor) AS min_amount
                           FROM daily_rate
                          WHERE night >= ?
                          GROUP BY rate_plan_id) d ON d.rate_plan_id = rp.id
             WHERE rp.property_id = ?
             GROUP BY rp.currency
             ORDER BY rp.currency
             LIMIT 1
            """;

    private final JdbcTemplate jdbc;

    public JdbcPriceChangeTracker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Đánh dấu lại nhiều lần chỉ làm mới thời điểm của MỘT dòng: đây là chỗ "gom".
     */
    @Override
    public void markChanged(UUID propertyId, Instant now) {
        jdbc.update("INSERT INTO price_change_pending (property_id, changed_at) VALUES (?, ?) "
                + "ON CONFLICT (property_id) DO UPDATE SET changed_at = EXCLUDED.changed_at", propertyId,
                Timestamp.from(now));
    }

    /**
     * FOR UPDATE SKIP LOCKED: chạy nhiều bản service cùng lúc thì mỗi bản lấy một
     * phần khác nhau, không giẫm chân nhau.
     */
    @Override
    public List<UUID> lockPending(int limit) {
        return jdbc.query(
                "SELECT property_id FROM price_change_pending ORDER BY changed_at LIMIT ? FOR UPDATE SKIP LOCKED",
                (rs, i) -> rs.getObject("property_id", UUID.class), limit);
    }

    @Override
    public void clear(Collection<UUID> propertyIds) {
        List<Object[]> args = propertyIds.stream().map(id -> new Object[] { id }).toList();
        jdbc.batchUpdate("DELETE FROM price_change_pending WHERE property_id = ?", args);
    }

    @Override
    public Optional<PriceFrom> priceFrom(UUID propertyId, LocalDate from) {
        List<PriceFrom> rows = jdbc.query(PRICE_FROM_SQL,
                (rs, i) -> new PriceFrom(rs.getString("currency"), rs.getLong("price_from")), from, propertyId);
        return rows.stream().findFirst();
    }
}
