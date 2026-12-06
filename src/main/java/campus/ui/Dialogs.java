package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.AbstractTableModel;

/** Modal dialogs: budget details, receipt, revision history and the retry prompt. */
final class Dialogs {
  private Dialogs() {}

  private static JDialog make(Component parent, String title) {
    Window w = parent instanceof Window win ? win : SwingUtilities.getWindowAncestor(parent);
    JDialog d = new JDialog(w, title, Dialog.ModalityType.APPLICATION_MODAL);
    d.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    d.getContentPane().setBackground(BG);
    d.getRootPane()
        .registerKeyboardAction(
            e -> d.dispose(),
            KeyStroke.getKeyStroke("ESCAPE"),
            JComponent.WHEN_IN_FOCUSED_WINDOW);
    return d;
  }

  private static JPanel footer(Component... items) {
    JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
    south.setBackground(CARD);
    south.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
    for (Component c : items) south.add(c);
    return south;
  }

  /** Sizes a dialog to its content, capped to the parent window. */
  private static void fit(JDialog d, Page page, Component parent, int width) {
    int max = Math.max(360, (parent == null ? 700 : parent.getHeight()) - 60);
    d.setSize(width, max);
    for (int i = 0; i < 3; i++) {
      invalidateTree(d.getContentPane());
      d.getContentPane().validate();
    }
    int h = page.getPreferredSize().height + 80 + 30;
    d.setSize(width, Math.min(h, max));
    invalidateTree(d.getContentPane());
    d.getContentPane().validate();
    d.setLocationRelativeTo(parent);
  }

  private static JDialog show(
      Component parent, String title, JComponent content, int width, String primaryText, Component... extra) {
    JDialog d = make(parent, title);
    Page page = new Page();
    page.setBorder(new EmptyBorder(20, 24, 14, 24));
    page.put(content);
    d.setLayout(new BorderLayout());
    d.add(scroll(page));
    Component[] items = new Component[extra.length + 1];
    System.arraycopy(extra, 0, items, 0, extra.length);
    Btn done = primary(primaryText == null ? "Close" : primaryText, d::dispose);
    items[extra.length] = done;
    d.add(footer(items), BorderLayout.SOUTH);
    d.getRootPane().setDefaultButton(done);
    fit(d, page, parent, width);
    d.setVisible(true);
    return d;
  }

  // ---------------------------------------------------------------- confirm

  static boolean confirm(Component parent, String title, String message, String yes, String no) {
    return confirm(parent, title, message, yes, no, true);
  }

  /** For actions that cannot be undone: Enter chooses the safe button, not the destructive one. */
  static boolean confirmDestructive(Component parent, String title, String message, String yes, String no) {
    return confirm(parent, title, message, yes, no, false);
  }

  private static boolean confirm(Component parent, String title, String message, String yes, String no, boolean yesDefault) {
    JDialog d = make(parent, title);
    boolean[] result = new boolean[1];
    Col body = new Col();
    body.setBorder(new EmptyBorder(22, 24, 12, 24));
    body.put(label(title, 18, Font.BOLD, INK));
    body.gap(10);
    body.put(new Wrap(message, 14, Font.PLAIN, INK));
    Btn no2 = secondary(no, d::dispose);
    Btn yes2 =
        primary(
            yes,
            () -> {
              result[0] = true;
              d.dispose();
            });
    d.setLayout(new BorderLayout());
    d.add(body);
    d.add(footer(no2, yes2), BorderLayout.SOUTH);
    d.getRootPane().setDefaultButton(yesDefault ? yes2 : no2);
    d.setSize(470, 240);
    for (int i = 0; i < 3; i++) {
      invalidateTree(d.getContentPane());
      d.getContentPane().validate();
    }
    d.setSize(470, body.getPreferredSize().height + 80 + 30);
    invalidateTree(d.getContentPane());
    d.getContentPane().validate();
    d.setLocationRelativeTo(parent);
    d.setVisible(true);
    return result[0];
  }

