package io.github.alukedev.ledger.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TestDepositsDisabledTest {

    private final ApplicationContextRunner context =
            new ApplicationContextRunner().withUserConfiguration(TestDepositController.class);

    @Test
    void depositEndpointDoesNotExistUnlessEnabled() {
        context.run(started -> assertThat(started).hasNotFailed().doesNotHaveBean(TestDepositController.class));
        context.withPropertyValues("ledger.test-deposits.enabled=false")
                .run(started -> assertThat(started).hasNotFailed().doesNotHaveBean(TestDepositController.class));
    }
}
