package io.github.alukedev.notifications;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.Locale;
import org.springframework.mail.SimpleMailMessage;

final class PaymentReceivedEmail {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("d MMMM yyyy 'at' HH:mm", Locale.UK).withZone(ZoneId.of("Europe/London"));

    private PaymentReceivedEmail() {
    }

    static SimpleMailMessage to(String email, String from, Notification notification) {
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("You received a payment");
        message.setText("""
                You received %s on %s.

                Log in to see it in your account.
                """.formatted(
                money(notification.amount(), notification.currency()), TIME.format(notification.completedAt())));
        return message;
    }

    private static String money(long minorUnits, String currencyCode) {
        Currency currency = Currency.getInstance(currencyCode);
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.UK);
        format.setCurrency(currency);
        return format.format(BigDecimal.valueOf(minorUnits, currency.getDefaultFractionDigits()));
    }
}
