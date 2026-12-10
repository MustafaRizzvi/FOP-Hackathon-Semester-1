package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import javax.swing.*;
import javax.swing.border.*;

/**
 * Confirmations, messages, the saved-receipt notice and revision history. All of them open inside
 * the main window ({@link Sheet}, {@link Toast}); none opens a separate window.
 */
final class Dialogs {
  private Dialogs() {}

  // ---------------------------------------------------------------- confirm

  static boolean confirm(Component parent, String title, String message, String yes, String no) {
    return confirm(parent, title, message, yes, no, true);
  }

  /** For actions that cannot be undone: Enter chooses the safe button, not the destructive one. */
  static boolean confirmDestructive(Component parent, String title, String message, String yes, String no) {
    return confirm(parent, title, message, yes, no, false);
  }

  private static boolean confirm(Component parent, String title, String message, String yes, String no, boolean yesDefault) {
    boolean[] result = new boolean[1];
    Sheet s = new Sheet(title, null, Sheet.Kind.DIALOG);
    s.setName("confirm");
    s.put(new Wrap(message, 14, Font.PLAIN, INK));
    Btn noB = secondary(no, s::close);
    noB.setName("confirm.no");
    Btn yesB = yesDefault ? primary(yes, null) : new Btn(yes, Kind.SECONDARY, null);
    yesB.setName("confirm.yes");
    if (!yesDefault) {
      yesB.setForeground(BAD);
      yesB.putClientProperty("danger", Boolean.TRUE);
    }
    yesB.addActionListener(
        e -> {
          result[0] = true;
          s.close();
        });
    s.actions(noB, yesB);
    s.setDefault(yesDefault ? yesB : noB);
    s.focusFirst(yesDefault ? yesB : noB);
    s.showModal(parent);
    return result[0];
  }

  /** A short message with a Close button, for problems the student must read. */
  static void info(Component parent, String title, String message) {
    Sheet s = new Sheet(title, null, Sheet.Kind.DIALOG);
    s.setName("info");
    s.put(new Wrap(message, 14, Font.PLAIN, INK));
    Btn close = primary("Close", s::close);
    s.actions(close);
    s.focusFirst(close);
    s.showModal(parent);
  }

  // ---------------------------------------------------------------- key/value rows

  static final class Rows extends JPanel {
    private int row;

    Rows() {
      super(new GridBagLayout());
      setOpaque(false);
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    Rows add(String name, String value, boolean strong, Color color) {
      GridBagConstraints g = new GridBagConstraints();
      g.gridy = row++;
      g.insets = new Insets(5, 0, 5, 0);
      g.anchor = GridBagConstraints.NORTHWEST;
      g.gridx = 0;
      g.weightx = 1;
      g.fill = GridBagConstraints.HORIZONTAL;
      JLabel n = label(name, 14, strong ? Font.BOLD : Font.PLAIN, strong ? INK : MUTED);
      n.setMinimumSize(new Dimension(20, n.getPreferredSize().height));
      add(n, g);
      g.gridx = 1;
      g.weightx = 0;
      g.fill = GridBagConstraints.NONE;
      g.anchor = GridBagConstraints.NORTHEAST;
      g.insets = new Insets(5, 12, 5, 0);
      JLabel v = label(value, 14, strong ? Font.BOLD : MEDIUM, color);
      v.setHorizontalAlignment(SwingConstants.RIGHT);
      add(v, g);
      return this;
    }

    Rows add(String name, String value) {
      return add(name, value, false, INK);
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }
  }

  // ---------------------------------------------------------------- receipt

