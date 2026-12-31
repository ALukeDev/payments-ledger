package io.github.alukedev.ledger.login;

import io.github.alukedev.ledger.security.CurrentSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

class SessionAuthenticationFilter extends OncePerRequestFilter {

    private final SessionRepository sessions;

    SessionAuthenticationFilter(SessionRepository sessions) {
        this.sessions = sessions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        LoginCookie.SESSION.read(request).ifPresent(token -> sessions.findActive(token, Instant.now())
                .ifPresent(SessionAuthenticationFilter::authenticate));
        chain.doFilter(request, response);
    }

    private static void authenticate(CurrentSession session) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                new PreAuthenticatedAuthenticationToken(session, null, List.of()));
        SecurityContextHolder.setContext(context);
    }
}
