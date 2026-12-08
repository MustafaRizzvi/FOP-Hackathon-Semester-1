package campus;

import campus.model.Category;
import campus.model.Expense;
import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.MealItem.CatalogueOutlet;
import campus.model.MonthData;
import campus.model.Plan;
import campus.service.BudgetService;
import campus.service.MealFinder;
import campus.service.MealFinder.CatalogueFilter;
import campus.service.MealFinder.Pick;
import campus.service.MealFinder.Taste;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;

public final class MealFinderChecks {
  private static final LocalDate LUNCH = LocalDate.of(2026, 12, 1);
  private static final Taste[] RICE = {Taste.RICE};

  public static void main(String[] args) throws Exception {
    checkTasteMatches();
    Catalogue catalogue = MealFinder.loadOndewei();
    var all = MealFinder.browse(catalogue,
        new CatalogueFilter(null, null, null, null, null, null));
    check(catalogue.itemCount() == 2162 && catalogue.outletCount() == 31
        && all.itemCount() == catalogue.itemCount() && all.groupCount() == 31,
        "bundled menu and outlets");
    var search = MealFinder.browse(catalogue,
        new CatalogueFilter("nasi ayam geprek", null, null, "Makanan", null, null));
    check(search.itemCount() > 0, "search finds real dishes");
    check(Arrays.stream(search.groups(), 0, search.groupCount()).anyMatch(group ->
        group.outlet().name().equals("Ayam Geprek KK12")
            && Arrays.stream(group.items(), 0, group.itemCount()).anyMatch(
                item -> item.name().equals("Nasi Ayam Geprek") && item.priceSen() == 670)),
        "Nasi Ayam Geprek at Ayam Geprek KK12 costs RM 6.70");

    MonthData month = new MonthData(plan(800, "ANY", "ANY"));
    long before = BudgetService.calculate(month, LUNCH).cap();
    Pick[] initial = MealFinder.recommend(catalogue, month.plan, RICE, before);
    month.add(new Expense("T001", 1, LUNCH, Category.OTHER, 300, "Notebook"));
    long after = BudgetService.calculate(month, LUNCH).cap();
    Pick[] reduced = MealFinder.recommend(catalogue, month.plan, RICE, after);
    check(before == 800 && after == 500, "recorded spending lowers the lunch cap");
    check(initial.length > reduced.length && reduced.length > 0, "cap reduces recommendations");
    check(Arrays.stream(initial).anyMatch(pick -> pick.item().name().equals("Nasi Ayam Geprek")
            && pick.outlet().name().equals("Ayam Geprek KK12"))
        && Arrays.stream(reduced).allMatch(pick -> pick.item().priceSen() <= after),
        "recommendations respect the current cap");
    System.out.printf("MealFinderChecks passed: %d items across %d outlets. "
        + "Rice recommendations: %d at RM 8.00, %d at RM 5.00.%n",
        all.itemCount(), all.groupCount(), initial.length, reduced.length);
  }

  private static void checkTasteMatches() throws Exception {
    var rice = new CatalogueItem("r", "A", "Nasi ayam", "Makanan", "Set", 800);
    var noodles = new CatalogueItem("n", "A", "Bihun", "Makanan", "Set", 790);
    var expensive = new CatalogueItem("e", "A", "Rice", "Makanan", "Set", 801);
    var beverage = new CatalogueItem("d", "A", "Rice drink", "Minuman", "Rice", 100);
    var unknown = new CatalogueItem("u", "A", "Rice", "Makanan", "Set", -1);
    var catalogue = new Catalogue(new CatalogueOutlet[] {
        new CatalogueOutlet("A", "Outlet", "", "", "")
    }, 1, new CatalogueItem[] {rice, expensive, beverage, noodles, unknown}, 5);
    Taste[] tastes = {Taste.RICE, Taste.NOODLES};
    Plan any = plan(800, "ANY", "ANY");
    Pick[] results = MealFinder.recommend(catalogue, any, tastes, 800L);
    check(results.length == 2 && results[0].item() == noodles && results[1].item() == rice
        && results[0].taste() == Taste.NOODLES, "taste ranking, reason and exact cap");
    check(MealFinder.recommend(catalogue, plan(800, "RICE", "ANY"), tastes, null).length == 2,
        "respect saved categories");
    check(MealFinder.recommend(catalogue, any, new Taste[] {Taste.PIZZA}, null).length == 0,
        "unmatched taste");
    check(MealFinder.recommend(catalogue, plan(800, "ANY", "VEGETARIAN"), tastes, null).length == 0,
        "unknown dietary data never satisfies restrictions");
  }

  private static Plan plan(long allowance, String categories, String tags) throws Exception {
    return new Plan(YearMonth.from(LUNCH), allowance, 0, Plan.Mode.BUS, 0, 35,
        categories, tags, new LocalDate[] {LUNCH}, 1, true);
  }

  private static void check(boolean passed, String description) {
    if (!passed) throw new AssertionError(description);
  }
}
