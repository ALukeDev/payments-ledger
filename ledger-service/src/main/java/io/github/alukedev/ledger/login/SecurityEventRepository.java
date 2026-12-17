package io.github.alukedev.ledger.login;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class SecurityEventRepository {

    private final JdbcClient jdbc;

    SecurityEventRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void record(@Nullable UUID userId, SecurityEventType type, ClientDetails client, Instant now) {
        jdbc.sql("""
                        INSERT INTO security_events (user_id, type, ip_address, device, created_at)
                        VALUES (:userId, :type, :ipAddress, :device, :now)
                        """)
                .param("userId", userId)
                .param("type", type.name())
                .param("ipAddress", client.ipAddress())
                .param("device", client.device())
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }
}
