package io.github.alukedev.ledger.user;

import static io.github.alukedev.ledger.database.Timestamps.utc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean existsByEmail(String email) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM users WHERE email = :email)")
                .param("email", email)
                .query(Boolean.class)
                .single();
    }

    public Optional<User> findById(UUID id) {
        return jdbc.sql("SELECT id, email, name FROM users WHERE id = :id")
                .param("id", id)
                .query(User.class)
                .optional();
    }

    public Optional<StoredPassword> findPassword(String email) {
        return jdbc.sql("SELECT id AS user_id, password_hash AS hash FROM users WHERE email = :email AND NOT demo")
                .param("email", email)
                .query(StoredPassword.class)
                .optional();
    }

    public Optional<UUID> createUnlessRegistered(String email, String name, String passwordHash, Instant now) {
        return jdbc.sql("""
                        INSERT INTO users (email, name, password_hash, created_at)
                        VALUES (:email, :name, :passwordHash, :now)
                        ON CONFLICT (email) DO NOTHING
                        RETURNING id
                        """)
                .param("email", email)
                .param("name", name)
                .param("passwordHash", passwordHash)
                .param("now", utc(now))
                .query(UUID.class)
                .optional();
    }

    public UUID createDemoUser(String key, String name, Instant now) {
        String email = key + "@demo.invalid";
        return jdbc.sql("""
                        INSERT INTO users (email, name, created_at, demo) VALUES (:email, :name, :now, true)
                        ON CONFLICT (email) DO NOTHING
                        RETURNING id
                        """)
                .param("email", email)
                .param("name", name)
                .param("now", utc(now))
                .query(UUID.class)
                .optional()
                .orElseGet(() -> jdbc.sql("SELECT id FROM users WHERE email = :email")
                        .param("email", email)
                        .query(UUID.class)
                        .single());
    }

    public boolean isDemoUser(UUID id) {
        return jdbc.sql("SELECT demo FROM users WHERE id = :id").param("id", id).query(Boolean.class).single();
    }

    public long lockAndCountDemoUsers() {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtext('demo_users'))").query((row, number) -> number).single();
        return jdbc.sql("SELECT count(*) FROM users WHERE demo").query(Long.class).single();
    }

    public Optional<UUID> changePassword(String email, String passwordHash) {
        return jdbc.sql("UPDATE users SET password_hash = :passwordHash WHERE email = :email RETURNING id")
                .param("email", email)
                .param("passwordHash", passwordHash)
                .query(UUID.class)
                .optional();
    }
}
