package campus.service;

import campus.model.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Immutable snapshot of the active ledger for the statement PDF, week by week and category by
 * category. All amounts are sen.
 */
public final class MonthlyStatement {
  public record Line(String id, int revision, LocalDate date, Category category, long amountSen,
      String description) {}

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

  public final Plan plan;
  public final YearMonth month;
  public final LocalDate cutoff;
  public final long totalSen;
  public final long foodActualSen;
  public final long foodTargetSen;
  public final long unpaidRentSen;
  public final long unpaidCommuteSen;
  public final boolean completedMonth;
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
   * Inclusive KL expense-date cutoff. Month to date uses today as the cutoff; a completed month
   * covers the whole month. Only the latest revision of each receipt is included, so corrections
   * to earlier purchases are reported at their current values.
   */
  public static MonthlyStatement forLedger(LedgerService service, LocalDate cutoff) {
    if (service == null || cutoff == null)
      throw new IllegalArgumentException("A ledger and cutoff date are required.");
    MonthData data = service.data();
    Plan plan = data == null ? null : data.plan;
    YearMonth month = plan == null ? YearMonth.from(service.today()) : plan.month;
    if (cutoff.isBefore(month.atDay(1)) || cutoff.isAfter(month.atEndOfMonth()))
      throw new IllegalArgumentException(
          "The cutoff must be inside the ledger month " + month + ".");
    return new MonthlyStatement(plan, month, cutoff, data);
  }

  private MonthlyStatement(Plan plan, YearMonth month, LocalDate cutoff, MonthData data) {
    this.plan = plan;
    this.month = month;
    this.cutoff = cutoff;
    completedMonth = cutoff.equals(month.atEndOfMonth());
    LocalDate first = month.atDay(1);
    LocalDate last = cutoff.isBefore(month.atEndOfMonth()) ? cutoff : month.atEndOfMonth();
    // Calendar weeks start on Monday. Keep empty weeks and clip both edges of the range.
    for (LocalDate start = first; !start.isAfter(last); ) {
      int remaining = 7 - start.getDayOfWeek().getValue();
      LocalDate end =
          start.plusDays(Math.min(remaining, last.getDayOfMonth() - start.getDayOfMonth()));
      weeks[weekCount++] = new Week(start, end, 0);
      if (end.equals(last)) break;
      start = end.plusDays(1);
    }
    // Latest revision of each receipt, in date order.
    Expense[] latest = new Expense[data == null ? 0 : data.revisionCount()];
    int receiptCount = 0;
    if (data != null)
      for (int i = 0; i < data.revisionCount(); i++) {
        Expense e = data.row(i);
        if (e == data.latest(e.id)) latest[receiptCount++] = e;
      }
    Expense[] receipts = Arrays.copyOf(latest, receiptCount);
    Arrays.sort(receipts, Comparator.comparing((Expense e) -> e.date).thenComparing(e -> e.id));

    int[] counts = new int[groups.length];
    long[] totals = new long[groups.length];
    int w = 0;
    for (Expense e : receipts) {
      if (e.date.isAfter(last)) continue;
      counts[e.category.ordinal()]++;
      totals[e.category.ordinal()] = Math.addExact(totals[e.category.ordinal()], e.amount);
      while (e.date.isAfter(weeks[w].end())) w++;
      Week week = weeks[w];
      weeks[w] = new Week(week.start(), week.end(), week.totalSen() + e.amount);
    }
    for (Category c : Category.values())
      groups[c.ordinal()] = new Group(c, totals[c.ordinal()], new Line[counts[c.ordinal()]]);
    int[] fill = new int[groups.length];
    for (Expense e : receipts) {
      if (e.date.isAfter(last)) continue;
      groups[e.category.ordinal()].lines[fill[e.category.ordinal()]++] =
          new Line(e.id, e.revision, e.date, e.category, e.amount, e.description);
    }
    totalSen = Arrays.stream(totals).reduce(0, Math::addExact);
    foodActualSen = totals[Category.FOOD.ordinal()];
    foodTargetSen = plan == null ? 0 : Math.max(0, plan.allowance - plan.rent - plan.commute);
    unpaidRentSen = plan == null ? 0 : Math.max(0, plan.rent - totals[Category.RENT.ordinal()]);
    unpaidCommuteSen =
        plan == null ? 0 : Math.max(0, plan.commute - totals[Category.TRANSPORT.ordinal()]);
    summary = observations();
  }

  private String observations() {
    String text = totalSen == 0 ? "No payments were recorded for this period."
        : "Recorded spending was " + Money.rm(totalSen) + ".";
    if (totalSen > 0 && foodTargetSen > 0) {
      long difference = foodActualSen - foodTargetSen;
      if (difference > 0)
        text += " Food spending exceeded the original target by " + Money.rm(difference) + ".";
      else if (difference == 0) text += " Food spending matched the original target.";
      else text += " Food spending was " + Money.rm(-difference)
          + " below the original monthly target.";
    }
    return text + " These records do not support a specific savings recommendation.";
  }
}
