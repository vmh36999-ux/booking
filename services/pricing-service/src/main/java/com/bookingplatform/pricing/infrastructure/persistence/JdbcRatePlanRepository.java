package com.bookingplatform.pricing.infrastructure.persistence;

import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRatePlanRepository implements RatePlanRepository {

    private static final String SELECT = """
            SELECT id, room_type_id, property_id, name, base_amount_minor, currency, cancellation_policy,
                   is_default, created_at, updated_at
              FROM rate_plan
            """;

    private static final RowMapper<RatePlan> MAPPER = (rs, i) -> new RatePlan(
            rs.getObject("id", UUID.class),
            rs.getObject("room_type_id", UUID.class),
            rs.getObject("property_id", UUID.class),
            rs.getString("name"),
            rs.getLong("base_amount_minor"),
            rs.getString("currency"),
            CancellationPolicy.valueOf(rs.getString("cancellation_policy")),
            rs.getBoolean("is_default"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant(),
            rs.getObject("updated_at", OffsetDateTime.class).toInstant());

    private final JdbcTemplate jdbc;

    public JdbcRatePlanRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public RatePlan insert(RatePlan plan) {
        jdbc.update("""
                INSERT INTO rate_plan (id, room_type_id, property_id, name, base_amount_minor, currency,
                                       cancellation_policy, is_default, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                plan.id(), plan.roomTypeId(), plan.propertyId(), plan.name(), plan.baseAmountMinor(), plan.currency(),
                plan.cancellationPolicy().name(), plan.isDefault(), ts(plan.createdAt()), ts(plan.updatedAt()));
        return plan;
    }

    @Override
    public Optional<RatePlan> findById(UUID id) {
        return jdbc.query(SELECT + " WHERE id = ?", MAPPER, id).stream().findFirst();
    }

    @Override
    public List<RatePlan> findByRoomType(UUID roomTypeId) {
        return jdbc.query(SELECT + " WHERE room_type_id = ? ORDER BY is_default DESC, created_at, id", MAPPER,
                roomTypeId);
    }

    @Override
    public Optional<RatePlan> findDefaultByRoomType(UUID roomTypeId) {
        return jdbc.query(SELECT + " WHERE room_type_id = ? AND is_default", MAPPER, roomTypeId).stream().findFirst();
    }

    @Override
    public void update(RatePlan plan) {
        jdbc.update(
                "UPDATE rate_plan SET name = ?, base_amount_minor = ?, cancellation_policy = ?, updated_at = ? WHERE id = ?",
                plan.name(), plan.baseAmountMinor(), plan.cancellationPolicy().name(), ts(plan.updatedAt()), plan.id());
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }
}
