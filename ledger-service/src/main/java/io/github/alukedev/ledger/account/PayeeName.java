package io.github.alukedev.ledger.account;

import java.text.Normalizer;
import java.util.Locale;

final class PayeeName {

    private PayeeName() {
    }

    static boolean matches(String typed, String actual) {
        String simplified = simplify(typed);
        return !simplified.isEmpty() && simplified.equals(simplify(actual));
    }

    private static String simplify(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKD)
                .replaceAll("[\\p{M}'\u2019]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .strip()
                .toLowerCase(Locale.ROOT);
    }
}
