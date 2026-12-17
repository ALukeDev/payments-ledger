package io.github.alukedev.ledger.user;

import java.time.Instant;
import java.time.ZoneOffset;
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

    public boolean createUnlessRegistered(String email, String name, String passwordHash, Instant now) {
        return jdbc.sql("""
                        INSERT INTO users (email, name, password_hash, created_at)
                        VALUES (:email, :name, :passwordHash, :now)
                        ON CONFLICT (email) DO NOTHING
                        """)
                .param("email", email)
                .param("name", name)
                .param("passwordHash", passwordHash)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update() == 1;
    }
}
