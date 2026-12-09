package campus.service;

import campus.io.StorageException;
import campus.model.Category;
import campus.model.Expense;
import campus.model.Money;
import campus.model.MonthData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record SpendingSummary(int receiptCount, int comparableCount, List<Flag> flags) {
  private static final int MIN_HISTORY = 3;
  private static final int THRESHOLD_MULTIPLE = 2;

  public record Flag(MonthlyStatement.Line receipt, long medianTwiceSen, int historyCount) {
    public String medianRm() {
      // An even-sized sample can have a median halfway between two whole sen.
      return "RM " + java.math.BigDecimal.valueOf(medianTwiceSen * 5, 3)
          .stripTrailingZeros().setScale(medianTwiceSen % 2 == 0 ? 2 : 3).toPlainString();
    }
  }

  public SpendingSummary {
    flags = List.copyOf(flags);
  }

  public static String rule() {
    return "Review threshold: at least " + THRESHOLD_MULTIPLE + "x the median of "
        + MIN_HISTORY + " or more same-category receipts dated before the purchase.";
  }

  /** Uses active receipts from the statement and saved earlier months on the same ledger. */
  public static SpendingSummary forStatement(
      MonthlyStatement statement, LedgerService ledger, MonthData reportMonth) {
    List<MonthData> history;
    try {
      history = ledger.purchaseHistory(reportMonth);
    } catch (StorageException ex) {
      history = List.of(); // The statement still contains the current month's usable history.
    }

    List<Flag> flags = new ArrayList<>();
    int receipts = 0;
    int comparable = 0;
    for (Category category : Category.values()) {
      var group = statement.group(category);
      receipts += group.count();
      if (group.count() == 0) continue;

      List<Expense> earlier = new ArrayList<>();
      for (MonthData month : history) {
        if (!month.plan.month.isBefore(statement.month)) continue;
        for (int i = 0; i < month.revisionCount(); i++) {
          Expense expense = month.row(i);
          if (expense.category == category && expense == month.latest(expense.id))
            earlier.add(expense);
        }
      }

      List<Long> amounts = new ArrayList<>();
      LocalDate baselineDate = null;
      int currentIndex = 0;
      for (int i = 0; i < group.count(); i++) {
        var receipt = group.line(i);
        if (!receipt.date().equals(baselineDate)) {
          if (baselineDate == null)
            for (Expense expense : earlier) amounts.add(expense.amount);
          // Same-day receipts have no reliable ordering, so only use earlier dates.
          while (currentIndex < i && group.line(currentIndex).date().isBefore(receipt.date()))
            amounts.add(group.line(currentIndex++).amountSen());
          Collections.sort(amounts);
          baselineDate = receipt.date();
        }
        int n = amounts.size();
        if (n < MIN_HISTORY) continue;
        comparable++;
        long medianTwice = amounts.get((n - 1) / 2) + amounts.get(n / 2);
        if (receipt.amountSen() * 2 >= THRESHOLD_MULTIPLE * medianTwice)
          flags.add(new Flag(receipt, medianTwice, n));
      }
    }
    return new SpendingSummary(receipts, comparable, flags);
  }

  public String fallback(MonthlyStatement statement) {
    if (receiptCount == 0) return "No payments were recorded for this period.";
    String total = "Recorded spending was " + Money.rm(statement.totalSen) + ". ";
    if (comparableCount == 0) return total + "There was insufficient prior history for comparison.";
    if (flags.isEmpty()) return total + "No comparable purchases met the review threshold.";
    int count = flags.size();
    return total + (count == 1 ? "1 purchase met the review threshold."
        : count + " purchases met the review threshold.");
  }
}
