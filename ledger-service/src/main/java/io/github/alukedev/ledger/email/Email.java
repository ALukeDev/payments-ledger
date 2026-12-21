package io.github.alukedev.ledger.email;

import io.github.alukedev.ledger.security.SecretToken;
import java.net.URI;
import java.time.Duration;

public sealed interface Email {

    String to();

    String subject();

    String body();

    record SignUpLink(String to, URI page, SecretToken token, Duration lifetime) implements Email {

        @Override
        public String subject() {
            return "Finish creating your account";
        }

        @Override
        public String body() {
            return """
                    Use this link to finish creating your account:

                    %s#token=%s

                    It expires in %d minutes. If you did not ask for it, you can ignore this email.
                    """.formatted(page, token.value(), lifetime.toMinutes());
        }
    }

    record AlreadyRegistered(String to) implements Email {

        @Override
        public String subject() {
            return "You already have an account";
        }

        @Override
        public String body() {
            return """
                    Someone asked to create an account with this email address, but you already have one.

                    If it was you, log in instead. If not, you can ignore this email.
                    """;
        }
    }

    record PasswordResetLink(String to, URI page, SecretToken token, Duration lifetime) implements Email {

        @Override
        public String subject() {
            return "Reset your password";
        }

        @Override
        public String body() {
            return """
                    Use this link to choose a new password:

                    %s#token=%s

                    It expires in %d minutes and works once. If you did not ask for it, you can ignore this email \
                    and your password will stay the same.
                    """.formatted(page, token.value(), lifetime.toMinutes());
        }
    }

    record PasswordChanged(String to) implements Email {

        @Override
        public String subject() {
            return "Your password was changed";
        }

        @Override
        public String body() {
            return """
                    Your password was just changed, and every device has been logged out.

                    If this was not you, reset your password straight away.
                    """;
        }
    }
}
