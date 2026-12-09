package campus;

import campus.io.*;
import campus.model.*;
import campus.service.LedgerService;
import java.nio.file.*;
import java.time.*;

public final class StorageChecks {
static int checks = 0;

static void check(boolean condition, String message) {
    if (!condition) {
        throw new AssertionError(message);
    }
    checks++;
}


public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("storage-checks");

    YearMonth month = YearMonth.of(2026, 12);

    Plan plan = new Plan(
        month,
        36000,
        30000,
        Plan.Mode.BUS,
        2800,
        35,
        "ANY",
        "VEGETARIAN",
        new LocalDate[] {
            month.atDay(1),
            month.atDay(8),
            month.atDay(15),
            month.atDay(22)
        },
        4,
        true
    );

    try {
        try (Store store = new Store(dir)) {
            // 1. File belum ada: load harus mengembalikan null.
            check(store.load(month) == null,
                "missing snapshot returns null");

            // 2. Simpan snapshot.
            MonthData original = new MonthData(plan);

for (MealItem meal : MealItem.fixtures()) {
    original.add(meal);
}

store.save(original);

            // 3. Baca kembali snapshot.
            MonthData loaded = store.load(month);

            check(loaded != null,
                "snapshot loaded");

            check(
                loaded.plan.allowance == 36000
                && loaded.plan.rent == 30000
                && loaded.plan.mode == Plan.Mode.BUS
                && loaded.plan.slotCount == 4,
                "plan data survives restart"
            );

            // 4. Uji file corrupt.
            Path file = dir.resolve("2026-12.txt");
            String validSnapshot = Files.readString(file);

            Files.writeString(file, "VERSION|2\n");

            boolean rejected = false;

try {
    store.load(month);
} catch (StorageException expected) {
    rejected = true;
}

check(rejected, "corrupt snapshot must be rejected");

            check(
                Files.readString(file).equals("VERSION|2\n"),
                "corrupt file remains unchanged"
            );

            // Pulihkan snapshot valid.
            Files.writeString(file, validSnapshot);
        }

        profileAndReset(dir, month);
        System.out.println("Passed " + checks + " storage checks.");

    } finally {
        try (var paths = Files.walk(dir)) {
            paths.sorted(java.util.Comparator.reverseOrder())
                 .forEach(path -> {
                     try {
                         Files.deleteIfExists(path);
                     } catch (Exception ignored) {
                     }
                 });
        }
    }
}

    private static void profileAndReset(Path dir, YearMonth month) throws Exception {
        LocalDate today = month.atDay(8);
        Clock clock = Clock.fixed(today.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);
        Profile profile = new Profile("Aina | 100%", "20", "Universiti Malaya");
        Path keep = Files.writeString(dir.resolve("notes.txt"), "keep");
        Path export = Files.writeString(dir.resolve("statement.pdf"), "keep");
        Path stale = Files.writeString(dir.resolve(month + "-123.tmp"), "staged data");
        LocalDate[] dates = {month.atDay(1), today, month.atDay(22)};
        Plan edited = new Plan(month, 40000, 30000, Plan.Mode.RAIL, 2800, 30,
            "RICE", "VEGETARIAN", dates, dates.length, false);

        try (Store store = new Store(dir)) {
            var ledger = new LedgerService(clock, store);
            check(ledger.data().profile == null, "legacy snapshot has no profile row");
            var receipt = ledger.confirm(ledger.review(null), "7.00", today.toString(),
                Category.FOOD, "Lunch", true);
            ledger.confirm(ledger.review(receipt), "8.00", today.toString(),
                Category.FOOD, "Lunch corrected", true);
            ledger.updateProfile(edited, profile);
            check(ledger.budget().target() == 3200 && ledger.budget().cap() == 6400,
                "allowance edit updates the lunch cap and retains the original target");
            check(ledger.data().revisionCount() == 2, "profile save keeps receipt history");
        }

        // Simulate interruption before the reset commits. The next open rolls back staging.
        Path pending = Files.createDirectory(dir.resolve(".reset-pending"));
        Files.move(dir.resolve(month + ".txt"), pending.resolve(month + ".txt"));
        try (Store store = new Store(dir)) {
            var ledger = new LedgerService(clock, store);
            check(profile.equals(ledger.data().profile) && ledger.data().plan.allowance == 40000
                && ledger.data().plan.categories.equals("RICE"), "saved profile and preferences survive reopen");
            check(ledger.data().plan.hasSlot(today) && ledger.data().plan.acknowledged
                && ledger.data().revisionCount() == 2 && ledger.budget().target() == 3200,
                "reopen retains acknowledgement, original target and every receipt revision");
            Path older = dir.resolve(month.minusMonths(1) + ".txt");
            Files.writeString(older, "older snapshot");
            ledger.reset();
            check(ledger.data() == null && !Files.exists(older) && !Files.exists(stale),
                "reset clears the current ledger, older months and stale app saves");
        }

        try (Store store = new Store(dir)) {
            var ledger = new LedgerService(clock, store);
            check(ledger.data() == null && ledger.wasReset(), "reset survives reopening the data folder");
            check(Files.exists(keep) && Files.exists(export), "reset preserves unrelated files and exports");
            try (var files = Files.list(dir.resolve(".reset-complete"))) {
                check(files.findAny().isEmpty(), "reset purges staged snapshots");
            }
        }
    }
}
