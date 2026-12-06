package campus;

import campus.model.FoodExpense;
import campus.model.MealItem;
import campus.model.MonthData;
import campus.model.Plan;
import campus.model.ValidationException;
import campus.service.BudgetService;
import campus.service.LedgerService;
import campus.service.MealFinder;
import campus.service.MealFinder.Status;
import campus.service.MonthlyStatement;
import campus.service.AccountSession;
import campus.service.Accounts;
import campus.model.Category;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Arrays;

public final class MealFinderChecks {
  private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 1);
  private static final Clock CLOCK = Clock.fixed(
      TUESDAY.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);

  public static void main(String[] args) throws Exception {
    var fixtures = MealItem.fixtures();
    check(Arrays.equals(fixtures, new MealItem[] {
        new MealItem("M1", "Demo Canteen", "Vegetable rice", "RICE", "VEGETARIAN", 790,
            true, "1-5@10:00-14:00", "DEMO"),
        new MealItem("M2", "Demo Café", "Bean wrap", "WRAP", "VEGETARIAN", 800,
            false, "?", "DEMO"),
        new MealItem("M3", "Demo Café", "Fruit cup", "FRUIT", "VEGETARIAN", -1,
            false, "?", "DEMO"),
        new MealItem("M4", "Demo Canteen", "Chicken rice", "RICE", "OMNIVORE", 700,
            true, "1-5@10:00-14:00", "DEMO"),
        new MealItem("M5", "Demo Stall", "Tofu noodles", "NOODLES", "VEGETARIAN", 750,
            true, "1-5@14:00-17:00", "DEMO")
    }), "fixture fields");
    var demo = data(800, "ANY", "VEGETARIAN", TUESDAY, fixtures);
    var noon = find(demo, "11:25");
    check(noon.arrival().equals(TUESDAY.atTime(12, 0)), "arrive at noon");
    only(noon.open(), "M1");
    only(noon.uncertain(), "M2");
    only(noon.unpriced(), "M3");
    check(noon.status() == Status.OPEN_AFFORDABLE && noon.cheapestAbove() == null,
        "an open meal fits");
    check(noon.details(noon.open()[0]).equals(new MealFinder.MealDetails(
        "Demo menu", "RM 7.90 of RM 8.00 · RM 0.10 under cap",
        "Open at your 12:00 arrival · 10:00–14:00", "RICE", "VEGETARIAN")), "open labels");
    check(noon.details(noon.uncertain()[0]).priceLabel().endsWith("At cap"), "exact cap label");
    check(noon.details(noon.unpriced()[0]).priceLabel().equals("Price unavailable"),
        "unknown price label");
    only(find(demo, "09:25").open(), "M1");
    only(find(demo, "13:25").open(), "M5");
    check(find(demo, "09:24").open().length == 0, "before opening");
    check(find(demo, "16:25").open().length == 0, "at final closing");

    var rollover = find(demo, "23:45");
    check(rollover.arrival().equals(TUESDAY.plusDays(1).atTime(0, 20))
        && rollover.status() == Status.OUTSIDE_LUNCH_DATE && rollover.open().length == 0
        && rollover.uncertain().length == 0 && rollover.unpriced().length == 0, "rollover");
    var weekend = find(data(800, "ANY", "VEGETARIAN", TUESDAY.plusDays(4), fixtures), "11:25");
    check(weekend.open().length == 0 && weekend.status() == Status.UNVERIFIED_HOURS_ONLY,
        "verified weekday outlets closed on Saturday");
    var noSlot = find(data(800, "ANY", "ANY", null, fixtures), "11:25");
    check(noSlot.arrival() == null && noSlot.status() == Status.NO_SLOT, "no slot");

    MealItem free = item("free", "A", "A", "RICE", "VEGETARIAN,HALAL", 0);
    MealItem exact = item("exact", "A", "B", "WRAP", "VEGETARIAN,HALAL", 800);
    MealItem extra = item("extra", "A", "C", "WRAP", "VEGETARIAN,HALAL", 801);
    MealItem partial = item("partial", "A", "D", "RICE", "VEGETARIAN", 0);
    MealItem wrongCategory = item("fruit", "A", "E", "FRUIT", "VEGETARIAN,HALAL", 0);
    var matches = find(data(800, "RICE,WRAP", "VEGETARIAN,HALAL", TUESDAY,
        extra, wrongCategory, partial, exact, free), "11:25");
    check(matches.open().length == 2 && matches.open()[0] == free && matches.open()[1] == exact
        && matches.cheapestAbove() == null, "all tags, either category, and exact cap");
    var fallback = find(data(800, "ANY", "ANY", TUESDAY, extra), "11:25");
    check(fallback.open().length == 0 && fallback.cheapestAbove() == extra
        && fallback.cheapestGapSen() == 1 && fallback.status() == Status.ABOVE_CAP, "one sen above");
    var zero = find(data(0, "ANY", "ANY", TUESDAY, fixtures[2], extra, free), "11:25");
    only(zero.open(), "free");
    check(zero.unpriced().length == 0, "unknown prices hidden with no funds");
    var empty = data(0, "ANY", "ANY", TUESDAY, fixtures[2], extra);
    check(find(empty, "11:25").status() == Status.NO_FREE_MEAL, "zero funds with no free match");
    empty.add(new FoodExpense("T001", 1, TUESDAY, 100, "Earlier lunch", null));
    var deficit = find(empty, "11:25");
    check(deficit.status() == Status.NO_FREE_MEAL && deficit.cheapestAbove() == null
        && deficit.unpriced().length == 0, "deficit hides paid and unknown-price suggestions");
    empty.add(free);
    only(find(empty, "11:25").open(), "free");
    check(find(data(800, "ANY", "HALAL", TUESDAY, fixtures), "11:25").status()
        == Status.NO_MATCHES, "no preference matches");
    var unknown = find(data(800, "FRUIT", "ANY", TUESDAY, fixtures), "11:25");
    check(unknown.status() == Status.PRICE_UNAVAILABLE, "only unknown prices");

    MealItem incomplete = new MealItem("incomplete", "A", "Snack", "?", "", 100, false, "?", "");
    var any = find(data(800, "ANY", "ANY", TUESDAY, incomplete), "11:25");
    only(any.uncertain(), "incomplete");
    var labels = any.details(incomplete);
    check(labels.categoryLabel().equals("Category unknown")
        && labels.dietaryTagsLabel().equals("Dietary tags unknown")
        && labels.sourceLabel().equals("Source unknown")
        && labels.hoursLabel().equals("Hours unverified"), "missing field labels");
    check(find(data(800, "RICE", "ANY", TUESDAY, incomplete), "11:25").uncertain().length == 0
        && find(data(800, "ANY", "HALAL", TUESDAY, incomplete), "11:25").uncertain().length == 0,
        "unknown category and tags cannot satisfy restrictions");

    MealItem addOn = new MealItem("addon", "Test café", "Extra chicken",
        MealItem.ADD_ON_CATEGORY, "?", 100, false, "?", "Test menu");
    check(find(data(800, "ANY", "ANY", TUESDAY, addOn), "11:25").status() == Status.NO_MATCHES,
        "add-ons are not suggested as lunches");

    MealItem a = item("1", "A", "A", "RICE", "?", 800);
    MealItem b = item("2", "A", "A", "RICE", "?", 800);
    MealItem c = item("3", "A", "B", "RICE", "?", 800);
    MealItem d = item("4", "B", "A", "RICE", "?", 800);
    check(Arrays.equals(find(data(800, "ANY", "ANY", TUESDAY, d, c, b, a), "11:25").open(),
        new MealItem[] {a, b, c, d}), "ties sort by outlet, name, and ID");
    check(find(data(799, "ANY", "ANY", TUESDAY, d, c, b, a), "11:25").cheapestAbove()
        == a, "fallback uses tie-break order");
    checkTasteMatches();
    statements();
    System.out.println("MealFinderChecks passed");
  }

  private static AccountSession student(Accounts accounts, String name) throws Exception {
    var account = accounts.register(name, "test-only-password".toCharArray());
    account.saveName(name);
    account.saveAge(19);
    account.saveAllowance(31800);
    account.saveCommitments(30000);
    account.saveTravel(Plan.Mode.BUS, 1000, 35);
    account.savePreferences(new AccountSession.Preferences("ANY", "VEGETARIAN"));
    account.saveDates(TUESDAY.plusDays(9));
    account.confirmFirstPlan(true);
    return account;
  }

  private static void reconcile(MonthlyStatement statement, long expected) {
    long graph = 0, categories = 0;
    for (int i = 0; i < statement.weekCount(); i++) graph += statement.week(i).totalSen();
    for (Category c : Category.values()) {
      var group = statement.group(c);
      long lines = 0;
      for (int j = 0; j < group.count(); j++) {
        var line = group.line(j);
        check(line.category() == c && !line.date().isAfter(statement.cutoff), "line belongs to group");
        lines += line.amountSen();
      }
      check(lines == group.totalSen, "subtotal for " + c);
      categories += lines;
    }
    check(graph == expected && categories == expected && statement.totalSen == expected, "reconcile to sen");
  }

  private static void statements() throws Exception {
    Path dir = Files.createTempDirectory("statement-checks-");
    LocalDate cutoff = TUESDAY.plusDays(9);
    YearMonth month = YearMonth.from(cutoff);
    Clock clock = Clock.fixed(cutoff.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);
    try (Accounts accounts = new Accounts(dir, clock)) {
      var a = student(accounts, "Aina");
      var ledger = a.ledger();
      var empty = MonthlyStatement.forAccount(a, month, cutoff);
      reconcile(empty, 0);
      check(empty.foodTargetSen.orElseThrow() == 800 && empty.weekCount() == 2, "empty planned month");
      var missing = MonthlyStatement.forAccount(a, month.minusMonths(1), cutoff);
      reconcile(missing, 0);
      check(missing.foodTargetSen.isEmpty() && missing.weekCount() == 6, "absent plan, six calendar weeks");
      check(a.findMeals(LocalTime.of(11, 25)).open()[0].id().equals("M1"), "initial diet");
      a.updatePreferences(new AccountSession.Preferences("RICE", "OMNIVORE"));
      only(a.findMeals(LocalTime.of(11, 25)).open(), "M4");
      check(a.statement(month).plan().tags.equals("VEGETARIAN"), "saved preferences retained");
      var original = ledger.confirm(ledger.review(null), "8.50", cutoff.toString(), Category.OTHER, "Old", false);
      ledger.confirm(ledger.review(original), "8.20", TUESDAY.toString(), Category.FOOD, "Lunch at café", false);
      ledger.confirm(ledger.review(null), "4.00", cutoff.toString(), Category.TRANSPORT, "Bus", false);
      var result = MonthlyStatement.forAccount(a, month, cutoff);
      reconcile(result, ledger.budget().actual());
      var lunch = result.group(Category.FOOD).line(0);
      check(result.totalSen == 1220 && result.foodActualSen == 820 && lunch.revision() == 2
          && lunch.merchant().isEmpty() && lunch.description().equals("Lunch at café")
          && result.group(Category.OTHER).count() == 0, "corrected line and no guessed merchant");
      check(result.week(0).totalSen() == 820 && result.week(1).totalSen() == 400
          && result.week(0).end().equals(TUESDAY.plusDays(5)) && result.week(1).end().equals(cutoff),
          "clipped calendar weeks");
      check(result.unpaidRentSen.orElseThrow() == 30000 && result.unpaidTransportSen.orElseThrow() == 600
          && result.summary.contains("RM 0.20") && result.summary.contains("savings recommendation"), "summary");
      reconcile(MonthlyStatement.forAccount(a, month, TUESDAY), 820);
      reconcile(MonthlyStatement.forAccount(a, month, TUESDAY.minusDays(1)), 0);
      accounts.logout();
      try {
        MonthlyStatement.forAccount(a, month, cutoff);
        throw new AssertionError("logged-out statement");
      } catch (IllegalStateException expected) { /* Session expired. */ }
      var b = student(accounts, "Bella");
      var second = b.ledger();
      second.confirm(second.review(null), "1.01", cutoff.toString(), Category.RENT, "Rent", false);
      second.confirm(second.review(null), "0.02", cutoff.toString(), Category.OTHER, "Pencil", false);
      var other = MonthlyStatement.forAccount(b, month, cutoff);
      reconcile(other, second.budget().actual());
      check(other.totalSen == 103 && !other.accountId.equals(result.accountId)
          && other.group(Category.RENT).line(0).id().equals(lunch.id()), "overlapping IDs isolated");
      accounts.logout();
      var again = accounts.signIn("Aina", "test-only-password".toCharArray());
      reconcile(MonthlyStatement.forAccount(again, month, cutoff), 1220);
    } finally {
      try (var paths = Files.walk(dir)) {
        for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new))
          Files.delete(path);
      }
    }
  }

  private static void checkTasteMatches() throws ValidationException {
    var rice = new MealItem.CatalogueItem("r", "A", "Nasi ayam", "Makanan", "Set", 800);
    var noodles = new MealItem.CatalogueItem("n", "A", "Bihun", "Makanan", "Set", 790);
    var expensive = new MealItem.CatalogueItem("e", "A", "Rice", "Makanan", "Set", 801);
    var beverage = new MealItem.CatalogueItem("d", "A", "Rice drink", "Minuman", "Rice", 100);
    var unknown = new MealItem.CatalogueItem("u", "A", "Rice", "Makanan", "Set", -1);
    var catalogue = new MealItem.Catalogue(new MealItem.CatalogueOutlet[]{
        new MealItem.CatalogueOutlet("A", "Outlet", "", "", "")}, 1,
        new MealItem.CatalogueItem[]{rice, expensive, beverage, noodles, unknown}, 5);
    var types = new MealFinder.Taste[]{MealFinder.Taste.RICE, MealFinder.Taste.NOODLES};
    var plan = data(800, "ANY", "ANY", TUESDAY).plan;
    var results = MealFinder.recommend(catalogue, plan, types, 800L);
    check(results.length == 2 && results[0].item() == noodles && results[1].item() == rice
        && results[0].taste() == MealFinder.Taste.NOODLES, "taste ranking, reason and exact cap");
    var riceOnly = data(800, "RICE", "ANY", TUESDAY).plan;
    check(MealFinder.recommend(catalogue, riceOnly, types, null).length == 2, "respect saved categories");
    check(MealFinder.recommend(catalogue, plan, new MealFinder.Taste[]{MealFinder.Taste.PIZZA}, null)
        .length == 0, "unmatched taste");
    check(MealFinder.recommend(catalogue, data(800, "ANY", "VEGETARIAN", TUESDAY).plan, types, null)
        .length == 0, "unknown dietary data never satisfies restrictions");
  }

  private static MealItem item(String id, String outlet, String name, String category,
      String tags, long price) {
    return new MealItem(id, outlet, name, category, tags, price, true, "1-5@10:00-14:00", "TEST");
  }

  private static MonthData data(long cap, String categories, String tags, LocalDate date,
      MealItem... meals) throws ValidationException {
    LocalDate[] dates = date == null ? new LocalDate[0] : new LocalDate[] {date};
    MonthData data = new MonthData(new Plan(YearMonth.from(TUESDAY), cap, 0, Plan.Mode.BUS,
        0, 35, categories, tags, dates, dates.length, true));
    for (MealItem meal : meals) data.add(meal);
    return data;
  }

  private static MealFinder.Result find(MonthData data, String departure) {
    return MealFinder.find(data, BudgetService.calculate(data, LocalDate.now(CLOCK)),
        LocalTime.parse(departure));
  }

  private static void only(MealItem[] meals, String id) {
    check(meals.length == 1 && meals[0].id().equals(id), "only " + id);
  }

  private static void check(boolean condition, String description) {
    if (!condition) throw new AssertionError(description);
  }
}
