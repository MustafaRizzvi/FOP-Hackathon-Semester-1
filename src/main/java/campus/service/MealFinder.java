package campus.service;

import campus.model.*;
import java.time.*;
import java.util.Arrays;
import java.util.Comparator;

public final class MealFinder {
  public record Result(
      LocalDateTime arrival,
      MealItem[] open,
      MealItem[] uncertain,
      MealItem[] unpriced,
      MealItem cheapestAbove,
      String explanation) {}

  private static boolean contains(String csv, String value) {
    for (String word : csv.split(",")) if (word.equals(value)) return true;
    return false;
  }

  private static boolean matches(String categories, String tags, MealItem meal) {
    if (!categories.equals("ANY") && !contains(categories, meal.category())) return false;
    if (!tags.equals("ANY"))
      for (String tag : tags.split(",")) if (!contains(meal.tags(), tag)) return false;
    return true;
  }

  private static final Comparator<MealItem> NAMES =
      Comparator.comparing(MealItem::outlet)
          .thenComparing(MealItem::name)
          .thenComparing(MealItem::id);
  private static final Comparator<MealItem> PRICES =
      Comparator.comparingLong(MealItem::price).thenComparing(NAMES);

  public static Result find(MonthData data, BudgetService.Budget budget, LocalTime departure) {
    return find(data, budget, departure, data.plan.categories, data.plan.tags);
  }

  public static Result find(MonthData data, BudgetService.Budget budget, LocalTime departure,
      String categories, String tags) {
    LocalDate date = budget.next();
    LocalDateTime arrival =
        date == null ? null : date.atTime(departure).plusMinutes(data.plan.minutes);
    int size = data.itemCount();
    MealItem[] open = new MealItem[size],
        uncertain = new MealItem[size],
        unpriced = new MealItem[size];
    int o = 0, u = 0, x = 0;
    MealItem above = null;
    if (arrival != null && arrival.toLocalDate().equals(date)) {
      for (int i = 0; i < size; i++) {
        MealItem m = data.item(i);
        if (m.outlet().isBlank() || m.name().isBlank() || !matches(categories, tags, m)) continue;
        if (m.verified() && m.intervalAt(arrival).isEmpty()) continue;
        if (m.price() < 0) {
          if (budget.balance() > 0) unpriced[x++] = m;
        } else if (m.price() <= budget.cap()) {
          if (m.verified()) open[o++] = m;
          else uncertain[u++] = m;
        } else if (m.verified() && (above == null || PRICES.compare(m, above) < 0)) above = m;
      }
    }
    Arrays.sort(open, 0, o, PRICES);
    Arrays.sort(uncertain, 0, u, PRICES);
    Arrays.sort(unpriced, 0, x, NAMES);
    String reason = "";
    if (date == null) reason = "No lunches planned.";
    else if (!arrival.toLocalDate().equals(date))
      reason = "Arrival falls outside the selected lunch date.";
    else if (o == 0) {
      if (above != null)
        reason =
            above.name()
                + " costs "
                + Money.rm(above.price())
                + ", "
                + Money.rm(above.price() - budget.cap())
                + " above your cap.";
      else if (u > 0) reason = "See Check hours before going for meals within your cap.";
      else reason = "No open preference match has a known price.";
    }
    return new Result(
        arrival,
        Arrays.copyOf(open, o),
        Arrays.copyOf(uncertain, u),
        Arrays.copyOf(unpriced, x),
        above,
        reason);
  }
}
