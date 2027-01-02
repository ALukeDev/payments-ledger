package io.github.alukedev.ledger.demo;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SiteController {

    private final Site site;

    SiteController(DemoProperties properties) {
        this.site = new Site(properties.enabled() ? new Demo(DemoPayee.INSTANCE) : null);
    }

    @GetMapping("/site")
    Site site() {
        return site;
    }

    record Site(@Nullable Demo demo) {
    }

    record Demo(DemoPayee payee) {
    }
}
