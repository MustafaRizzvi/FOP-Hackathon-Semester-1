package campus.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MonthData {
  public Plan plan;
  public Profile profile;
  public long originalFoodTarget;
  private MealItem[] items = new MealItem[4];
  private Expense[] revisions = new Expense[4];
  private final Map<String, List<String>> orders = new LinkedHashMap<>();
  private final Set<String> undone = new LinkedHashSet<>();
  private int itemCount, revisionCount;

  public MonthData(Plan plan) {
    this.plan = plan;
    originalFoodTarget = Math.max(0, plan.allowance - plan.rent - plan.commute);
  }

  public MonthData copy() {
    MonthData result = new MonthData(plan);
    result.profile = profile;
    result.originalFoodTarget = originalFoodTarget;
    result.items = items.clone();
    result.itemCount = itemCount;
    result.revisions = revisions.clone();
    result.revisionCount = revisionCount;
    result.undone.addAll(undone);
    result.orders.putAll(orders);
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

  public void recordOrder(String receipt, List<String> items) {
    orders.put(receipt, List.copyOf(items));
  }

  public List<String> orderItems(String receipt) {
    return orders.getOrDefault(receipt, List.of());
  }

  public Map<String, List<String>> orders() {
    return Collections.unmodifiableMap(orders);
  }

  public boolean isUndone(String id) {
    return undone.contains(id);
  }

  public void undo(String id) {
    undone.add(id);
  }

  public Iterable<String> undoneIds() {
    return Collections.unmodifiableSet(undone);
  }

  public Expense latest(String id) {
    if (isUndone(id)) return null;
    for (int i = revisionCount - 1; i >= 0; i--)
      if (revisions[i].id.equals(id)) return revisions[i];
    return null;
  }
}
