package campus.service;

import campus.io.*;
import campus.model.*;
import java.time.*;

public final class LedgerService {
  public static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
  private final Clock clock;
  private final Store store;
  private MonthData data;

  public LedgerService(Clock clock, Store store) throws StorageException {
    this.clock = clock.withZone(KL);
    this.store = store;
    data = store.load(YearMonth.from(today()));
  }

  public LocalDate today() {
    return LocalDate.now(clock);
  }

  public MonthData data() {
    return data;
  }

  public BudgetService.Budget budget() {
    return BudgetService.calculate(data, today());
  }

  public synchronized void savePlan(Plan plan) throws ValidationException, StorageException {
    if (data != null) throw new ValidationException("Plan", "The original plan is locked.");
    if (!plan.month.equals(YearMonth.from(today())))
      throw new ValidationException("Dates", "Reopen Plan for the current month.");
    for (int i = 0; i < plan.slotCount; i++)
      if (plan.slot(i).isBefore(today()))
        throw new ValidationException("Dates", "Select dates from today onwards.");
    MonthData candidate = new MonthData(plan);
    for (MealItem meal : MealItem.fixtures()) candidate.add(meal);
    publish(candidate);
  }

  public synchronized void acknowledge() throws ValidationException, StorageException {
    MonthData candidate = data.copy();
    candidate.plan = candidate.plan.acknowledge();
    publish(candidate);
  }

  public Review review(Expense base) {
    return new Review(this, data.plan.month, base, null, null);
  }

  public Review splitReview(long amount, Category category) {
    return new Review(this, data.plan.month, null, amount, category);
  }

  public synchronized Expense confirm(
      Review token,
      String rawAmount,
      String rawDate,
      Category category,
      String rawDescription,
      boolean claim)
      throws ValidationException, StorageException {
    if (token == null || token.owner != this || token.used || !token.month.equals(data.plan.month))
      throw new ValidationException("Review", "This review is closed. Open a new review.");
    if (!data.plan.month.equals(YearMonth.from(today())))
      throw new ValidationException("Date", "The month has changed. Reopen the current plan.");
    Expense old = token.id == null ? null : data.latest(token.id);
    if (token.id != null && (old == null || old.revision != token.base))
      throw new ValidationException(
          "Review", "This receipt has changed. Reopen its latest revision.");
    long amount = Money.parse(rawAmount, "Amount");
    LocalDate date;
    try {
      date = LocalDate.parse(rawDate.strip());
    } catch (DateTimeException ex) {
      throw new ValidationException("Date", "Enter a real date as YYYY-MM-DD.");
    }
    if (date.isAfter(today()))
      throw new ValidationException("Date", "The expense date cannot be in the future.");
    if (token.splitAmount != null
        && (amount != token.splitAmount || category != token.splitCategory))
      throw new ValidationException(
          "Amount", "Keep the agreed split, or cancel and enter a new split.");
    String id = old == null ? nextId() : old.id;
    Expense e =
        validated(
            data, id, token.base + 1, date, category, amount, rawDescription, claim ? date : null);
    MonthData candidate = data.copy();
    candidate.add(e);
    publish(candidate);
    token.used = true;
    return e;
  }

  public static Expense validated(
      MonthData data,
      String id,
      int revision,
      LocalDate date,
      Category category,
      long amount,
      String description,
      LocalDate link)
      throws ValidationException {
    if (amount <= 0 || amount > Money.MAX)
      throw new ValidationException("Amount", "Enter a positive amount up to RM 999,999.99.");
    if (!YearMonth.from(date).equals(data.plan.month))
      throw new ValidationException("Date", "Use a date in the plan month.");
    if (category == null) throw new ValidationException("Category", "Choose an expense category.");
    String trimmed = description == null ? "" : description.strip();
    if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > 120)
      throw new ValidationException("Description", "Use 1 to 120 characters for the description.");
    if (link != null
        && (category != Category.FOOD
            || !link.equals(date)
            || !BudgetService.vacant(data, date, id)))
      throw new ValidationException(
          "Planned lunch", "Choose a vacant planned lunch on the food expense date.");
    return category == Category.FOOD
        ? new FoodExpense(id, revision, date, amount, trimmed, link)
        : new Expense(id, revision, date, category, amount, trimmed);
  }

  private String nextId() {
    long max = 0;
    for (int i = 0; i < data.revisionCount(); i++)
      max = Math.max(max, Long.parseLong(data.row(i).id.substring(1)));
    return String.format(java.util.Locale.ROOT, "T%03d", max + 1);
  }

  private void publish(MonthData candidate) throws StorageException {
    store.save(candidate);
    data = candidate;
  }
}
