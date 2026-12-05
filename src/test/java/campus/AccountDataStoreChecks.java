package campus;

import campus.io.AccountDataStore;
import campus.io.Store;
import java.nio.file.Files;
import java.nio.file.Path;
import campus.model.MonthData;
import campus.model.Plan;
import java.time.YearMonth;
import java.time.LocalDate;
import campus.model.MealItem;

public final class AccountDataStoreChecks {

    private static int checks = 0;

    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("account-test");

        try {
            testAccountIsolation(temp);
testMonthlyStoreIsolation(temp);
testMonthlyDataIsolation(temp);
            testProfilePersistence(temp);
            testOnboardingPersistence(temp);
            testEmailPreferences(temp);
testEmailEnabledPreference(temp);
testEmailDeliveryTracking(temp);
            testInvalidAccountId(temp);
            testInvalidMonth(temp);

            System.out.println("Passed " + checks + " account storage checks.");
        } finally {
            deleteDirectory(temp);
        }
    }

    private static void testAccountIsolation(Path temp) throws Exception {
        AccountDataStore a = new AccountDataStore(temp, "student_A");
        AccountDataStore b = new AccountDataStore(temp, "student_B");

        a.saveProfile("NAME|Alex");
        b.saveProfile("NAME|Alex");

        check(!a.accountDirectory().equals(b.accountDirectory()));
        check(!a.profileFile().equals(b.profileFile()));
    }
private static void testMonthlyStoreIsolation(Path temp)
        throws Exception {

    AccountDataStore a =
            new AccountDataStore(temp, "student_A");

    AccountDataStore b =
            new AccountDataStore(temp, "student_B");

    try (Store storeA = a.openMonthStore();
         Store storeB = b.openMonthStore()) {

        check(!storeA.directory().equals(storeB.directory()));

        check(storeA.directory().equals(a.monthsDirectory()));

        check(storeB.directory().equals(b.monthsDirectory()));
    }
}

    private static void testProfilePersistence(Path temp) throws Exception {
        AccountDataStore a = new AccountDataStore(temp, "student_A");

        a.saveProfile("NAME|Alex\nEMAIL|alex@example.com");

        AccountDataStore restarted = new AccountDataStore(temp, "student_A");

        check(restarted.loadProfile().contains("alex@example.com"));
    }

    private static void testOnboardingPersistence(Path temp) throws Exception {
        AccountDataStore a = new AccountDataStore(temp, "student_A");

        a.saveOnboarding("QUESTION|3\nANSWER_NAME|Alex");

        AccountDataStore restarted = new AccountDataStore(temp, "student_A");

        check(restarted.loadOnboarding().contains("QUESTION|3"));
    }

    private static void testEmailPreferences(Path temp) throws Exception {
        AccountDataStore a = new AccountDataStore(temp, "student_A");

        a.savePreferences("EMAIL_ENABLED|true");

        check(a.loadPreferences().contains("EMAIL_ENABLED|true"));
    }

    private static void testInvalidAccountId(Path temp) throws Exception {
        try {
            new AccountDataStore(temp, "../other");
            throw new AssertionError("Invalid account ID was accepted");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    private static void testInvalidMonth(Path temp) throws Exception {
        AccountDataStore a = new AccountDataStore(temp, "student_A");

        try {
            a.monthDirectory("2026-15");
            throw new AssertionError("Invalid month was accepted");
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

private static void testMonthlyDataIsolation(Path temp)
        throws Exception {

    AccountDataStore a =
            new AccountDataStore(temp, "student_A");

    AccountDataStore b =
            new AccountDataStore(temp, "student_B");

    YearMonth month = YearMonth.of(2026, 12);

    Plan planA = new Plan(
            month, 1000, 300, Plan.Mode.WALK,
            100, 10, "ANY", "ANY",
            new LocalDate[0], 0, true
    );

    Plan planB = new Plan(
            month, 2000, 500, Plan.Mode.BUS,
            200, 20, "ANY", "ANY",
            new LocalDate[0], 0, true
    );

    try (Store storeA = a.openMonthStore();
         Store storeB = b.openMonthStore()) {

MonthData dataA = new MonthData(planA);
MonthData dataB = new MonthData(planB);

for (var item : MealItem.fixtures()) {
    dataA.add(item);
    dataB.add(item);
}

storeA.save(dataA);
storeB.save(dataB);        

        MonthData loadedA = storeA.load(month);
        MonthData loadedB = storeB.load(month);

        check(loadedA.plan.allowance == 1000);
        check(loadedB.plan.allowance == 2000);
    }
}
private static void testEmailDeliveryTracking(Path temp)
        throws Exception {

    AccountDataStore a =
            new AccountDataStore(temp, "student_A");

    AccountDataStore b =
            new AccountDataStore(temp, "student_B");

    String month = "2026-12";

    check(!a.isEmailDelivered(month));
    check(!b.isEmailDelivered(month));

    a.markEmailDelivered(month);

    check(a.isEmailDelivered(month));
    check(!b.isEmailDelivered(month));

    check(!a.isEmailDelivered("2027-01"));
}
private static void testEmailEnabledPreference(Path temp)
        throws Exception {

    AccountDataStore a =
            new AccountDataStore(temp, "student_A");

    AccountDataStore b =
            new AccountDataStore(temp, "student_B");

    a.savePreferences("EMAIL_ENABLED|true");
    b.savePreferences("EMAIL_ENABLED|false");

    check(a.isEmailEnabled());
    check(!b.isEmailEnabled());
}
    private static void check(boolean condition) {
        if (!condition) {
            throw new AssertionError("Check failed");
        }
        checks++;
    }

    private static void deleteDirectory(Path directory) throws Exception {
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(
                    java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
