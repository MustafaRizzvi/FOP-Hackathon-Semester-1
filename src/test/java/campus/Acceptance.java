package campus;

import campus.ai.*;
import campus.io.*;
import campus.model.*;
import campus.report.StatementPdfRenderer;
import campus.service.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;

/** Standalone acceptance runner. All snapshots live in a temporary test directory. */
public final class Acceptance {
  static final YearMonth MONTH = YearMonth.of(2026, 12);
  static final LocalDate FIRST = MONTH.atDay(1);
  static int checks;

  static void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
    checks++;
  }

  interface Task {
    void run() throws Exception;
  }

  static void rejects(Class<? extends Exception> type, Task task, String label) throws Exception {
    try {
      task.run();
    } catch (Exception e) {
      if (!type.isInstance(e)) throw e;
      checks++;
      return;
    }
    throw new AssertionError(label);
  }

  static Clock clock(int day) {
    return Clock.fixed(
        MONTH.atDay(day).atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);
  }

  static Plan plan() throws Exception {
    return new Plan(
        MONTH,
        36000,
        30000,
        Plan.Mode.BUS,
        2800,
        35,
        "ANY",
        "VEGETARIAN",
        new LocalDate[] {FIRST, MONTH.atDay(8), MONTH.atDay(15), MONTH.atDay(22)},
        4,
        true);
  }

  static Expense add(LedgerService s, Category c, String a, boolean slot, String desc)
      throws Exception {
    return s.confirm(s.review(null), a, s.today().toString(), c, desc, slot);
  }

  static MealFinder.Result menu(LedgerService s) {
    return MealFinder.find(s.data(), s.budget(), LocalTime.of(11, 25));
  }

  static void walkthrough(Path dir) throws Exception {
    try (Store st = new Store(dir)) {
      LedgerService s = new LedgerService(clock(1), st);
      s.savePlan(plan());
      check(s.budget().cap() == 800, "initial cap");
      rejects(
          StorageException.class,
          () -> {
            try (Store ignored = new Store(dir)) {}
            ;
          },
          "single writer");
      add(s, Category.RENT, "300", false, "Rent");
      add(s, Category.TRANSPORT, "28", false, "Bus pass");
      check(s.budget().actual() == 32800 && s.budget().cap() == 800, "already reserved");
      var m = menu(s);
      check(
          m.open().length == 1
              && m.open()[0].id().equals("M1")
              && m.arrival().toLocalTime().equals(LocalTime.NOON),
          "open rice");
      check(
          m.uncertain().length == 1
              && m.uncertain()[0].id().equals("M2")
              && m.unpriced().length == 1
              && m.unpriced()[0].id().equals("M3"),
          "separate hours and prices");
      Review cancelled = s.review(null);
      cancelled.cancel();
      rejects(
          ValidationException.class,
          () -> s.confirm(cancelled, "12", FIRST.toString(), Category.FOOD, "Split", true),
          "cancelled token");
      Review token = s.review(null);
      Expense lunch =
          s.confirm(token, "8.50", FIRST.toString(), Category.FOOD,  "Canteen | 100%7C\r\nrice", true);
      check(
          lunch.id.equals("T003")
              && s.budget().balance() == 2350
              && s.budget().cap() == 783
              && s.budget().remainder() == 1,
          "receipt math");
      check(menu(s).cheapestAbove().price() - s.budget().cap() == 7, "cheapest gap");
      rejects(
          ValidationException.class,
          () -> s.confirm(token, "8.50", FIRST.toString(), Category.FOOD, "Repeat", true),
          "repeat token");
      rejects(
    ValidationException.class,
    () -> add(s, Category.FOOD, "1", true, "Duplicate"),
    "duplicate slot");
      Review stale = s.review(lunch);
      s.confirm(s.review(lunch), "8.20", FIRST.toString(), Category.FOOD, lunch.description, true);
      rejects(
          ValidationException.class,
          () -> s.confirm(stale, "8", FIRST.toString(), Category.FOOD, "Stale", true),
          "stale correction");
      check(
          s.budget().balance() == 2380 && s.budget().cap() == 793 && s.budget().actual() == 33620,
          "correction");
      check(menu(s).open()[0].price() == 790, "rice returns");
    }
    try (Store st = new Store(dir)) {
      LedgerService s = new LedgerService(clock(1), st);
      check(
          s.data().revisionCount() == 4
              && s.data().latest("T003").description.equals("Canteen | 100%7C\r\nrice")
              && s.budget().cap() == 793,
          "reload and escaping");
      int[] days = {8, 15, 22}, caps = {795, 800, 0};
      for (int i = 0; i < days.length; i++) {
        s = new LedgerService(clock(days[i]), st);
        Expense e = add(s, Category.FOOD, "7.90", true, "Vegetable rice");
        check(
            e.id.equals("T00" + (4 + i)) && s.budget().cap() == caps[i],
            "remaining December lunches");
      }
      s = new LedgerService(clock(31), st);
      check(
          s.budget().actual() == 35990
              && s.budget().food() == 3190
              && s.budget().balance() == 10
              && s.budget().next() == null
              && s.data().revisionCount() == 7,
          "month-end variance");
    }
    Path file = dir.resolve("2026-12.txt");
    String snapshot = Files.readString(file);
    String[] broken = {
      snapshot.replace("VERSION|1", "VERSION|2"),
      snapshot.replace("TX|T003|2", "TX|T003|3"),
      snapshot + "TX|T007|1|2026-12-01|FOOD|100|duplicate|2026-12-01\n",
      snapshot.replace("%25", "%QQ")
    };
    try (Store st = new Store(dir)) {
      for (String bad : broken) {
        Files.writeString(file, bad);
        rejects(StorageException.class, () -> st.load(MONTH), "corrupt snapshot");
        check(bad.equals(Files.readString(file)), "corrupt file preserved");
      }
       String itemRow = java.util.Arrays.stream(snapshot.split("\\R"))
    .filter(row -> row.startsWith("ITEM|"))
    .findFirst()
    .orElseThrow();

String itemAfterTx = snapshot + itemRow + "\n";
Files.writeString(file, itemAfterTx);

rejects(StorageException.class, () -> st.load(MONTH), "ITEM after TX rejected");
check(itemAfterTx.equals(Files.readString(file)), "ITEM ordering file preserved");

String unknownRow = snapshot + "BOGUS|invalid\n";
Files.writeString(file, unknownRow);

rejects(StorageException.class, () -> st.load(MONTH), "unknown row rejected");
check(unknownRow.equals(Files.readString(file)), "unknown row file preserved");

Files.writeString(file, snapshot);
    }
  }

  static void boundaries(Path dir) throws Exception {
    for (String bad : new String[] {"-1.00", "", "1.001", "1000000", "1e2", "NaN"})
      rejects(ValidationException.class, () -> Money.parse(bad, "Rent"), "invalid RM");
    check(
        Money.parse("0.00", "Rent") == 0 && Money.parse("999999.99", "Rent") == Money.MAX,
        "endpoints");
    try (Store st = new Store(dir)) {
      LedgerService s = new LedgerService(clock(1), st);
      s.savePlan(plan());
      var expired = BudgetService.calculate(s.data(), MONTH.atDay(2));
      check(
          expired.cap() == 1066 && expired.remainder() == 2 && expired.food() == 0,
          "expired unfilled date");
      var closed =
          MealFinder.find(s.data(), s.budget(), LocalTime.of(13, 25)); // arrival exactly 14:00
      check(
          closed.open().length == 1 && closed.open()[0].id().equals("M5"),
          "exclusive closing, inclusive opening");
      var tomorrow = MealFinder.find(s.data(), s.budget(), LocalTime.of(23, 45));
      check(
          tomorrow.open().length + tomorrow.uncertain().length + tomorrow.unpriced().length == 0,
          "arrival next day");
      Expense food = add(s, Category.FOOD, "33", true, "Lunch");
      check(
          s.budget().cap() == 0
              && s.budget().deficit() == 100
              && s.budget().remaining() == 3
              && menu(s).open().length == 0
              && menu(s).unpriced().length == 0,
          "deficit");
      food = s.confirm(s.review(food), "32", FIRST.toString(), Category.FOOD, "Lunch", true);
      check(s.budget().balance() == 0 && s.budget().deficit() == 0, "zero balance");
      s.confirm(s.review(food), "30", FIRST.toString(), Category.TRANSPORT, "Transit", false);
      check(
          s.budget().cap() == 750 && s.budget().remaining() == 4 && s.budget().transit() == 3000,
          "transit overage and released slot");
      rejects(
          ValidationException.class,
          () -> add(s, Category.OTHER, "0", false, "zero"),
          "positive expense");
      rejects(
          ValidationException.class,
          () -> s.confirm(s.review(null), "1", "2026-12-02", Category.OTHER, "future", false),
          "future");
      rejects(
          ValidationException.class,
          () -> add(s, Category.RENT, "1", true, "rent"),
          "food-only slot");
      Review split = s.splitReview(800, Category.FOOD);
      rejects(
          ValidationException.class,
          () -> s.confirm(split, "9", FIRST.toString(), Category.FOOD, "edited split", false),
          "agreed split");
      Path file = dir.resolve("2026-12.txt");
Path backup = dir.resolve("backup");

String previousSnapshot = Files.readString(file);
Files.move(file, backup);
Files.createDirectory(file);

Review retry = s.review(null);
int n = s.data().revisionCount();

rejects(
    StorageException.class,
    () -> s.confirm(retry, "1", FIRST.toString(), Category.OTHER, "retry", false),
    "failed move"
);

check(s.data().revisionCount() == n, "memory unchanged on failure");

check(
    Files.readString(backup).equals(previousSnapshot),
    "previous snapshot preserved after failure"
);

Files.delete(file);
Files.move(backup, file);

s.confirm(retry, "1", FIRST.toString(), Category.OTHER, "retry", false);

check(s.data().revisionCount() == n + 1, "retry once");
   }
    try (Store st = new Store(dir.resolve("empty"))) {
      LedgerService s = new LedgerService(clock(1), st);
      s.savePlan(
          new Plan(MONTH, 0, 100, Plan.Mode.WALK, 0, 0, "ANY", "ANY", new LocalDate[0], 0, false));
      check(
          s.budget().remaining() == 0
              && s.budget().shortfall() == 100
              && menu(s).explanation().equals("No lunches planned."),
          "empty schedule");
      s.acknowledge();
      check(st.load(MONTH).plan.acknowledged, "catch-up saved");
    }
  }

  static void chat() throws Exception {
    ChatInterpreter demo = new ChatInterpreter(null, null, null, true);
    var question = demo.interpret("Lunch and bus fare came to RM 12.", FIRST, null);
    check(
        question.drafts().length == 0 && question.split().total() == 1200,
        "clarification has no draft");
    check(
        question.outcome() == ChatInterpreter.Outcome.CLARIFICATION,
        "clarification outcome is explicit");
    rejects(
        java.io.IOException.class,
        () -> demo.interpret("RM 8 and RM 5", FIRST, question.split()),
        "split total");
    check(
        demo.interpret("RM 8 and RM 4", FIRST, question.split()).outcome()
            == ChatInterpreter.Outcome.RESOLVED_SPLIT,
        "resolved split outcome");
    rejects(
        java.io.IOException.class, () -> demo.interpret("USD 10", FIRST, null), "wrong currency");
    String[] result = {
      "{\"amount\":\"8.50\",\"date\":\"2026-12-01\",\"description\":\"Lunch\",\"category\":\"FOOD\",\"needsClarification\":false}"
    };
    String[] request = {""};
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/chat",
        exchange -> {
          request[0] = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          String content = result[0].replace("\\", "\\\\").replace("\"", "\\\"");
          byte[] reply =
              ("{\"choices\":[{\"message\":{\"content\":\"" + content + "\"}}]}")
                  .getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, reply.length);
          exchange.getResponseBody().write(reply);
          exchange.close();
        });
    server.start();
    try {
      ChatInterpreter live =
          new ChatInterpreter(
              "http://127.0.0.1:" + server.getAddress().getPort() + "/chat", "test", null, false);
      String single = result[0];
      check(
          live.interpret("Lunch RM 8.50", FIRST, null).drafts()[0].amount().equals("8.50"),
          "HTTP contract");
      check(
          request[0].contains(FIRST.toString()) && request[0].contains("TRANSPORT"),
          "date and categories sent");
      result[0] =
          "{\"needsClarification\":true,\"total\":\"12\",\"categories\":[\"FOOD\",\"TRANSPORT\"],\"question\":\"How"
              + " much for each?\"}";
      var split = live.interpret("Lunch and bus RM 12", FIRST, null).split();
      result[0] =
          "["
              + single.replace("8.50", "8.00")
              + ","
              + single.replace("8.50", "4.00").replace("FOOD", "TRANSPORT")
              + "]";
      check(
          live.interpret("8 and 4", FIRST, split).drafts().length == 2
              && request[0].contains("Lunch and bus RM 12"),
          "multi-turn HTTP split");
      result[0] = single.replace("\"8.50\"", "8.50");
      rejects(
          IllegalArgumentException.class,
          () -> live.interpret("Lunch", FIRST, null),
          "amount must be a decimal string");
      result[0] = single.replace("\"amount\"", "\"id\":\"T111\",\"amount\"");
      rejects(
          java.io.IOException.class,
          () -> live.interpret("Lunch", FIRST, null),
          "model cannot supply ID");
    } finally {
      server.stop(0);
    }
    chatConfirmAndCancel();
  }

  /** The chat flow's two exits: confirm persists exactly one receipt, cancel persists none. */
  static void chatConfirmAndCancel() throws Exception {
    Path root = Files.createTempDirectory("lunch-chat-receipt-");
    try {
      confirmSavesExactlyOne(root.resolve("confirm"));
      cancelSavesNone(root.resolve("cancel"));
    } finally {
      removeTestDirectory(root.toFile());
    }
  }

  static void confirmSavesExactlyOne(Path dir) throws Exception {
    try (Store st = new Store(dir)) {
      LedgerService s = new LedgerService(clock(1), st);
      s.savePlan(plan());
      ChatInterpreter demo = new ChatInterpreter(null, null, null, true);
      Draft d = demo.interpret("I spent RM 8.50 on lunch at the canteen.", FIRST, null).drafts()[0];
      Expense e = s.confirm(s.review(null), d.amount(), d.date(), d.category(), d.description(), false);
      check(e.id.equals("T001") && e.amount == 850, "confirming the draft saves one receipt");
      check(s.data().revisionCount() == 1 && s.budget().food() == 850, "exactly one row in the month");
      Review token = s.review(null);
      token.cancel();
      rejects(
          ValidationException.class,
          () -> s.confirm(token, "8.50", FIRST.toString(), Category.FOOD, "Again", false),
          "cancelled review token");
      check(s.data().revisionCount() == 1, "the closed token adds nothing");
    }
  }

  static void cancelSavesNone(Path dir) throws Exception {
    try (Store st = new Store(dir)) {
      LedgerService s = new LedgerService(clock(1), st);
      s.savePlan(plan());
      ChatInterpreter demo = new ChatInterpreter(null, null, null, true);
      Draft d = demo.interpret("I paid RM 300 for rent.", FIRST, null).drafts()[0];
      Review token = s.review(null);
      token.cancel();
      check(s.data().revisionCount() == 0 && s.budget().actual() == 0,
          "cancelling the review saves no receipt");
      check(d.amount().equals("300.00") && d.category() == Category.RENT,
          "the cancelled draft never reached the ledger");
    }
    try (Store st = new Store(dir)) {
      LedgerService s = new LedgerService(clock(1), st);
      check(s.data().revisionCount() == 0, "the month file holds no receipt after cancel");
    }
  }

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("lunch-ledger-test-");
    try {
      walkthrough(dir.resolve("december"));
      boundaries(dir.resolve("boundaries"));
      chat();
      statements(dir.resolve("statements"));
      System.out.println("Passed " + checks + " acceptance checks.");
    } finally {
      removeTestDirectory(dir.toFile());
    }
  }

  /** Offline statement PDFs: a month-to-date report and a completed-month report. */
  static void statements(Path dir) throws Exception {
    Path out = Path.of("build", "pdf-samples").toAbsolutePath();
    Files.createDirectories(out);
    try (Store st = new Store(dir)) {
      // Aina's December, mid-month: rent, bus pass and a corrected lunch on the 1st,
      // then a second lunch on the 9th. The 8th lunch is left unfilled on purpose.
      // The plan is saved on the 1st so its slots are valid; the ledger is read at day 9.
      new LedgerService(clock(1), st).savePlan(plan());
      LedgerService s = new LedgerService(clock(9), st);
      add(s, Category.RENT, "300", false, "Rent");
      add(s, Category.TRANSPORT, "28", false, "Bus pass");
      Expense lunch = s.confirm(s.review(null), "8.50", FIRST.toString(), Category.FOOD, "Canteen lunch", false);
      s.confirm(s.review(lunch), "8.20", FIRST.toString(), Category.FOOD, "Canteen lunch", false);
      Expense rice = s.confirm(s.review(null), "7.90", MONTH.atDay(8).toString(), Category.FOOD, "Vegetable rice", true);
      check(rice.id.equals("T004") && s.data().revisionCount() == 5 && s.budget().food() == 1610,
          "statement ledger is set up");

      // A receipt after the month-to-date cutoff: the 15th noodles must appear only in the
      // completed-month report. The clock moves to the 16th so the future-date rule allows it.
      LedgerService later = new LedgerService(clock(16), st);
      Expense late = later.confirm(later.review(null), "8.00", MONTH.atDay(15).toString(), Category.FOOD,
          "Friday noodles", true);
      check(late.id.equals("T005") && later.data().revisionCount() == 6, "the late receipt exists");

      // Month to date through 9 December: four receipts, RM 352.10.
      MonthlyStatement partial = MonthlyStatement.forLedger(later, MONTH.atDay(9));
      check(partial.cutoff.equals(MONTH.atDay(9)) && !partial.completedMonth, "month-to-date cutoff");
      check(partial.totalSen == 34410 && partial.foodActualSen == 1610, "month-to-date totals");
      check(partial.group(Category.FOOD).count() == 2, "corrections collapse to the latest revision");
      check(partial.group(Category.FOOD).line(0).amountSen() == 820
          && partial.group(Category.FOOD).line(0).revision() == 2, "the corrected lunch is reported");
      // Rent and the bus pass are dated today (the 9th), the lunches the 1st and the 8th.
      check(partial.week(0).totalSen() == 820 && partial.week(1).totalSen() == 33590,
          "weekly totals clip at the cutoff");
      Path partialPdf = out.resolve("month-to-date.pdf");
      new StatementPdfRenderer(clock(9)).render(partial, partialPdf);
      String partialText = read(partialPdf);
      check(partialText.contains("Month to date - December 2026"), "month-to-date period label");
      check(partialText.contains("through 9 Dec"), "month-to-date states its cutoff date");
      check(!partialText.contains("T005") && !partialText.contains("Friday noodles"),
          "receipts after the cutoff are excluded");
      check(partialText.contains("Recorded spending was RM 344.10"), "month-to-date total in the summary");
      check(count(partialText, "T003") == 1, "a corrected receipt appears once");

      // Completed month: the same ledger reported through 31 December.
      MonthlyStatement full = MonthlyStatement.forLedger(later, MONTH.atEndOfMonth());
      check(full.completedMonth && full.cutoff.equals(MONTH.atEndOfMonth()), "completed-month cutoff");
      check(full.totalSen == 35210 && full.weekCount() == 5, "completed-month totals and weeks");
      Path fullPdf = out.resolve("completed-month.pdf");
      new StatementPdfRenderer(clock(9)).render(full, fullPdf);
      String fullText = read(fullPdf);
      check(fullText.contains("December 2026"), "completed-month period label");
      check(!fullText.contains("Month to date"), "a completed month is not labeled month to date");
      check(fullText.contains("Vegetable rice") && fullText.contains("Friday noodles"),
          "all receipts are listed for the completed month");
      check(fullText.contains("Food spending was RM 7.90 below the original monthly target."),
          "completed-month food variance summary");
      check(read(partialPdf).equals(partialText), "re-rendering is deterministic");
      check(Files.size(partialPdf) > 500 && Files.size(fullPdf) > 500, "both PDFs are written");

      rejects(
          IllegalArgumentException.class,
          () -> MonthlyStatement.forLedger(later, MONTH.plusMonths(1).atDay(1)),
          "cutoff outside the ledger month");
      rejects(
          IllegalArgumentException.class,
          () -> MonthlyStatement.forLedger(null, MONTH.atDay(1)),
          "a ledger is required");
    }
  }

  private static String read(Path path) throws Exception {
    return Files.readString(path, StandardCharsets.ISO_8859_1);
  }

  private static int count(String text, String pattern) {
    int found = 0, at = 0;
    while ((at = text.indexOf(pattern, at)) >= 0) {
      found++;
      at += pattern.length();
    }
    return found;
  }

  private static void removeTestDirectory(java.io.File f) {
    java.io.File[] children = f.listFiles();
    if (children != null) for (java.io.File child : children) removeTestDirectory(child);
    if (!f.delete()) f.deleteOnExit();
  }
}
