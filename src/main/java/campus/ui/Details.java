package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.*;

/** The "Budget details" popup: one compact page, no scroll bar. */
final class Details {
  private static final int WIDTH = 680;

  private Details() {}

  /** Opens the breakdown as a drawer in the main window. */
  static void show(Desk owner) {
    Sheet s = new Sheet("Budget details", "How your plan, payments and remaining lunch dates produce your cap.");
    s.setName("details");
    Col content = content(owner.service, false);
    s.put(content);
    Btn close = primary("Close", s::close);
    close.setName("details.close");
    s.actions(close);
    s.showModal(owner);
  }

  // ---------------------------------------------------------------- content

  static Col content(LedgerService service) {
    return content(service, true);
  }

  static Col content(LedgerService service, boolean withTitle) {
    Plan p = service.data().plan;
    BudgetService.Budget b = service.budget();
    Col c = new Col();
    if (withTitle) {
      c.put(label("Budget details", 18, Font.BOLD, INK));
      c.gap(2);
      c.put(note("How your plan, payments and remaining lunch dates produce your cap."));
      c.gap(12);
    }

    c.put(title("Commitments"));
    c.gap(3);
    c.put(
        new Rows()
            .add("Allowance", rm(p.allowance), false, INK)
            .add("Rent, reserved", rm(p.rent), false, INK)
            .add("Rent, paid", rm(b.rent()), false, INK)
            .add("Transport, reserved", rm(p.commute), false, INK)
            .add("Transport, paid", rm(b.transit()), false, INK));
    section(c);

    c.put(title("Original food target"));
    c.gap(3);
    c.put(
        body(
            rm(p.allowance)
                + " − "
                + rm(p.rent)
                + " − "
                + rm(p.commute)
                + " = "
                + rm(b.target())
                + (b.shortfall() > 0 ? " (it never goes below RM 0.00)" : "")));
    if (b.shortfall() > 0) {
      c.gap(3);
      c.put(
          new Wrap(
              "Commitments exceed the allowance by " + rm(b.shortfall()) + ".",
              14,
              Font.BOLD,
              BAD));
    }
    section(c);

    c.put(title("Actual spending"));
    c.gap(3);
    c.put(
        new Rows()
            .add("Food", rm(b.food()), false, INK)
            .add("Other", rm(b.other()), false, INK)
            .add("Total spent (food, rent, transport and other)", rm(b.actual()), true, INK));
    section(c);

    c.put(title("Money left"));
    c.gap(3);
    c.put(
        note(
            "Allowance minus rent and transport (whichever is higher: planned or paid), minus food"
                + " and other spending. Unpaid rent and transport are set aside but only count as"
                + " spending once you log the payment."));
    c.gap(3);
    Rows funds = new Rows().add("Balance after commitments", rm(b.balance()), false, b.balance() < 0 ? BAD : INK);
    funds.add("Available for food", rm(b.available()), true, INK);
    if (b.deficit() > 0) funds.add("Deficit", rm(b.deficit()), true, BAD);
    c.put(funds);
    section(c);

    c.put(title("How your lunch cap is worked out"));
    c.gap(3);
    boolean compact = p.slotCount > 6;
    StringBuilder dates = new StringBuilder();
    for (int i = 0; i < p.slotCount; i++) {
      LocalDate day = p.slot(i);
      if (!day.isBefore(service.today()) && BudgetService.vacant(service.data(), day, null)) {
        if (dates.length() > 0) dates.append(compact ? ", " : "  ·  ");
        dates.append(compact ? day.getDayOfMonth() + " " + date(day).split(" ")[2] : date(day));
      }
    }
    c.put(body(dates.length() == 0 ? "No lunch dates left to plan." : "Remaining lunch dates:  " + dates));
    c.gap(3);
    if (b.remaining() == 0)
      c.put(
          body(
              b.deficit() > 0
                  ? "No lunch dates left. You are " + rm(b.deficit()) + " over your allowance."
                  : "No lunch dates left. " + rm(b.balance()) + " is unspent."));
    else
      c.put(
          body(
              rm(b.available())
                  + " ÷ "
                  + b.remaining()
                  + " lunch"
                  + (b.remaining() == 1 ? "" : "es")
                  + " = "
                  + rm(b.cap())
                  + " per lunch (rounded down to the sen). "
                  + (b.remainder() == 0
                      ? "Nothing is left over."
                      : "The leftover " + b.remainder() + " sen rolls into the next calculation.")));
    c.gap(2);
    c.put(
        note(
            "Only dates from today with no lunch logged count. A date drops out once it passes or a lunch is logged for it."));
    return c;
  }

  private static void section(Col c) {
    c.gap(10);
    JSeparator s = new JSeparator();
    s.setForeground(RULE);
    s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
    s.setAlignmentX(Component.LEFT_ALIGNMENT);
    c.put(s);
    c.gap(10);
  }

  /** Two-column rows with tighter spacing than the shared dialog rows. */
  private static final class Rows extends JPanel {
    private int row;

    Rows() {
      super(new GridBagLayout());
      setOpaque(false);
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    Rows add(String name, String value, boolean strong, Color color) {
      GridBagConstraints g = new GridBagConstraints();
      g.gridy = row++;
      g.insets = new Insets(3, 0, 3, 0);
      g.gridx = 0;
      g.weightx = 1;
      g.fill = GridBagConstraints.HORIZONTAL;
      g.anchor = GridBagConstraints.NORTHWEST;
      JLabel n = label(name, 14, MUTED);
      n.setMinimumSize(new Dimension(20, n.getPreferredSize().height));
      add(n, g);
      g.insets = new Insets(3, 12, 3, 0);
      g.gridx = 1;
      g.weightx = 0;
      g.fill = GridBagConstraints.NONE;
      g.anchor = GridBagConstraints.NORTHEAST;
      JLabel v = label(value, 14, strong ? Font.BOLD : Font.PLAIN, color);
      v.setHorizontalAlignment(SwingConstants.RIGHT);
      add(v, g);
      return this;
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }
  }

  private static String rm(long sen) {
    return Style.rm(sen);
  }

  private static String date(LocalDate d) {
    return Style.date(d);
  }
}
