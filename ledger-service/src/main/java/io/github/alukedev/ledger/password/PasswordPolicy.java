package io.github.alukedev.ledger.password;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.security.authentication.password.CompromisedPasswordChecker;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class PasswordPolicy {

    private final CompromisedPasswordChecker breachedPasswords;
    private final PasswordEncoder passwordEncoder;
    private final ObservationRegistry observations;

    PasswordPolicy(
            CompromisedPasswordChecker breachedPasswords,
            PasswordEncoder passwordEncoder,
            ObservationRegistry observations) {
        this.breachedPasswords = breachedPasswords;
        this.passwordEncoder = passwordEncoder;
        this.observations = observations;
    }

    public String hashNewPassword(String password) {
        boolean breached = Observation.createNotStarted("ledger.password.breach-check", observations)
                .observe(() -> breachedPasswords.check(password).isCompromised());
        if (breached) {
            throw new BreachedPasswordException();
        }
        return Observation.createNotStarted("ledger.password.hash", observations)
                .observe(() -> passwordEncoder.encode(password));
    }
}
