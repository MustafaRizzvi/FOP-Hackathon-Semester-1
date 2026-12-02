package campus;

import campus.ai.*;
import campus.io.*;
import campus.model.*;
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
    rejects(
        java.io.IOException.class,
        () -> demo.interpret("RM 8 and RM 5", FIRST, question.split()),
        "split total");
    check(
        demo.interpret("RM 8 and RM 4", FIRST, question.split()).drafts().length == 2,
        "two drafts");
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
  }

  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("lunch-ledger-test-");
    try {
      walkthrough(dir.resolve("december"));
      boundaries(dir.resolve("boundaries"));
      chat();
      System.out.println("Passed " + checks + " acceptance checks.");
    } finally {
      removeTestDirectory(dir.toFile());
    }
  }

  private static void removeTestDirectory(java.io.File f) {
    java.io.File[] children = f.listFiles();
    if (children != null) for (java.io.File child : children) removeTestDirectory(child);
    if (!f.delete()) f.deleteOnExit();
  }
}
