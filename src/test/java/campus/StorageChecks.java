package campus;

import campus.io.*;
import campus.model.*;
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

        System.out.println(
            "Passed " + checks + " storage checks."
        );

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

}
