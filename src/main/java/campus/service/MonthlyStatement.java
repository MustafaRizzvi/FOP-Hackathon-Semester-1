package campus.service;

import campus.io.StorageException;
import campus.model.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;
import java.util.OptionalLong;

/** Immutable account snapshot shared by the dashboard, receipt book and email. All amounts are sen. */
public final class MonthlyStatement {
  public record Line(String id, int revision, LocalDate date, Category category, long amountSen,
      String description, Optional<String> merchant) {}

  public record Week(LocalDate start, LocalDate end, long totalSen) {}

  public static final class Group {
    public final Category category;
    public final long totalSen;
    private final Line[] lines;

    private Group(Category category, long totalSen, Line[] lines) {
      this.category = category;
      this.totalSen = totalSen;
      this.lines = lines;
    }

    public int count() { return lines.length; }
    public Line line(int index) { return lines[index]; }
  }

  public final String accountId;
  public final YearMonth month;
  public final LocalDate cutoff;
  public final long totalSen;
  public final long foodActualSen;
  public final OptionalLong foodTargetSen;
  public final OptionalLong unpaidRentSen;
  public final OptionalLong unpaidTransportSen;
  public final String summary;
  private final Group[] groups = new Group[Category.values().length];
  private final Week[] weeks = new Week[6];
  private int weekCount;

  public Group group(Category category) { return groups[category.ordinal()]; }
  public int weekCount() { return weekCount; }
  public Week week(int index) {
    if (index < 0 || index >= weekCount) throw new IndexOutOfBoundsException(index);
    return weeks[index];
  }

  /**
   * Inclusive KL expense-date cutoff. AccountSession resolves revisions before date filtering.
   * The ledger has no revision timestamps, so this reports current corrections to earlier purchases.
   */
  public static MonthlyStatement forAccount(AccountSession account, YearMonth month, LocalDate cutoff)
      throws StorageException, ValidationException {
    if (account == null || month == null || cutoff == null)
      throw new ValidationException("Statement", "Choose an account, month and cutoff date.");
    var snapshot = account.statement(month);
    return new MonthlyStatement(account.accountId(), month, cutoff, snapshot);
  }

  private MonthlyStatement(String accountId, YearMonth month, LocalDate cutoff,
      AccountSession.Statement snapshot) {
    this.accountId = accountId;
    this.month = month;
    this.cutoff = cutoff;
    Plan plan = snapshot == null ? null : snapshot.plan();
    Expense[] receipts = snapshot == null ? new Expense[0] : snapshot.receipts();
    Arrays.sort(receipts, Comparator.comparing((Expense e) -> e.date).thenComparing(e -> e.id));
    MonthData included = new MonthData(plan);
    int[] counts = new int[groups.length];
    LocalDate first = month.atDay(1);
    LocalDate last = cutoff.isBefore(month.atEndOfMonth()) ? cutoff : month.atEndOfMonth();
    // Calendar weeks start on Monday. Keep empty weeks and clip both edges of the range.
    for (LocalDate start = first; !start.isAfter(last); ) {
      int remaining = 7 - start.getDayOfWeek().getValue();
      LocalDate end = start.plusDays(Math.min(remaining, last.getDayOfMonth() - start.getDayOfMonth()));
      weeks[weekCount++] = new Week(start, end, 0);
      if (end.equals(last)) break;
      start = end.plusDays(1);
    }
    for (Expense e : receipts) {
      if (e.date.isBefore(first) || e.date.isAfter(last)) continue;
      included.add(e);
      counts[e.category.ordinal()]++;
    }
    var budget = plan == null ? null : BudgetService.calculate(included, last);
    for (Category c : Category.values()) {
      groups[c.ordinal()] = new Group(c, budget == null ? 0 : budget.total(c), new Line[counts[c.ordinal()]]);
    }
    Arrays.fill(counts, 0);
    int w = 0;
    for (int i = 0; i < included.revisionCount(); i++) {
      Expense e = included.row(i);
      int c = e.category.ordinal();
      // Expense only stores free text. It cannot verify a merchant.
      groups[c].lines[counts[c]++] = new Line(e.id, e.revision, e.date, e.category, e.amount,
          e.description, Optional.empty());
      while (e.date.isAfter(weeks[w].end())) w++;
      Week week = weeks[w];
      weeks[w] = new Week(week.start(), week.end(), week.totalSen() + e.amount);
    }
    totalSen = budget == null ? 0 : budget.actual();
    foodActualSen = group(Category.FOOD).totalSen;
    foodTargetSen = budget == null ? OptionalLong.empty() : OptionalLong.of(budget.target());
    unpaidRentSen = plan == null ? OptionalLong.empty() : OptionalLong.of(Math.max(0, plan.rent - budget.rent()));
    unpaidTransportSen = plan == null ? OptionalLong.empty() : OptionalLong.of(Math.max(0, plan.commute - budget.transit()));
    summary = observations();
  }

  private String observations() {
    String text = totalSen == 0 ? "No payments were recorded for this period."
        : "Recorded spending was " + Money.rm(totalSen) + ".";
    if (foodTargetSen.isEmpty()) text += " No food target is on record.";
    else if (totalSen > 0) {
      long difference = foodActualSen - foodTargetSen.getAsLong();
      if (difference > 0) text += " Food spending exceeded the original target by " + Money.rm(difference) + ".";
      else if (difference == 0) text += " Food spending matched the original target.";
      else text += " Food spending was " + Money.rm(-difference) + " below the original monthly target.";
    }
    return text + " These records do not support a specific savings recommendation.";
  }
}
