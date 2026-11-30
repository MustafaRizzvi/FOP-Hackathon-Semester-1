package campus.ui;

import static campus.model.Money.rm;

import campus.model.*;
import campus.service.*;

final class Details {
  static String text(LedgerService service) {
    Plan p = service.data().plan;
    var b = service.budget();
    StringBuilder dates = new StringBuilder();
    for (int i = 0; i < p.slotCount; i++)
      if (!p.slot(i).isBefore(service.today())
          && BudgetService.vacant(service.data(), p.slot(i), null)) {
        if (dates.length() > 0) dates.append(", ");
        dates.append(p.slot(i));
      }
    return Style.lines(
        "Allowance   " + rm(p.allowance),
        "Rent   " + rm(p.rent) + " reserved  /  " + rm(b.rent()) + " paid",
        "Transport   " + rm(p.commute) + " reserved  /  " + rm(b.transit()) + " paid",
        "Original food target   "
            + rm(b.target())
            + "     Commitment shortfall   "
            + rm(b.shortfall()),
        "",
        "Food paid   " + rm(b.food()) + "     Other paid   " + rm(b.other()),
        "Balance = allowance − larger of reserved or paid rent − larger of reserved or paid"
            + " transport − food − other",
        "Signed balance   "
            + rm(b.balance())
            + "     Available   "
            + rm(b.available())
            + "     Deficit   "
            + rm(b.deficit()),
        "",
        "Unfilled dates counted   " + (dates.length() == 0 ? "None" : dates),
        b.remaining() == 0
            ? "No lunches planned."
            : b.available()
                + " sen ÷ "
                + b.remaining()
                + " lunches = "
                + b.cap()
                + " sen per lunch; "
                + b.remainder()
                + " sen held for recalculation.");
  }
}
