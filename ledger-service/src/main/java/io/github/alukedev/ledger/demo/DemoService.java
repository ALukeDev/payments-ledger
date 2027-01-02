package io.github.alukedev.ledger.demo;

import io.github.alukedev.ledger.account.SampleAccounts;
import io.github.alukedev.ledger.login.SignIn;
import io.github.alukedev.ledger.security.ClientDetails;
import io.github.alukedev.ledger.security.RateLimiter;
import io.github.alukedev.ledger.security.SecretToken;
import io.github.alukedev.ledger.security.SecurityEventRepository;
import io.github.alukedev.ledger.security.SecurityEventType;
import io.github.alukedev.ledger.security.TooManyAttemptsException;
import io.github.alukedev.ledger.user.UserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

@Service
@ConditionalOnBooleanProperty("ledger.demo.enabled")
class DemoService {

    private static final Logger log = LoggerFactory.getLogger(DemoService.class);
    private static final String VISITOR_NAME = "Demo visitor";

    private final UserRepository users;
    private final SampleAccounts sampleAccounts;
    private final SignIn signIn;
    private final RateLimiter limiter;
    private final SecurityEventRepository events;
    private final DemoProperties properties;
    private final TransactionOperations transactions;
    private final MeterRegistry meters;

    DemoService(
            UserRepository users,
            SampleAccounts sampleAccounts,
            SignIn signIn,
            RateLimiter limiter,
            SecurityEventRepository events,
            DemoProperties properties,
            TransactionOperations transactions,
            MeterRegistry meters) {
        this.users = users;
        this.sampleAccounts = sampleAccounts;
        this.signIn = signIn;
        this.limiter = limiter;
        this.events = events;
        this.properties = properties;
        this.transactions = transactions;
        this.meters = meters;
    }

    SecretToken start(ClientDetails client) {
        try {
            limiter.check("demo-ip:" + client.ipAddress(),
                    properties.usersPerIpAddress(), properties.requestWindow(), Instant.now());
        } catch (TooManyAttemptsException e) {
            count("too_many_attempts");
            throw e;
        }
        SecretToken session;
        try {
            session = transactions.execute(transaction -> createVisitor(client));
        } catch (DemoFullException e) {
            count("full");
            log.warn("Demo refused: no room for more users");
            throw e;
        }
        count("started");
        return session;
    }

    private SecretToken createVisitor(ClientDetails client) {
        if (users.lockAndCountDemoUsers() >= properties.maxUsers()) {
            throw new DemoFullException();
        }
        Instant now = Instant.now();
        UUID visitor = users.createDemoUser(UUID.randomUUID().toString(), VISITOR_NAME, now);
        UUID payee = users.createDemoUser("payee", DemoPayee.NAME, now);
        sampleAccounts.open(visitor, payee, DemoPayee.NAME, DemoPayee.ACCOUNT_NUMBER);
        events.record(visitor, SecurityEventType.DEMO_STARTED, client, now);
        return signIn.begin(visitor, now);
    }

    private void count(String outcome) {
        meters.counter("ledger.demo.starts", "outcome", outcome).increment();
    }
}
