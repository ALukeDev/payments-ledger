package io.github.alukedev.notifications;

import java.net.http.HttpClient;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
class ContactClient {

    private final RestClient ledger;

    ContactClient(RestClient.Builder builder, NotificationsProperties properties) {
        var settings = properties.ledger();
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(settings.timeout()).build());
        requests.setReadTimeout(settings.timeout());
        this.ledger = builder
                .baseUrl(settings.url())
                .defaultHeaders(headers -> headers.setBearerAuth(settings.token()))
                .requestFactory(requests)
                .build();
    }

    Optional<String> emailOf(UUID accountId) {
        try {
            Contact contact = ledger.get()
                    .uri("/internal/accounts/{id}/contact", accountId)
                    .retrieve()
                    .body(Contact.class);
            return Optional.of(contact.email());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    private record Contact(String email) {
    }
}
