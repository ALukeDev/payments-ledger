package io.github.alukedev.ledger.transfer;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record TransferRequest(
        @NotNull UUID fromAccountId,
        @NotNull UUID toAccountId,
        @Min(1) @Max(100_000_000) long amount,
        @NotNull @Pattern(regexp = "GBP") String currency,
        @Nullable @Pattern(regexp = "(?s).*\\S.*") @Size(max = 100) String payeeName) {

    @Nullable String strippedPayeeName() {
        return payeeName == null ? null : payeeName.strip();
    }

    byte[] hash() {
        String canonical = String.join("|", fromAccountId.toString(), toAccountId.toString(),
                Long.toString(amount), currency);
        if (payeeName != null) {
            canonical += "|" + payeeName;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
