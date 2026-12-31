package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.CurrentSession;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class StepUp {

    private final LoginProperties properties;

    StepUp(LoginProperties properties) {
        this.properties = properties;
    }

    public void requireRecentPassword(CurrentSession session) {
        Instant oldestAllowed = Instant.now().minus(properties.reauthenticationLifetime());
        if (!session.authenticatedAt().isAfter(oldestAllowed)) {
            throw new ReauthenticationRequiredException();
        }
    }
}
