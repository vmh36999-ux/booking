package com.bookingplatform.pricing.infrastructure.persistence;

import com.bookingplatform.pricing.domain.model.DailyRate;
import com.bookingplatform.pricing.domain.port.DailyRateRepository;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcDailyRateRepository implements DailyRateRepository {

    /**
     * generate_series(0, days-1) sinh 0..days-1; "ngày + số" ra ngày tiếp theo. ON
     * CONFLICT ... DO UPDATE: đêm đã có thì ghi đè.
     */
    private static final String UPSERT_SQL = """
            INSERT INTO daily_rate (rate_plan_id, night, amount_minor)
            SELECT ?::uuid, (?::date + g), ?::bigint
              FROM generate_series(0, ?::int - 1) AS g
            ON CONFLICT (rate_plan_id, night) DO UPDATE SET amount_minor = EXCLUDED.amount_minor
            """;

    private final JdbcTemplate jdbc;

    public JdbcDailyRateRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<LocalDate, Long> findAmounts(UUID ratePlanId, LocalDate from, LocalDate to) {
        Map<LocalDate, Long> result = new HashMap<>();
        jdbc.query("SELECT night, amount_minor FROM daily_rate WHERE rate_plan_id = ? AND night >= ? AND night < ?",
                (RowCallbackHandler) rs -> result.put(rs.getObject("night", LocalDate.class),
                        rs.getLong("amount_minor")),
                ratePlanId, from, to);
        return result;
    }

    @Override
    public int upsertRange(UUID ratePlanId, LocalDate from, LocalDate to, long amountMinor) {
        int days = (int) java.time.temporal.ChronoUnit.DAYS.between(from, to);
        return jdbc.update(UPSERT_SQL, ratePlanId, from, amountMinor, days);
    }

    @Override
    public int deleteRange(UUID ratePlanId, LocalDate from, LocalDate to) {
        return jdbc.update("DELETE FROM daily_rate WHERE rate_plan_id = ? AND night >= ? AND night < ?", ratePlanId,
                from, to);
    }

    @Override
    public List<DailyRate> list(UUID ratePlanId, LocalDate from, LocalDate to) {
        return jdbc.query(
                "SELECT night, amount_minor FROM daily_rate WHERE rate_plan_id = ? AND night >= ? AND night < ? ORDER BY night",
                (rs, i) -> new DailyRate(rs.getObject("night", LocalDate.class), rs.getLong("amount_minor")),
                ratePlanId, from, to);
    }
}
