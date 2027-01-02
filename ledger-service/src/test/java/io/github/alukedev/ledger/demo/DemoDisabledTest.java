package io.github.alukedev.ledger.demo;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.alukedev.ledger.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@IntegrationTest
class DemoDisabledTest {

    @Autowired
    private MockMvcTester mvc;

    @Test
    void demoDoesNotExistUnlessEnabled() {
        assertThat(mvc.post().uri("/demo-users").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .hasStatus(404);
        assertThat(mvc.get().uri("/site")).hasStatusOk().bodyJson().isStrictlyEqualTo("{\"demo\": null}");
    }
}
