package campus.service;

import campus.model.*;
import java.time.LocalDate;

public final class BudgetService {
  private BudgetService() {}

  public record Budget(
      long target,
      long shortfall,
      long balance,
      int remaining,
      long cap,
      long remainder,
      LocalDate next,
      long food,
      long rent,
      long transit,
      long other) {
    public long actual() {
      return food + rent + transit + other;
    }

    public long available() {
      return Math.max(0, balance);
    }

    public long deficit() {
      return Math.max(0, -balance);
    }

    public long total(Category c) {
      return switch (c) {
        case FOOD -> food;
        case RENT -> rent;
        case TRANSPORT -> transit;
        case OTHER -> other;
      };
    }
  }

  public static boolean vacant(MonthData data, LocalDate date, String exceptId) {
    if (!data.plan.hasSlot(date)) return false;
    for (int i = 0; i < data.revisionCount(); i++) {
      Expense e = data.row(i);
      if (!e.id.equals(exceptId)
          && e.plannedLunchDate().filter(date::equals).isPresent()
          && data.latest(e.id) == e) return false;
    }
    return true;
  }

  public static Budget calculate(MonthData data, LocalDate today) {
    long[] paid = new long[Category.values().length];
    for (int i = 0; i < data.revisionCount(); i++) {
      Expense e = data.row(i);
      if (e == data.latest(e.id)) paid[e.category.ordinal()] += e.amount;
    }
    Plan p = data.plan;
    int count = 0;
    LocalDate next = null;
    for (int i = 0; i < p.slotCount; i++) {
      LocalDate d = p.slot(i);
      if (!d.isBefore(today) && vacant(data, d, null)) {
        if (next == null) next = d;
        count++;
      }
    }
    long rent = paid[Category.RENT.ordinal()], transit = paid[Category.TRANSPORT.ordinal()];
    long food = paid[Category.FOOD.ordinal()], other = paid[Category.OTHER.ordinal()];
    long start = p.allowance - p.rent - p.commute;
    long balance =
        p.allowance - Math.max(p.rent, rent) - Math.max(p.commute, transit) - food - other;
    long available = Math.max(0, balance);
    return new Budget(
        data.originalFoodTarget,
        Math.max(-start, 0),
        balance,
        count,
        count == 0 ? 0 : available / count,
        count == 0 ? 0 : available % count,
        next,
        food,
        rent,
        transit,
        other);
  }
}
