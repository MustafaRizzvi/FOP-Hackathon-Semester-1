package campus.scheduler;
import java.time.ZoneId;
import campus.email.EmailDeliveryService;
import campus.io.AccountDataStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.Collection;

public final class MonthlyEmailScheduler {

    @FunctionalInterface
    public interface StatementRenderer {
        void render(
                AccountDataStore account,
                YearMonth month,
                Path destination
        ) throws Exception;
    }

    private final EmailDeliveryService emailService;
    private final StatementRenderer renderer;

    public MonthlyEmailScheduler(
            EmailDeliveryService emailService,
            StatementRenderer renderer) {

        this.emailService = emailService;
        this.renderer = renderer;
    }
public YearMonth currentMonthInKualaLumpur() {
    return YearMonth.now(ZoneId.of("Asia/Kuala_Lumpur"));
}

public int runCatchUp(
        Collection<AccountDataStore> accounts,
        YearMonth firstMonth
) throws Exception {

    return runRange(
            accounts,
            firstMonth,
            currentMonthInKualaLumpur()
    );
}
    public int runRange(
            Collection<AccountDataStore> accounts,
            YearMonth firstMonth,
            YearMonth lastMonth
    ) throws Exception {

        if (firstMonth == null || lastMonth == null
                || firstMonth.isAfter(lastMonth)) {
            throw new IllegalArgumentException(
                    "Invalid month range."
            );
        }

        int sentCount = 0;

        for (AccountDataStore account : accounts) {
            for (YearMonth month = firstMonth;
                 !month.isAfter(lastMonth);
                 month = month.plusMonths(1)) {

                if (!account.isEmailEnabled()) {
                    continue;
                }

                if (account.isEmailDelivered(month.toString())) {
                    continue;
                }

                Path reportDirectory =
                        account.accountDirectory().resolve("reports");

                Files.createDirectories(reportDirectory);

                Path pdf = reportDirectory.resolve(
                        "statement-" + month + ".pdf"
                );

                renderer.render(account, month, pdf);

                if (emailService.deliverMonthly(
                        account, month.toString(), pdf)) {
                    sentCount++;
                }
            }
        }

        return sentCount;
    }
}
