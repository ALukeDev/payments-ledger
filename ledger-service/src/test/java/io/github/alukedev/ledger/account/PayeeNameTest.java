package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PayeeNameTest {

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {
        "Grace Hopper, Grace Hopper",
        "grace HOPPER, Grace Hopper",
        "\"  Grace   Hopper \", Grace Hopper",
        "Zoe Muller, Zoë Müller",
        "OBrien, O'Brien",
        "O’Brien, O'Brien",
        "Anne Marie Smith, Anne-Marie Smith",
        "李小龍, 李小龍"
    })
    void acceptsSameNameWrittenDifferently(String typed, String actual) {
        assertThat(PayeeName.matches(typed, actual)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {
        "Grace, Grace Hopper",
        "Grace Hoper, Grace Hopper",
        "Hopper Grace, Grace Hopper",
        "GraceHopper, Grace Hopper",
        "!!!, ???",
        "?, Grace Hopper"
    })
    void rejectsAnythingElse(String typed, String actual) {
        assertThat(PayeeName.matches(typed, actual)).isFalse();
    }
}
