package campus.email;

import campus.io.AccountDataStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;

public final class EmailDeliveryService {

    private final EmailSender sender;

    public EmailDeliveryService(EmailSender sender) {
        this.sender = sender;
    }

    public boolean deliverMonthly(
            AccountDataStore account,
            String month,
            Path pdf
    ) throws Exception {

        YearMonth parsedMonth = YearMonth.parse(month);

        // Check email preference
        if (!account.isEmailEnabled()) {
            return false;
        }

        // Prevent duplicate delivery
        if (account.isEmailDelivered(parsedMonth.toString())) {
            return false;
        }

        // Check PDF attachment
        if (pdf == null || !Files.isRegularFile(pdf)) {
            throw new IllegalArgumentException(
                    "PDF attachment does not exist."
            );
        }

        // Get recipient from saved profile
        String profile = account.loadProfile();

        if (profile == null) {
            throw new IllegalStateException(
                    "Account profile not found."
            );
        }

        String recipient = null;

        for (String line : profile.split("\\R")) {
            if (line.startsWith("EMAIL|")) {
                recipient = line.substring(6).trim();
                break;
            }
        }

        if (recipient == null || recipient.isBlank()) {
            throw new IllegalStateException(
                    "Recipient email not found."
            );
        }

        // Send email
        sender.send(
                recipient,
                "Monthly Budget Statement - " + parsedMonth,
                "Your monthly budget statement is attached.",
                pdf
        );

        // Record successful delivery
        account.markEmailDelivered(parsedMonth.toString());

        return true;
    }
}
