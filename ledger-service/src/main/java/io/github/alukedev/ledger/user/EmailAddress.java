package io.github.alukedev.ledger.user;

import java.util.Locale;

public final class EmailAddress {

    private EmailAddress() {
    }

    public static String normalise(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
