package campus.ui;

import static campus.ui.Style.*;

import campus.io.StorageException;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.io.IOException;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Screen 2: what can I spend, and where can I eat. */
final class FinderPane extends JPanel {
  private final Desk desk;
  private MealItem.Catalogue catalogue;

  FinderPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BorderLayout());
    MonthData d = desk.service.data();
    BudgetService.Budget b = desk.service.budget();
    LocalDate today = desk.service.today();
    Plan plan = d.plan;
    Page page = new Page();
    page.setBorder(new EmptyBorder(0, 32, 24, 32));

    JLabel todayLabel = label("Today  " + longDate(LocalDate.now(LedgerService.KL)), 14, MUTED);
    todayLabel.setName("finder.today");
    page.put(todayLabel);
    page.gap(8);
    Btn log = primary("Log expense", () -> desk.showPage(Desk.CHAT));
    log.setName("finder.log");
    Btn details = secondary("Budget details", desk::budgetDetails);
    details.setName("finder.details");
    Btn browse = secondary("Browse Ondewei menu", this::showOndewei);
    browse.setName("finder.ondewei.menu");
    page.put(buttons(log, details));
    page.gap(8);
    page.put(buttons(browse));
    page.gap(14);

    // Messages that change what the numbers mean.
    if (!plan.acknowledged) {
      Btn acknowledge = secondary("Acknowledge", null);
      acknowledge.setName("finder.acknowledge");
      Banner earlier =
          new Banner(
              false,
              "Earlier expenses entered? If you started mid-month, record earlier payments and"
                  + " purchases in Expense chat using their real dates.",
              secondary("Log earlier expense", () -> desk.showPage(Desk.CHAT)),
              acknowledge);
      acknowledge.addActionListener(
          e ->
              desk.save(
                  this,
                  desk.service::acknowledge,
                  new Desk.Outcome() {
                    public void busy(boolean on) {
                      acknowledge.setEnabled(!on);
                    }

                    public void saved() {
                      desk.showPage(Desk.FINDER);
                    }

                    public void invalid(ValidationException ex) {
                      earlier.show(ex.getMessage());
                    }

                    public void failed(String message) {
                      earlier.show(message);
                    }
                  }));
      page.put(earlier);
      page.gap(10);
    }
    if (b.deficit() > 0) {
      page.put(
          new Banner(
              true,
              "Deficit "
                  + rm(b.deficit())
                  + ". Spending and commitments have passed the allowance, so nothing is available"
                  + " for food."));
      page.gap(10);
    }
    int expired = 0;
    for (int i = 0; i < plan.slotCount; i++)
      if (plan.slot(i).isBefore(today) && BudgetService.vacant(d, plan.slot(i), null)) expired++;
    if (expired > 0) {
      page.put(
          new Banner(
              false,
              expired
                  + " planned date"
                  + (expired == 1 ? " has" : "s have")
                  + " passed with no lunch logged. "
                  + (expired == 1 ? "It no longer counts" : "They no longer count")
                  + " towards your cap."));
      page.gap(10);
    }

    if (b.next() != null) {
      page.put(hero(b));
      page.gap(16);
      Grid metrics = grid(2, 16);
      metrics.add(
          metric(
              "Available for food",
              rm(b.available()),
              "across " + b.remaining() + " unfilled lunch" + (b.remaining() == 1 ? "" : "es"),
              b.available() == 0 ? MUTED : INK));
      metrics.add(
          metric(
              "Lunches left",
              "" + b.remaining(),
              b.remainder() == 0 ? "Caps are rounded down to a whole sen." : b.remainder() + " sen held for later.",
              INK));
      page.put(metrics);
    } else {
      Grid metrics = grid(3, 16);
      metrics.add(metric("Available for food", rm(b.available()), null, b.available() == 0 ? MUTED : INK));
      if (b.deficit() > 0)
        metrics.add(metric("Deficit", rm(b.deficit()), "No cap while lunches are unplanned.", BAD));
      else metrics.add(metric("Residual balance", rm(b.balance()), "No cap: no lunches left to plan.", INK));
      metrics.add(metric("Next lunch", "None", noSlotReason(plan, expired), INK));
      page.put(metrics);
    }
    page.gap(16);

    if (b.next() == null) {
      Col empty = card();
      empty.put(title("No lunches planned."));
      empty.gap(6);
      empty.put(note(noSlotReason(plan, expired)));
      empty.gap(8);
      empty.put(note("Edit lunch dates from Profile or log purchases in Expense chat."));
      page.put(empty);
      page.gap(14);
      recommendations(page, d, b);
      add(scroll(page));
      return;
    }

    recommendations(page, d, b);
    add(scroll(page));
  }

  private void recommendations(Page page, MonthData current, BudgetService.Budget budget) {
    try {
      if (catalogue == null) catalogue = MealFinder.loadOndewei();
      java.util.List<MonthData> history;
      try {
        history = desk.service.purchaseHistory(current);
      } catch (StorageException ex) {
        history = java.util.List.of(current);
        page.put(note("Only this month's purchases are available."));
      }
      var purchases = MealFinder.previouslyBought(catalogue, history);
      OndeweiPane pane = OndeweiPane.recommendations(
          catalogue, current.plan, budget, desk.ondeweiCart, purchases);
      pane.connectCart(desk);
      page.put(pane);
    } catch (IOException ex) {
      page.put(new Banner(true, "Ondewei recommendations are unavailable."));
    }
  }

  private void showOndewei() {
    try {
      if (catalogue == null) catalogue = MealFinder.loadOndewei();
      OndeweiPane.show(desk, this, "Browse Ondewei menu", OndeweiPane.browse(catalogue, desk.ondeweiCart));
    } catch (IOException ex) {
      Dialogs.info(this, "Ondewei menu unavailable", ex.getMessage());
    }
  }

  /** Banner: the next scheduled lunch and its cap. */
  private static final class HeroBanner extends HeroCard {
    HeroBanner() {
      super(20, 24);
      setLayout(new BorderLayout(20, 0));
    }
  }

  private JComponent hero(BudgetService.Budget b) {
    HeroBanner h = new HeroBanner();
    h.setName("finder.hero");
    Col left = new Col();
    left.put(caption("Next planned lunch"));
    left.gap(6);
    left.put(label(date(b.next()), 32, Font.BOLD, INK));
    left.gap(2);
    left.put(label(longDate(b.next()), 14, MUTED));
    h.add(left);
    Card cap = new Card(CARD, RULE, 16, 18, true);
    cap.put(caption("Next lunch cap"));
    cap.gap(6);
    cap.put(label(rm(b.cap()), 30, Font.BOLD, b.available() == 0 ? MUTED : INK));
    cap.gap(4);
    cap.put(
        new Wrap(
            b.available() == 0
                ? "Nothing left for food."
                : b.remainder() == 0 ? "Rounded down to a whole sen." : b.remainder() + " sen held for later.",
            13,
            Font.PLAIN,
            MUTED));
    cap.setPreferredSize(new Dimension(240, cap.getPreferredSize().height));
    h.add(cap, BorderLayout.EAST);
    return h;
  }

  private static String noSlotReason(Plan plan, int expired) {
    if (plan.slotCount == 0) return "You did not select any campus dates.";
    if (expired > 0) return "The remaining planned dates have passed.";
    return "Every planned date has a lunch logged.";
  }

}
