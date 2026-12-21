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
        return jdbc.sql("SELECT id AS user_id, password_hash AS hash FROM users WHERE email = :email")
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

    public Optional<UUID> changePassword(String email, String passwordHash) {
        return jdbc.sql("UPDATE users SET password_hash = :passwordHash WHERE email = :email RETURNING id")
                .param("email", email)
                .param("passwordHash", passwordHash)
                .query(UUID.class)
                .optional();
    }
}
