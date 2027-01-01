package io.github.alukedev.ledger.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HexFormat;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class TransferRequestTest {

    @Test
    void hashWithoutNameMatchesKeysStoredBeforeNamesWereAdded() {
        assertThat(HexFormat.of().formatHex(request(null).hash()))
                .isEqualTo("bc08d134e3b8054ea435509f8e261f4071bcbbd5c14169e5f315f6c4aba9aefc");
    }

    @Test
    void hashCoversName() {
        assertThat(request("Grace").hash()).isNotEqualTo(request(null).hash()).isNotEqualTo(request("Greta").hash());
    }

    private static TransferRequest request(@Nullable String payeeName) {
        return new TransferRequest(
                UUID.fromString("0b0f0c1e-6a57-4c0b-8a43-0d5a3f1c2b11"),
                UUID.fromString("c2a4e9d0-1f5b-4e6f-9b1a-7e8d9c0a1b22"),
                5_000, "GBP", payeeName);
    }
}