  /** A short read-only message with a Close button. */
  static void info(Component parent, String title, String message) {
    Col c = new Col();
    c.put(label(title, 20, Font.BOLD, INK));
    c.gap(10);
    c.put(new Wrap(message, 14, Font.PLAIN, INK));
    show(parent, title, c, 420, "Close");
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
      g.insets = new Insets(3, 0, 3, 0);
      g.anchor = GridBagConstraints.NORTHWEST;
      g.gridx = 0;
      g.weightx = 1;
      g.fill = GridBagConstraints.HORIZONTAL;
      JLabel n = label(name, 14, MUTED);
      add(n, g);
      g.gridx = 1;
      g.weightx = 0;
      g.fill = GridBagConstraints.NONE;
      g.anchor = GridBagConstraints.NORTHEAST;
      JLabel v = label(value, 14, strong ? Font.BOLD : Font.PLAIN, color);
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

  private static JComponent rule() {
    JSeparator s = new JSeparator();
    s.setForeground(RULE);
    s.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
    s.setAlignmentX(Component.LEFT_ALIGNMENT);
    return s;
  }

  // ---------------------------------------------------------------- receipt

  /** Shown only after the ledger has committed the receipt. */
  static void receipt(
      Desk desk,
      Expense e,
      BudgetService.Budget before,
      BudgetService.Budget after,
      int part,
      int parts) {
    MonthData data = desk.service.data();
    Col c = new Col();
    c.put(
        caption(
            "RECEIPT " + e.id + "  ·  REVISION " + e.revision
                + (parts > 1 ? "  ·  " + part + " OF " + parts : "")));
    c.gap(6);
    c.put(label(rm(e.amount), 32, Font.BOLD, INK));
    c.gap(2);
    c.put(body(e.description));
    c.gap(2);
    c.put(note(date(e.date) + "  ·  " + pretty(e.category.name())));
    String line = "";
    if (e.revision == 1
        && e.plannedLunchDate().isPresent()
        && before.next() != null
        && e.date.equals(before.next())) {
      long delta = e.amount - before.cap();
      line =
          "Counted as the " + date(e.date) + " planned lunch: "
              + (delta == 0
                  ? "exactly on the " + rm(before.cap()) + " plan."
                  : rm(Math.abs(delta))
                      + (delta > 0 ? " over " : " under ")
                      + "the " + rm(before.cap()) + " plan.");
    } else if (e.revision == 1 && e.plannedLunchDate().isPresent())
      line = "Counted as the " + date(e.plannedLunchDate().get()) + " planned lunch.";
    else if (e.revision > 1) {
      for (int i = 0; i < data.revisionCount(); i++) {
        Expense old = data.row(i);
        if (old.id.equals(e.id) && old.revision == e.revision - 1)
          line = "Corrected from " + rm(old.amount) + " (revision " + old.revision + ").";
      }
    }
    if (!line.isEmpty()) {
      c.gap(10);
      c.put(new Wrap(line, 14, Font.BOLD, line.contains(" over ") ? BAD : Theme.OK_FG));
    }
    c.gap(16);
    Grid g = grid(2, 10);
    g.add(
        after.deficit() > 0
            ? metric("Deficit", rm(after.deficit()), "Spending has passed the allowance.", BAD)
            : metric(
                "Remaining for food",
                rm(after.available()),
                after.remaining() + " lunch" + (after.remaining() == 1 ? "" : "es") + " left",
                INK));
    g.add(
        after.remaining() == 0
            ? metric("Next lunch cap", "None", "No lunches planned.", INK)
            : metric(
                "Next lunch cap",
                rm(after.cap()),
                (before.remaining() > 0 && before.cap() != after.cap()
                        ? "Was " + rm(before.cap()) + ".  "
                        : "")
                    + date(after.next())
                    + (after.remainder() == 0
                        ? ""
                        : ".  " + after.remainder() + " sen held."),
                ACCENT));
    c.put(g);
    MealFinder.Result found = MealFinder.find(data, after, desk.departure);
    String menu = found.explanation();
    if (found.open().length > 0) {
      MealItem m = found.open()[0];
      menu =
          m.name() + " costs " + rm(m.price()) + ", " + rm(after.cap() - m.price()) + " under your cap.";
    }
    if (!menu.isEmpty() && after.remaining() > 0) {
      c.gap(14);
      c.put(note("Next meal: " + menu));
    }
    show(desk, "Receipt " + e.id, c, 500, "Done");
  }

  // ---------------------------------------------------------------- history

  static void history(Desk desk, String id) {
    MonthData d = desk.service.data();
    int n = 0;
    for (int i = 0; i < d.revisionCount(); i++) if (d.row(i).id.equals(id)) n++;
    Expense[] rows = new Expense[n];
    n = 0;
    for (int i = 0; i < d.revisionCount(); i++) if (d.row(i).id.equals(id)) rows[n++] = d.row(i);
    final int count = n;
    final int latest = d.latest(id).revision;
    String[] cols = {"Rev", "Date", "Amount", "Category", "Description", "Lunch slot"};
    JTable t =
        table(
            new AbstractTableModel() {
              public int getRowCount() {
                return count;
              }

              public int getColumnCount() {
                return cols.length;
              }

              public String getColumnName(int c) {
                return cols[c];
              }

              public Object getValueAt(int r, int c) {
                Expense e = rows[count - 1 - r];
                return switch (c) {
                  case 0 -> e.revision + (e.revision == latest ? " (current)" : "");
                  case 1 -> date(e.date);
                  case 2 -> Money.digits(e.amount);
                  case 3 -> pretty(e.category.name());
                  case 4 -> e.description;
                  default -> e.plannedLunchDate().map(Style::date).orElse("—");
                };
              }
            });
    t.getColumnModel().getColumn(2).setCellRenderer(new Right());
    t.getColumnModel().getColumn(0).setPreferredWidth(90);
    t.getColumnModel().getColumn(4).setPreferredWidth(170);
    Col c = new Col();
    c.put(label(id + " history", 20, Font.BOLD, INK));
    c.gap(4);
    c.put(note("Every saved revision, newest first. The current revision is the one counted in totals."));
    c.gap(14);
    c.put(tableBlock(t));
    show(desk, id + " history", c, 640, null);
  }
}
