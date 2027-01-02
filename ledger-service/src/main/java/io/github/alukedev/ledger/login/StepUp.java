package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.CurrentSession;
import io.github.alukedev.ledger.user.UserRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class StepUp {

    private final UserRepository users;
    private final LoginProperties properties;

    StepUp(UserRepository users, LoginProperties properties) {
        this.users = users;
        this.properties = properties;
    }

    public void requireRecentPassword(CurrentSession session) {
        Instant oldestAllowed = Instant.now().minus(properties.reauthenticationLifetime());
        if (!session.authenticatedAt().isAfter(oldestAllowed) && !users.isDemoUser(session.userId())) {
            throw new ReauthenticationRequiredException();
        }
    }
}
