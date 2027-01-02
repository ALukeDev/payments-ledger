package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.SecretToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SignIn {

    private final SessionRepository sessions;
    private final LoginProperties properties;
    private final CsrfTokenRepository csrfTokens;

    SignIn(SessionRepository sessions, LoginProperties properties, CsrfTokenRepository csrfTokens) {
        this.sessions = sessions;
        this.properties = properties;
        this.csrfTokens = csrfTokens;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public SecretToken begin(UUID userId, Instant now) {
        SecretToken session = SecretToken.generate();
        sessions.create(session, userId, now);
        return session;
    }

    public void addCookies(SecretToken session, HttpServletRequest request, HttpServletResponse response) {
        response.addHeader(
                HttpHeaders.SET_COOKIE, LoginCookie.SESSION.create(session, properties.sessionLifetime()));
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
    }
}
