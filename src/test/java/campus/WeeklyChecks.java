package campus;

import campus.ai.ChatInterpreter;
import campus.io.*;
import campus.model.*;
import campus.model.MealItem.CatalogueItem;
import campus.service.*;
import campus.service.MealFinder.MealPlan;
import campus.service.MealFinder.Taste;
import java.nio.file.*;
import java.time.*;

public class WeeklyChecks {
  static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
  interface Action { void run() throws Exception; }
  static void rejects(Action a) throws Exception {
    try { a.run(); } catch (ValidationException ex) { return; }
    throw new AssertionError("Expected validation to reject action");
  }
  static MealPlan basket(long sen) throws Exception {
    MealPlan plan = new MealPlan();
    plan.add(new CatalogueItem("R1", "A", "Nasi & café | special", "Makanan", "Nasi", sen), 2);
    return plan;
  }
  public static void main(String[] args) throws Exception {
    Path dir = Files.createTempDirectory("weekly-check-");
    LocalDate today = LocalDate.of(2026, 12, 1);
    Clock clock = Clock.fixed(today.atTime(12, 0).atZone(LedgerService.KL).toInstant(), LedgerService.KL);
    String key, freeKey;
    try (Store store = new Store(dir)) {
      LedgerService ledger = new LedgerService(clock, store);
      ledger.savePlan(new Plan(YearMonth.from(today), 3200, 0, Plan.Mode.WALK, 0, 0, "ANY", "ANY",
          new LocalDate[]{today}, 1, true));
      WeeklyMeals w = new WeeklyMeals(ledger, dir);
      w.saveLikes(new Taste[]{Taste.RICE, Taste.NOODLES});
      var meal = w.schedule(today, "Café", basket(335));
      key = meal.key();
      var sunday = w.schedule(today.plusDays(5), "B", basket(400));
      var next = w.schedule(today.plusDays(6), "C", basket(500));
      var free = w.schedule(today, "D", basket(0));
      freeKey = free.key();
      check(w.week(today).estimate() == 1470 && w.week(next.day()).estimate() == 1000, "Monday–Sunday totals");
      check(ledger.budget().balance() == 3200 && w.week(today).foodSpent() == 0, "pending leaves balance alone");
      rejects(() -> w.eaten(sunday.key(), false));
      rejects(() -> w.schedule(today.plusMonths(1), "A", basket(300)));
      rejects(() -> w.schedule(today.minusDays(1), "A", basket(300)));
      w.cancel(next.key());
      rejects(() -> w.eaten(next.key(), false));
      w.eaten(free.key(), false);
      w.eaten(key, true);
      rejects(() -> w.eaten(key, true));
      rejects(() -> w.cancel(key));
      check(ledger.budget().balance() == 2530 && ledger.budget().remaining() == 0
          && ledger.data().revisionCount() == 1 && w.week(today).awaiting() == 800, "single charge and optional slot");
      ledger.confirm(ledger.review(w.receipt(meal)), "6.00", today.toString(), Category.FOOD, "Updated lunch", true);
      ledger.confirm(ledger.review(null), "1.50", today.toString(), Category.FOOD, "Snack", false);
      check(w.week(today).foodSpent() == 750 && w.week(today).estimate() == 1470, "latest FOOD revisions and manual food");
    }
    try (Store store = new Store(dir)) {
      LedgerService ledger = new LedgerService(clock, store);
      WeeklyMeals w = new WeeklyMeals(ledger, dir);
      check(w.likes().length == 2 && w.likes()[1] == Taste.NOODLES, "taste preferences survived restart");
      rejects(() -> w.eaten(key, false));
      rejects(() -> w.eaten(freeKey, false));
      check(w.week(today).meals()[0].items().contains("2 × Nasi & café | special") &&
          w.week(today).foodSpent() == 750 && ledger.budget().balance() == 2450, "restart and exact receipt lines");
      Path snapshot = dir.resolve("meal-planner-2026-12.txt");
      Path backup = dir.resolve("planner.backup");
      Files.move(snapshot, backup);
      Files.createDirectory(snapshot);
      try {
        w.schedule(today, "Failure", basket(10));
        throw new AssertionError("expected write failure");
      } catch (StorageException expected) {
        check(w.week(today).estimate() == 1470, "failed write leaves draft list intact");
      }
      Files.delete(snapshot);
      Files.move(backup, snapshot);
      w.schedule(today, "Retry", basket(10));
      check(w.week(today).estimate() == 1490, "failed save can retry");
    }
    System.out.println("WeeklyChecks passed (scheduling, month/week boundaries, balances, corrections, restart, failed write and retry).");
  }
}
