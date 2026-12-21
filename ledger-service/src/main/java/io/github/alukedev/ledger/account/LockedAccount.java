package io.github.alukedev.ledger.account;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record LockedAccount(
        UUID id, AccountType type, @Nullable UUID userId, String currency, @Nullable Long balance) {

    public boolean isOwnedBy(UUID user) {
        return user.equals(userId);
    }

    public boolean isCustomerAccount() {
        return userId != null;
    }
}
