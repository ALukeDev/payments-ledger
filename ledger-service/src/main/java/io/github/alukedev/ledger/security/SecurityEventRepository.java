package io.github.alukedev.ledger.security;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SecurityEventRepository {

    private final JdbcClient jdbc;

    SecurityEventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(@Nullable UUID userId, SecurityEventType type, ClientDetails client, Instant now) {
        jdbc.sql("""
                        INSERT INTO security_events (user_id, type, ip_address, device, created_at)
                        VALUES (:userId, :type, :ipAddress, :device, :now)
                        """)
                .param("userId", userId)
                .param("type", type.name())
                .param("ipAddress", client.ipAddress())
                .param("device", client.device())
                .param("now", utc(now))
                .update();
    }
}
