package io.github.alukedev.notifications;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.transaction.annotation.Transactional;

interface NotificationRepository extends JpaRepository<Notification, UUID> {

    String SKIP_LOCKED = "-2";

    boolean existsByEventId(UUID eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    List<Notification> findByNextAttemptAtLessThanEqualOrderByNextAttemptAt(Instant now, Limit limit);

    @Modifying
    @Transactional
    @Query("DELETE FROM Notification n WHERE n.nextAttemptAt IS NULL AND n.createdAt < :cutoff")
    void deleteFinishedBefore(Instant cutoff);
}
