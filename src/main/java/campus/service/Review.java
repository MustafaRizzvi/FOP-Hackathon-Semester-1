package campus.service;

import campus.model.*;
import java.time.YearMonth;
import java.util.List;

/** One Java-issued authorisation for the confirm button. A draft has no storage privileges. */
public final class Review {
  final LedgerService owner;
  final String id;
  final int base;
  final YearMonth month;
  final Long splitAmount;
  final Category splitCategory;
  List<String> orderItems = List.of();
  boolean used;
  Expense chatReceipt;

  Review(
      LedgerService owner, YearMonth month, Expense e, Long splitAmount, Category splitCategory) {
    this.owner = owner;
    this.month = month;
    this.id = e == null ? null : e.id;
    this.base = e == null ? 0 : e.revision;
    this.splitAmount = splitAmount;
    this.splitCategory = splitCategory;
  }

  public String id() {
    return id;
  }

  public void cancel() {
    used = true;
  }
}
