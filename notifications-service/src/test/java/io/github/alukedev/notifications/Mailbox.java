package io.github.alukedev.notifications;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.springframework.web.client.RestClient;

class Mailbox {

    private final RestClient http;

    Mailbox(String url) {
        this.http = RestClient.create(url);
    }

    List<String> messagesTo(String email) {
        SearchResult result = http.get()
                .uri("/api/v1/search?query={query}", "to:\"" + email + "\"")
                .retrieve()
                .body(SearchResult.class);
        return result.messages().stream().map(summary -> text(summary.id())).toList();
    }

    private String text(String id) {
        return http.get().uri("/api/v1/message/{id}", id).retrieve().body(Message.class).text();
    }

    record SearchResult(List<Summary> messages) {
    }

    record Summary(@JsonProperty("ID") String id) {
    }

    record Message(@JsonProperty("Text") String text) {
    }
}
