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

  /** Opens the dialog centred on {@code owner}. */
  static void show(Desk owner) {
    JDialog d = new JDialog(owner, "Budget details", Dialog.ModalityType.APPLICATION_MODAL);
    d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    d.getContentPane().setBackground(BG);
    d.getRootPane()
        .registerKeyboardAction(
            e -> d.dispose(),
            KeyStroke.getKeyStroke("ESCAPE"),
            JComponent.WHEN_IN_FOCUSED_WINDOW);

    Col content = content(owner.service);
    content.setBorder(new EmptyBorder(14, 24, 6, 24));
    Btn close = primary("Close", d::dispose);
    close.setName("details.close");
    JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 7));
    south.setBackground(CARD);
    south.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
    south.add(close);
    d.setLayout(new BorderLayout());
    d.add(content);
    d.add(south, BorderLayout.SOUTH);
    d.getRootPane().setDefaultButton(close);

    // Wrapping text needs a width before its height is known, so size in two passes.
    JComponent pane = (JComponent) d.getContentPane();
    pane.setPreferredSize(new Dimension(WIDTH, 900));
    d.pack();
    for (int i = 0; i < 3; i++) {
      invalidateTree(pane);
      pane.validate();
    }
    int height = content.getPreferredSize().height + south.getPreferredSize().height;
    pane.setPreferredSize(new Dimension(WIDTH, height));
    d.pack();
    invalidateTree(pane);
    pane.validate();
    d.setLocationRelativeTo(owner);
    d.setVisible(true);
  }

  // ---------------------------------------------------------------- content

  static Col content(LedgerService service) {
    Plan p = service.data().plan;
    BudgetService.Budget b = service.budget();
    Col c = new Col();
    c.put(label("Budget details", 20, Font.BOLD, INK));
    c.gap(2);
    c.put(note("How the plan, your payments and the dates counted produce your cap."));
    c.gap(10);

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
            "larger of 0 and "
                + rm(p.allowance)
                + " − "
                + rm(p.rent)
                + " − "
                + rm(p.commute)
                + " = "
                + rm(b.target())));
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
            .add("Monthly actual (food + rent + transport + other)", rm(b.actual()), true, INK));
    section(c);

    c.put(title("Available funds"));
    c.gap(3);
    c.put(
        note(
            "Allowance − larger of reserved or paid rent − larger of reserved or paid transport"
                + " − food − other. Unpaid commitments reduce what is available but count as spending"
                + " only once paid."));
    c.gap(3);
    Rows funds = new Rows().add("Signed balance", rm(b.balance()), false, b.balance() < 0 ? BAD : INK);
    funds.add("Available for food", rm(b.available()), true, INK);
    if (b.deficit() > 0) funds.add("Deficit", rm(b.deficit()), true, BAD);
    c.put(funds);
    section(c);

    c.put(title("Dates counted and rounding"));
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
    c.put(body(dates.length() == 0 ? "None. No lunches planned." : "Dates counted:  " + dates));
    c.gap(3);
    if (b.remaining() == 0)
      c.put(
          body(
              b.deficit() > 0
                  ? "No lunches planned. Deficit " + rm(b.deficit()) + "."
                  : "No lunches planned. Residual " + rm(b.balance()) + "."));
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
                  + " each, rounded down to a whole sen. "
                  + (b.remainder() == 0
                      ? "Nothing is left over."
                      : b.remainder()
                          + " sen ("
                          + rm(b.remainder())
                          + ") is held for the next calculation.")));
    c.gap(2);
    c.put(
        note(
            "Only unfilled dates from today count. A date drops out once passed or linked to a lunch."));
    return c;
  }

  private static void section(Col c) {
    c.gap(6);
    JSeparator s = new JSeparator();
    s.setForeground(RULE);
    s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
    s.setAlignmentX(Component.LEFT_ALIGNMENT);
    c.put(s);
    c.gap(6);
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
      g.insets = new Insets(1, 0, 1, 0);
      g.gridx = 0;
      g.weightx = 1;
      g.fill = GridBagConstraints.HORIZONTAL;
      g.anchor = GridBagConstraints.NORTHWEST;
      add(label(name, 14, MUTED), g);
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
