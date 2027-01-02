package io.github.alukedev.notifications;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionOperations;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class EmailSenderTest {

    @Autowired
    private EmailSender sender;

    @Autowired
    private NotificationQueue queue;

    @Autowired
    private OldNotificationCleanup cleanup;

    @Autowired
    private NotificationRepository notifications;

    @Autowired
    private NotificationsProperties properties;

    @Autowired
    private StubLedger ledger;

    @Autowired
    private Mailbox mailbox;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionOperations transactions;

    private final UUID account = UUID.randomUUID();
    private final String email = account + "@example.com";

    @BeforeEach
    void startWithAnEmptyQueue() {
        jdbc.sql("UPDATE notifications SET next_attempt_at = NULL").update();
        ledger.setEmail(account, email);
    }

    @AfterEach
    void bringLedgerBack() {
        ledger.setAvailable(true);
    }

    @Test
    void recipientIsEmailedOnce() {
        UUID id = add(account);

        sender.run();
        makeDue(id);
        sender.run();

        assertThat(mailbox.messagesTo(email)).singleElement().asString()
                .contains("You received £1,234.50 on 1 July 2026 at 13:00.");
        assertThat(find(id).sentAt()).isNotNull();
    }

    @Test
    void emailBelongsToTheTraceOfThePayment() {
        String traceId = UUID.randomUUID().toString().replace("-", "");
        add(account, "00-" + traceId + "-00f067aa0ba902b7-01");

        sender.run();

        assertThat(ledger.lastTraceParent()).contains(traceId);
    }

    @Test
    void sendsMoreThanOneBatchInOneRun() {
        for (int i = 0; i <= properties.email().batchSize(); i++) {
            add(account);
        }

        sender.run();

        assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE next_attempt_at IS NOT NULL")
                .query(Long.class).single()).isZero();
    }

    @Test
    void emailWaitsWhileLedgerIsDown(CapturedOutput output) {
        UUID id = add(account);
        ledger.setAvailable(false);
        Instant before = Instant.now();

        sender.run();

        assertThat(mailbox.messagesTo(email)).isEmpty();
        assertThat(find(id).nextAttemptAt()).isAfterOrEqualTo(before.plus(properties.email().firstRetry()).minusMillis(1));
        assertThat(output).contains("will be tried again").doesNotContain(email);

        ledger.setAvailable(true);
        makeDue(id);
        sender.run();

        assertThat(mailbox.messagesTo(email)).hasSize(1);
    }

    @Test
    void retriesGetFurtherApartUpToALimit() {
        UUID id = add(account);
        Duration first = properties.email().firstRetry();

        assertThat(delayOfNextAttempt(id)).isEqualTo(first);
        assertThat(delayOfNextAttempt(id)).isEqualTo(first.multipliedBy(2));
        assertThat(delayOfNextAttempt(id)).isEqualTo(first.multipliedBy(4));
        jdbc.sql("UPDATE notifications SET attempts = 1000 WHERE id = :id").param("id", id).update();
        assertThat(delayOfNextAttempt(id)).isEqualTo(properties.email().longestRetry());
    }

    @Test
    void givesUpOnOldNotificationsWhateverTheError() {
        UUID id = add(account);
        jdbc.sql("UPDATE notifications SET created_at = created_at - interval '25 hours' WHERE id = :id")
                .param("id", id).update();
        ledger.setEmail(account, "\"");

        sender.run();

        assertThat(find(id).nextAttemptAt()).isNull();
        assertThat(find(id).sentAt()).isNull();
    }

    @Test
    void demoUserWithoutAddressIsSkippedWithoutAlarm(CapturedOutput output) {
        ledger.setEmail(account, "");
        UUID id = add(account);

        sender.run();

        assertThat(find(id).sentAt()).isNull();
        assertThat(find(id).nextAttemptAt()).isNull();
        assertThat(output).doesNotContain("Email will not be sent", id.toString());
    }

    @Test
    void givesUpWhenAccountHasNoOwner() {
        UUID id = add(UUID.randomUUID());

        sender.run();

        assertThat(find(id).nextAttemptAt()).isNull();
        assertThat(find(id).sentAt()).isNull();
    }

    @Test
    void cleanupDeletesOnlyOldFinishedNotifications() {
        UUID oldFinished = add(account);
        UUID oldWaiting = add(account);
        UUID recentFinished = add(account);
        queue.giveUp(oldFinished);
        queue.giveUp(recentFinished);
        jdbc.sql("UPDATE notifications SET created_at = created_at - interval '31 days' WHERE id IN (:ids)")
                .param("ids", List.of(oldFinished, oldWaiting)).update();

        cleanup.deleteOld();

        assertThat(notifications.findAllById(List.of(oldFinished, oldWaiting, recentFinished)))
                .extracting(Notification::id).containsExactlyInAnyOrder(oldWaiting, recentFinished);
    }

    @Test
    void twoInstancesDoNotClaimTheSameNotification() throws Exception {
        UUID id = add(account);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transactions.executeWithoutResult(transaction -> {
                assertThat(queue.claimDue(Instant.now())).hasSize(1);
                assertThat(resultOf(executor.submit(() -> queue.claimDue(Instant.now()).size()))).isZero();
            });
        }
        assertThat(queue.claimDue(Instant.now())).isEmpty();
        assertThat(find(id).attempts()).isEqualTo(1);
    }

    private Duration delayOfNextAttempt(UUID id) {
        Instant now = Instant.parse("2030-01-01T00:00:00Z");
        jdbc.sql("UPDATE notifications SET next_attempt_at = '2030-01-01' WHERE id = :id").param("id", id).update();
        queue.claimDue(now.plusSeconds(86_400));
        return Duration.between(now.plusSeconds(86_400), find(id).nextAttemptAt());
    }

    private UUID add(UUID accountId) {
        return add(accountId, null);
    }

    private UUID add(UUID accountId, @Nullable String traceParent) {
        var transfer = new TransferCompleted(
                UUID.randomUUID(), "payment", accountId, 123_450, "GBP", Instant.parse("2026-07-01T12:00:00Z"));
        return notifications.save(new Notification(UUID.randomUUID(), transfer, traceParent, Instant.now())).id();
    }

    private void makeDue(UUID id) {
        jdbc.sql("UPDATE notifications SET next_attempt_at = now() WHERE id = :id AND next_attempt_at IS NOT NULL")
                .param("id", id).update();
    }

    private Notification find(UUID id) {
        return notifications.findById(id).orElseThrow();
    }

    private static <T> T resultOf(Future<T> future) {
        try {
            return future.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
