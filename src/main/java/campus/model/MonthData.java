package campus.model;

import java.util.Arrays;

public final class MonthData {
  public Plan plan;
  private MealItem[] items = new MealItem[4];
  private Expense[] revisions = new Expense[4];
  private int itemCount, revisionCount;

  public MonthData(Plan plan) {
    this.plan = plan;
  }

  public MonthData copy() {
    MonthData result = new MonthData(plan);
    result.items = items.clone();
    result.itemCount = itemCount;
    result.revisions = revisions.clone();
    result.revisionCount = revisionCount;
    return result;
  }

  public int itemCount() {
    return itemCount;
  }

  public int revisionCount() {
    return revisionCount;
  }

  public MealItem item(int i) {
    return items[i];
  }

  public Expense row(int i) {
    return revisions[i];
  }

  public void add(MealItem item) {
    if (itemCount == items.length) items = Arrays.copyOf(items, itemCount * 2);
    items[itemCount++] = item;
  }

  public void add(Expense expense) {
    if (revisionCount == revisions.length) revisions = Arrays.copyOf(revisions, revisionCount * 2);
    revisions[revisionCount++] = expense;
  }

  public Expense latest(String id) {
    for (int i = revisionCount - 1; i >= 0; i--)
      if (revisions[i].id.equals(id)) return revisions[i];
    return null;
  }
}