  /** What a saved receipt means for the plan, in one sentence. Empty when there is nothing to add. */
  static String receiptLine(MonthData data, Expense e, BudgetService.Budget before) {
    if (e.revision == 1
        && e.plannedLunchDate().isPresent()
        && before.next() != null
        && e.date.equals(before.next())) {
      long delta = e.amount - before.cap();
      return "Counted as the " + date(e.date) + " planned lunch: "
          + (delta == 0
              ? "exactly on the " + rm(before.cap()) + " plan."
              : rm(Math.abs(delta)) + (delta > 0 ? " over " : " under ") + "the " + rm(before.cap()) + " plan.");
    }
    if (e.revision == 1 && e.plannedLunchDate().isPresent())
      return "Counted as the " + date(e.plannedLunchDate().get()) + " planned lunch.";
    if (e.revision > 1)
      for (int i = 0; i < data.revisionCount(); i++) {
        Expense old = data.row(i);
        if (old.id.equals(e.id) && old.revision == e.revision - 1)
          return "Corrected from " + rm(old.amount) + ".";
      }
    return "";
  }

  /** What is left after a save, in one sentence. */
  static String afterLine(BudgetService.Budget before, BudgetService.Budget after) {
    if (after.deficit() > 0) return "Spending has passed the allowance by " + rm(after.deficit()) + ".";
    String left = rm(after.available()) + " left for food";
    if (after.remaining() == 0) return left + ". No lunches left to plan.";
    return left
        + " · next lunch cap " + rm(after.cap())
        + (before.remaining() > 0 && before.cap() != after.cap() ? " (was " + rm(before.cap()) + ")" : "")
        + (after.remainder() == 0 ? "" : ", " + after.remainder() + " sen held")
        + ".";
  }

  /** Shown once the ledger has committed the receipt: a toast, so nothing needs to be closed. */
  static void receipt(
      Desk desk, Expense e, BudgetService.Budget before, BudgetService.Budget after, int part, int parts) {
    String line = receiptLine(desk.service.data(), e, before);
    Toast.show(
        desk,
        "Saved " + e.id + " · " + rm(e.amount) + (parts > 1 ? "  (" + part + " of " + parts + ")" : ""),
        (line.isEmpty() ? "" : line + " ") + afterLine(before, after));
  }

  // ---------------------------------------------------------------- history

  static void history(Desk desk, String id) {
    MonthData d = desk.service.data();
    int latest = d.latest(id).revision;
    Sheet s = new Sheet(id + " history", "Every saved version, newest first. Only the current one counts in your totals.");
    s.setName("history");
    for (int i = d.revisionCount() - 1; i >= 0; i--) {
      Expense e = d.row(i);
      if (!e.id.equals(id)) continue;
      Card c = new Card(e.revision == latest ? Theme.ICE : CARD, e.revision == latest ? Theme.ICE_LINE : RULE, 14, 16);
      JPanel top = new JPanel(new BorderLayout(8, 0));
      top.setOpaque(false);
      top.add(label("Version " + e.revision, 13, Font.BOLD, MUTED), BorderLayout.WEST);
      if (e.revision == latest) top.add(pill("Current", Tone.INFO), BorderLayout.EAST);
      top.setAlignmentX(Component.LEFT_ALIGNMENT);
      top.setMaximumSize(new Dimension(Integer.MAX_VALUE, top.getPreferredSize().height));
      c.put(top);
      c.gap(6);
      c.put(label(rm(e.amount), 22, HEAVY, INK));
      c.gap(2);
      c.put(body(e.description));
      c.gap(4);
      c.put(
          note(
              date(e.date) + "  ·  " + pretty(e.category.name())
                  + e.plannedLunchDate().map(x -> "  ·  planned lunch " + date(x)).orElse("")));
      s.put(c);
      s.gap(10);
    }
    Btn close = primary("Close", s::close);
    s.actions(close);
    s.showModal(desk);
  }

  static JComponent rule() {
    JComponent r =
        new JComponent() {
          @Override
          protected void paintComponent(Graphics g) {
            g.setColor(RULE);
            g.fillRect(0, 0, getWidth(), 1);
          }

          @Override
          public Dimension getPreferredSize() {
            return new Dimension(10, 1);
          }

          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 1);
          }
        };
    r.setAlignmentX(Component.LEFT_ALIGNMENT);
    r.setBorder(new EmptyBorder(0, 0, 0, 0));
    return r;
  }
}
