package io.github.alukedev.ledger.login;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SignOut {

    private final SessionRepository sessions;
    private final TrustedDeviceRepository devices;

    SignOut(SessionRepository sessions, TrustedDeviceRepository devices) {
        this.sessions = sessions;
        this.devices = devices;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void everywhere(UUID userId) {
        sessions.deleteAll(userId);
        devices.deleteAll(userId);
    }
}
