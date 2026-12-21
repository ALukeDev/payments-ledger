package io.github.alukedev.ledger.account;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;

public enum TransferType {
    TEST_DEPOSIT("test_deposit"),
    PAYMENT("payment");

    private final String value;

    TransferType(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    static TransferType of(String value) {
        return Arrays.stream(values())
                .filter(type -> type.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown transfer type: " + value));
    }
}
