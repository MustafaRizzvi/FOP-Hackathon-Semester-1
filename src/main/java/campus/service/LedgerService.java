package campus.service;

import campus.io.*;
import campus.model.*;
import java.time.*;
import java.util.List;

public final class LedgerService {
  public static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
  private final Clock clock;
  private final Store store;
  private volatile MonthData data;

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
    savePlan(plan, null);
  }

  public synchronized void savePlan(Plan plan, Profile profile)
      throws ValidationException, StorageException {
    checkProfile(profile);
    if (data != null) throw new ValidationException("Plan", "The original plan is locked.");
    if (!plan.month.equals(YearMonth.from(today())))
      throw new ValidationException("Dates", "Reopen Plan for the current month.");
    for (int i = 0; i < plan.slotCount; i++)
      if (plan.slot(i).isBefore(today()))
        throw new ValidationException("Dates", "Select dates from today onwards.");
    MonthData candidate = new MonthData(plan);
    candidate.profile = profile;
    for (MealItem meal : MealItem.fixtures()) candidate.add(meal);
    publish(candidate);
  }

  public synchronized void updateProfile(Plan plan, Profile profile)
      throws ValidationException, StorageException {
    if (data == null) {
      savePlan(plan, profile);
      return;
    }
    checkProfile(profile);
    LocalDate today = today();
    if (!plan.month.equals(data.plan.month) || !plan.month.equals(YearMonth.from(today)))
      throw new ValidationException("Dates", "Reopen Profile for the current month.");
    for (int i = 0; i < plan.slotCount; i++)
      if (plan.slot(i).isBefore(today) && !data.plan.hasSlot(plan.slot(i)))
        throw new ValidationException("Dates", "New dates must be today or later.");
    for (int i = 0; i < data.plan.slotCount; i++)
      if (data.plan.slot(i).isBefore(today) && !plan.hasSlot(data.plan.slot(i)))
        throw new ValidationException("Dates", "Keep past lunch dates.");
    for (int i = 0; i < data.revisionCount(); i++)
      if (data.row(i).plannedLunchDate().filter(date -> !plan.hasSlot(date)).isPresent())
        throw new ValidationException("Dates", "Keep lunch dates linked to receipts.");
    MonthData candidate = data.copy();
    candidate.plan = data.plan.acknowledged ? plan.acknowledge() : plan;
    candidate.profile = profile;
    publish(candidate);
  }

  private static void checkProfile(Profile profile) throws ValidationException {
    if (profile == null) return;
    if (profile.invalidName() != null) throw new ValidationException("Name", profile.invalidName());
    if (profile.invalidAge() != null) throw new ValidationException("Age", profile.invalidAge());
    if (profile.invalidCampus() != null)
      throw new ValidationException("Campus", profile.invalidCampus());
  }

  public boolean wasReset() {
    return store.wasReset();
  }

  public synchronized LedgerService reset() throws StorageException {
    store.reset();
    data = null;
    return this;
  }

  public synchronized void acknowledge() throws ValidationException, StorageException {
    MonthData candidate = data.copy();
    candidate.plan = candidate.plan.acknowledge();
    publish(candidate);
  }

  public Review review(Expense base) {
    return new Review(this, data.plan.month, base, null, null);
  }

  public Review reviewCart(List<String> itemIds) {
    Review token = review(null);
    token.orderItems = List.copyOf(itemIds);
    return token;
  }

  public List<MonthData> purchaseHistory(MonthData current) throws StorageException {
    var history = store.previousMonths(current.plan.month);
    history.add(current);
    return history;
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
    if (data == null || token == null || token.owner != this || token.used || !token.month.equals(data.plan.month))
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
    if (category == Category.FOOD && !token.orderItems.isEmpty())
      candidate.recordOrder(e.id, token.orderItems);
    publish(candidate);
    token.used = true;
    return e;
  }

  public synchronized Expense confirmChat(
      Review token, String amount, String date, Category category, String description)
      throws ValidationException, StorageException {
    if (token == null || token.owner != this || token.id != null || token.splitAmount != null)
      throw new ValidationException("Review", "Open a new chat request.");
    if (token.chatReceipt == null)
      token.chatReceipt = confirm(token, amount, date, category, description, false);
    if (data == null || data.latest(token.chatReceipt.id) != token.chatReceipt)
      throw new ValidationException("Review", "This request has already been saved and the receipt has changed.");
    return token.chatReceipt;
  }

  public synchronized void undoChat(Review token) throws ValidationException, StorageException {
    Expense receipt = token != null && token.owner == this ? token.chatReceipt : null;
    if (data == null || receipt == null || receipt.revision != 1
        || data.latest(receipt.id) != receipt
        || !data.plan.month.equals(YearMonth.from(today())))
      throw new ValidationException("Review", "This receipt is unavailable or has been corrected.");
    MonthData candidate = data.copy();
    candidate.undo(receipt.id);
    publish(candidate);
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
