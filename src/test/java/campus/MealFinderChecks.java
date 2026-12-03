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
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Arrays;

public final class MealFinderChecks {
  private static final LocalDate TUESDAY = LocalDate.of(2026, 12, 1);
  private static final Clock CLOCK = Clock.fixed(
      TUESDAY.atStartOfDay(LedgerService.KL).toInstant(), LedgerService.KL);

  public static void main(String[] args) throws ValidationException {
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
    System.out.println("MealFinderChecks passed");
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
