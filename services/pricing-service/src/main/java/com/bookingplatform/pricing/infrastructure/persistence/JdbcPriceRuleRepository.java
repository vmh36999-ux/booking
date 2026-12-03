package com.bookingplatform.pricing.infrastructure.persistence;

import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import com.bookingplatform.pricing.domain.port.PriceRuleRepository;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPriceRuleRepository implements PriceRuleRepository {
    private static final String SELECT = """
            SELECT id, rate_plan_id, type, priority, percent_basis_points, min_nights, valid_from, valid_to, created_at
              FROM price_rule
            """;

    private static final RowMapper<PriceRuleDefinition> MAPPER = (rs, i) -> new PriceRuleDefinition(
            rs.getObject("id", UUID.class),
            rs.getObject("rate_plan_id", UUID.class),
            RuleType.valueOf(rs.getString("type")),
            rs.getInt("priority"),
            rs.getInt("percent_basis_points"),
            rs.getObject("min_nights", Integer.class),
            rs.getObject("valid_from", LocalDate.class),
            rs.getObject("valid_to", LocalDate.class),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    public JdbcPriceRuleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Ép kiểu rõ ràng (?::int, ?::date) vì các cột này có thể là NULL. */
    @Override
    public PriceRuleDefinition insert(PriceRuleDefinition rule) {
        jdbc.update("""
                INSERT INTO price_rule (id, rate_plan_id, type, priority, percent_basis_points,
                                        min_nights, valid_from, valid_to, created_at)
                VALUES (?, ?, ?, ?, ?, ?::int, ?::date, ?::date, ?)
                """,
                rule.id(), rule.ratePlanId(), rule.type().name(), rule.priority(), rule.percentBasisPoints(),
                rule.minNights(), rule.validFrom(), rule.validTo(), Timestamp.from(rule.createdAt()));
        return rule;
    }

    @Override
    public List<PriceRuleDefinition> findByRatePlan(UUID ratePlanId) {
        return jdbc.query(SELECT + " WHERE rate_plan_id = ? ORDER BY priority, created_at, id", MAPPER, ratePlanId);
    }

    @Override
    public Optional<PriceRuleDefinition> findById(UUID id) {
        return jdbc.query(SELECT + " WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    @Override
    public boolean delete(UUID id) {
        return jdbc.update("DELETE FROM price_rule WHERE id = ?", id) == 1;
    }
}
