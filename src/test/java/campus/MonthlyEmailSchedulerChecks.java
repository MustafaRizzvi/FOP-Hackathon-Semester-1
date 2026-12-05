package campus;

import campus.email.*;
import campus.io.AccountDataStore;
import campus.scheduler.MonthlyEmailScheduler;

import java.nio.file.*;
import java.time.YearMonth;
import java.util.List;

public final class MonthlyEmailSchedulerChecks {

    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("scheduler-test");

        try {
            AccountDataStore a =
                    new AccountDataStore(temp, "student_A");

            AccountDataStore b =
                    new AccountDataStore(temp, "student_B");

            a.savePreferences("EMAIL_ENABLED|true");
            a.saveProfile("EMAIL|alex@example.com");

            b.savePreferences("EMAIL_ENABLED|false");
            b.saveProfile("EMAIL|sam@example.com");

            int[] sent = {0};

            EmailSender sender = (recipient, subject, message, attachment) -> {
                sent[0]++;
            };

            EmailDeliveryService emailService =
                    new EmailDeliveryService(sender);

            MonthlyEmailScheduler.StatementRenderer renderer =
                    (account, month, destination) -> {
                        Files.createDirectories(destination.getParent());
                        Files.writeString(destination, "Test PDF");
                    };

            MonthlyEmailScheduler scheduler =
                    new MonthlyEmailScheduler(emailService, renderer);

            int firstRun = scheduler.runRange(
                    List.of(a, b),
                    YearMonth.of(2026, 10),
                    YearMonth.of(2026, 12)
            );

            check(firstRun == 3);
            check(sent[0] == 3);

            int secondRun = scheduler.runRange(
                    List.of(a, b),
                    YearMonth.of(2026, 10),
                    YearMonth.of(2026, 12)
            );

            check(secondRun == 0);
            check(sent[0] == 3);

            System.out.println("Passed 4 scheduler checks.");

        } finally {
            try (var paths = Files.walk(temp)) {
                for (Path path : paths.sorted(
                        java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void check(boolean condition) {
        if (!condition) {
            throw new AssertionError("Scheduler check failed");
        }
    }
}
