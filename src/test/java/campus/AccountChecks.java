package campus;

import campus.ai.ChatInterpreter;
import campus.io.StorageException;
import campus.model.*;
import campus.service.*;
import campus.service.AccountSession.*;
import java.nio.file.*;
import java.time.*;
import java.util.Comparator;
import java.util.concurrent.Executors;

public final class AccountChecks {
  private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
  private static final YearMonth DECEMBER = YearMonth.from(DEC_1);
  private static final char[] PASSWORD = "same-test-password".toCharArray();
  private static final Preferences VEG = new Preferences("ANY", "VEGETARIAN");
  private static int checks;

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("campus-accounts-");
    MutableClock clock = new MutableClock();
    try {
      lifecycle(dir, clock);
      System.out.println("Passed " + checks + " account checks.");
    } finally {
      try (var paths = Files.walk(dir)) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
      }
    }
  }

  private static void lifecycle(Path dir, MutableClock clock) throws Exception {
    String firstId;
    try (Accounts accounts = new Accounts(dir, clock)) {
      check(accounts.startup().screen() == Accounts.Screen.WELCOME, "First visit opens Welcome");
      AccountSession first = accounts.register("Mustafa", PASSWORD);
      firstId = first.accountId();
      check(accounts.startup().step() == Step.NAME, "New account starts on Name");
      first.saveName("Mustafa");
      first.saveAge(21);
      first.saveName("Mustafá Rizvi");
      check(first.nextStep() == Step.ALLOWANCE, "Back edits keep subsequent answers");
      rejects(IllegalStateException.class, first::ledger, "Ledger unavailable before confirmation");
    }

    Path monthFile = dir.resolve(firstId).resolve("months").resolve("2026-12.txt");
    try (Accounts accounts = new Accounts(dir, clock)) {
      AccountSession resumed = accounts.current();
      check(firstId.equals(resumed.accountId()), "Restart resumes the same stable account");
      check(accounts.startup().step() == Step.ALLOWANCE, "Resume at first unanswered question");
      check(resumed.answer(Step.NAME)[0].equals("Mustafá Rizvi"), "UTF-8 edits survive restart");
      finishAnswers(resumed, 36_000, DEC_1, DEC_1.plusDays(7));
      check(resumed.previewFirstPlan(false).allowance == 36_000 && Files.notExists(monthFile),
          "Review never creates a plan");
      Files.createDirectory(monthFile);
      Files.createFile(monthFile.resolve("block"));
      rejects(StorageException.class, () -> resumed.confirmFirstPlan(false), "Simulated snapshot failure");
      check(resumed.nextStep() == Step.REVIEW, "Failed save leaves setup resumable");
      Files.delete(monthFile.resolve("block"));
      Files.delete(monthFile);
    }

    ExpenseDraft draft;
    Review stale;
    Expense saved;
    String secondId;
    ChatInterpreter ai = new ChatInterpreter(null, null, null, true);
    try (Accounts accounts = new Accounts(dir, clock)) {
      AccountSession first = accounts.current();
      check(accounts.startup().step() == Step.REVIEW, "Restart after failed plan write returns to Review");
      try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
        var a = executor.submit(() -> first.confirmFirstPlan(false));
        var b = executor.submit(() -> first.confirmFirstPlan(false));
        check(a.get() == b.get() && Files.isRegularFile(monthFile), "Concurrent confirmation commits once");
      }
      check(!first.confirmFirstPlan(true).acknowledged, "Repeated confirmation cannot replace the plan");
      check(accounts.startup().screen() == Accounts.Screen.DASHBOARD && !accounts.startup().needsPlan(),
          "Completed setup opens Dashboard");
      LedgerService ledger = first.ledger();
      check(first.findMeals(LocalTime.of(11, 25)).open()[0].name().equals("Vegetable rice"),
          "Finder uses onboarding preferences");
      first.updatePreferences(new Preferences("ANY", "OMNIVORE"));
      check(first.findMeals(LocalTime.of(11, 25)).open()[0].name().equals("Chicken rice"),
          "Profile diet takes effect on the next search");
      first.updateDefaults(new Defaults(50_000, 21_000, 3_000, Plan.Mode.RAIL, 20));
      check(ledger.data().plan.allowance == 36_000 && ledger.data().plan.tags.equals("VEGETARIAN"),
          "Profile updates preserve saved plan inputs");

      draft = first.interpret(ai, "I spent RM 8.50 on lunch at the canteen", null);
      check(ledger.data().revisionCount() == 0, "AI draft is uncommitted");
      Expense original = ledger.confirm(first.reviewDraft(draft, 0), "8.50", DEC_1.toString(),
          Category.FOOD, "Lunch", true);
      saved = ledger.confirm(ledger.review(original), "8.20", DEC_1.toString(),
          Category.FOOD, "Lunch", true);
      var statement = first.statement(DECEMBER);
      check(statement.receipts().length == 1 && statement.receipts()[0].amount == 820
          && statement.receipts()[0].revision == 2 && ledger.budget().food() == 820,
          "Ledger and statement count the correction once");
      stale = ledger.review(saved);

      accounts.logout();
      check(accounts.startup().screen() == Accounts.Screen.SIGN_IN && accounts.current() == null,
          "Explicit logout opens Sign in");
      rejects(IllegalStateException.class, ledger::data, "Logged-out ledger cannot be read");
      rejects(IllegalStateException.class, () -> first.statement(DECEMBER), "Logged-out export blocked");
      rejects(IllegalStateException.class, draft::reply, "Logged-out draft is invalidated");
      rejects(IllegalStateException.class,
          () -> ledger.confirm(stale, "8.25", DEC_1.toString(), Category.FOOD, "Lunch", true),
          "Logged-out review cannot be saved");
      rejects(ValidationException.class, () -> accounts.signIn("mustafa", "incorrect".toCharArray()),
          "Wrong password rejected");
      AccountSession second = accounts.register("second", PASSWORD);
      secondId = second.accountId();
      check(!secondId.equals(firstId) && second.nextStep() == Step.NAME, "Second account starts empty");
      second.saveName("Second");
      second.saveAge(20);
      finishAnswers(second, 40_000, DEC_1);
      second.confirmFirstPlan(false);
      check(second.ledger().data().revisionCount() == 0 && second.statement(DECEMBER).receipts().length == 0,
          "Second account cannot see first account's receipts");
      Expense secondReceipt = second.ledger().confirm(second.ledger().review(null), "1.00",
          DEC_1.toString(), Category.FOOD, "Second lunch", false);
      check(secondReceipt.id.equals(saved.id), "Receipt IDs are scoped to the account ledger");
      rejects(IllegalArgumentException.class, () -> second.ledger().review(saved),
          "Foreign receipt cannot open a correction even with the same ID");
      rejects(ValidationException.class, () -> second.reviewDraft(draft, 0), "Foreign draft rejected");
      rejects(ValidationException.class,
          () -> second.ledger().confirm(stale, "8.25", DEC_1.toString(), Category.FOOD, "Lunch", true),
          "Foreign review rejected");
      accounts.logout();
    }

    String credentials = Files.readString(dir.resolve("accounts.properties"));
    check(!credentials.contains(new String(PASSWORD)), "No plaintext password in account registry");
    String[] entries = credentials.lines().filter(line -> line.startsWith("user.")).toArray(String[]::new);
    check(entries.length == 2 && !entries[0].split("\\|")[1].equals(entries[1].split("\\|")[1]),
        "Identical passwords use per-account salts");

    clock.day = DEC_1.plusMonths(1);
    try (Accounts accounts = new Accounts(dir, clock)) {
      check(accounts.startup().screen() == Accounts.Screen.SIGN_IN, "Logout survives restart");
      AccountSession first = accounts.signIn(" MUSTAFA ", PASSWORD);
      check(first.accountId().equals(firstId) && accounts.startup().screen() == Accounts.Screen.DASHBOARD
          && accounts.startup().needsPlan(), "New Kuala Lumpur month opens Dashboard with plan setup");
      check(first.ledger().data() == null && first.statement(DECEMBER).receipts()[0].amount == 820,
          "Previous month export retains the correction after restart");
      Plan preview = first.previewMonthlyPlan(new LocalDate[] {clock.day}, false);
      check(preview.allowance == 50_000 && preview.rent == 21_000 && preview.mode == Plan.Mode.RAIL,
          "New monthly plan starts from updated defaults");
      first.saveMonthlyPlan(new LocalDate[] {clock.day}, false);
      check(!accounts.startup().needsPlan() && first.statement(DECEMBER).plan().allowance == 36_000,
          "Saving a new plan leaves the historical target intact");
      LedgerService january = first.ledger();
      clock.day = clock.day.plusMonths(1);
      check(accounts.startup().needsPlan() && first.ledger().data() == null,
          "An open session rolls over to a fresh monthly plan action");
      rejects(IllegalStateException.class, january::data, "A retained ledger expires at rollover");
    }
  }

  private static void finishAnswers(AccountSession account, long allowance, LocalDate... dates)
      throws Exception {
    account.saveAllowance(allowance);
    account.saveCommitments(30_000);
    account.saveTravel(Plan.Mode.BUS, 2_800, 35);
    account.savePreferences(VEG);
    account.saveDates(dates);
  }

  private static void check(boolean condition, String label) {
    if (!condition) throw new AssertionError(label);
    checks++;
  }

  @FunctionalInterface
  private interface Action { void run() throws Exception; }

  private static void rejects(Class<? extends Exception> expected, Action action, String label)
      throws Exception {
    try {
      action.run();
    } catch (Exception ex) {
      if (!expected.isInstance(ex)) throw ex;
      checks++;
      return;
    }
    throw new AssertionError(label);
  }

  private static final class MutableClock extends Clock {
    LocalDate day = DEC_1;

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) {
      InstantSource source = this::instant;
      return zone.equals(getZone()) ? this : source.withZone(zone);
    }
    @Override public Instant instant() { return day.atStartOfDay(LedgerService.KL).toInstant(); }
  }
}
