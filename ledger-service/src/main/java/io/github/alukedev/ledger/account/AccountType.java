package io.github.alukedev.ledger.account;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;

public enum AccountType {
    CURRENT("current"),
    TEST_FUNDING("test_funding");

    private final String value;

    AccountType(String value) {
        this.value = value;
    }

    @JsonValue
    public String value() {
        return value;
    }

    static AccountType of(String value) {
        return Arrays.stream(values())
                .filter(type -> type.value.equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown account type: " + value));
    }
}
