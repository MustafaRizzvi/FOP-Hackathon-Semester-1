package campus.model;

import java.time.LocalDate;
import java.util.Optional;

public final class FoodExpense extends Expense {
  private final LocalDate linked;

  public FoodExpense(
      String id, int revision, LocalDate date, long amount, String description, LocalDate linked) {
    super(id, revision, date, Category.FOOD, amount, description);
    this.linked = linked;
  }

  @Override
  public Optional<LocalDate> plannedLunchDate() {
    return Optional.ofNullable(linked);
  }
}
