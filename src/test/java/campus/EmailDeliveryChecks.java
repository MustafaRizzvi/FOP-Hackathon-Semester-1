package campus;

import campus.email.EmailDeliveryService;
import campus.email.EmailSender;
import campus.io.AccountDataStore;

import java.nio.file.Files;
import java.nio.file.Path;

public final class EmailDeliveryChecks {

    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("email-test");

        try {
            testOptOut(temp);
            testSuccessfulDelivery(temp);
            testDuplicatePrevention(temp);

            System.out.println("Passed " + checks + " email delivery checks.");
        } finally {
            try (var paths = Files.walk(temp)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void testOptOut(Path temp) throws Exception {
        AccountDataStore account = new AccountDataStore(temp, "student_A");
        account.savePreferences("EMAIL_ENABLED|false");

        EmailSender sender = (recipient, subject, message, attachment) -> {
            throw new AssertionError("Opted-out account received email");
        };

        EmailDeliveryService service = new EmailDeliveryService(sender);

        check(!service.deliverMonthly(account, "2026-12", null));
    }

    private static void testSuccessfulDelivery(Path temp) throws Exception {
        AccountDataStore account = new AccountDataStore(temp, "student_B");
        account.savePreferences("EMAIL_ENABLED|true");
        account.saveProfile("NAME|Alex\nEMAIL|alex@example.com");

        Path pdf = Files.createFile(temp.resolve("statement.pdf"));

        int[] sent = {0};

        EmailSender sender = (recipient, subject, message, attachment) -> {
            check(recipient.equals("alex@example.com"));
            check(Files.isSameFile(attachment, pdf));
            sent[0]++;
        };

        EmailDeliveryService service = new EmailDeliveryService(sender);

        check(service.deliverMonthly(account, "2026-12", pdf));
        check(sent[0] == 1);
        check(account.isEmailDelivered("2026-12"));
    }

    private static void testDuplicatePrevention(Path temp) throws Exception {
        AccountDataStore account = new AccountDataStore(temp, "student_C");
        account.savePreferences("EMAIL_ENABLED|true");
        account.saveProfile("EMAIL|alex@example.com");

        Path pdf = Files.createFile(temp.resolve("duplicate.pdf"));

        int[] sent = {0};

        EmailSender sender = (recipient, subject, message, attachment) -> sent[0]++;

        EmailDeliveryService service = new EmailDeliveryService(sender);

        check(service.deliverMonthly(account, "2026-12", pdf));
        check(!service.deliverMonthly(account, "2026-12", pdf));
        check(sent[0] == 1);
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Check failed");
        checks++;
    }
}
