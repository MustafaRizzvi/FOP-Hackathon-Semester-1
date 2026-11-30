package campus.model;

import java.time.LocalDate;
import java.util.Optional;

public class Expense {
  public final String id, description;
  public final int revision;
  public final Category category;
  public final long amount;
  public final LocalDate date;

  public Expense(
      String id, int revision, LocalDate date, Category category, long amount, String description) {
    this.id = id;
    this.revision = revision;
    this.date = date;
    this.category = category;
    this.amount = amount;
    this.description = description;
  }

  public Optional<LocalDate> plannedLunchDate() {
    return Optional.empty();
  }
}
