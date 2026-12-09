package campus.ui;

import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.ai.StatementSummary;
import campus.model.*;
import campus.report.StatementPdfRenderer;
import campus.service.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.AbstractTableModel;

/** Screen 4: where the allowance went. Every total opens the receipts behind it. */
final class LedgerPane extends JPanel {
  private final Desk desk;
  private final Page page = new Page();
  private final Col receipts = card();
  private final Expense[] active;
  private int count;
  private Category filter;

  LedgerPane(Desk desk) {
    this.desk = desk;
    MonthData d = desk.service.data();
    BudgetService.Budget b = desk.service.budget();
    Plan p = d.plan;
    active = new Expense[d.revisionCount()];
    filter = desk.ledgerFilter;
    setOpaque(false);
    setLayout(new BorderLayout());
    page.setBorder(new EmptyBorder(8, 32, 24, 32));

    // Food target, actual food, the signed variance and the month's total.
    long variance = b.target() - b.food();
    Grid top = adaptiveGrid(4, 232, 14);
    top.add(metric("Original Food Target", rm(b.target()), "Locked when the plan was saved.", INK));
    top.add(metric("Actual Food Spending", rm(b.food()), "Latest revision of each food receipt.", INK));
    top.add(
        metric(
            "Signed Variance",
            signed(variance),
            variance > 0
                ? "Target minus food: under the target."
                : variance < 0 ? "Target minus food: over the target." : "Target minus food: exactly on target.",
            variance < 0 ? BAD : variance > 0 ? Theme.OK_FG : INK));
    top.add(metric("Total Monthly Actuals", rm(b.actual()), "Food + rent + transport + other.", INK));
    page.put(top);
    page.gap(16);

    // Plan against actual, each actual opens its receipts.
    Col sum = card();
    sum.put(title("Planned against actual"));
    sum.gap(4);
    sum.put(note("Select an actual amount to see the exact receipts that make it up."));
    sum.gap(10);
    JPanel grid = new JPanel(new GridBagLayout());
    grid.setOpaque(false);
    grid.setAlignmentX(Component.LEFT_ALIGNMENT);
    header(grid, 0);
    line(grid, 1, "Food", rm(b.target()), Category.FOOD, b.food(), b.target() - b.food(), false);
    line(grid, 2, "Rent", rm(p.rent), Category.RENT, b.rent(), p.rent - b.rent(), b.rent() == 0 && p.rent > 0);
    line(grid, 3, "Transport", rm(p.commute), Category.TRANSPORT, b.transit(), p.commute - b.transit(),
        b.transit() == 0 && p.commute > 0);
    line(grid, 4, "Other", "—", Category.OTHER, b.other(), -b.other(), false);
    line(grid, 5, "Monthly actual", rm(p.allowance) + " allowance", null, b.actual(), p.allowance - b.actual(), false);
    sum.put(grid);
    sum.gap(8);
    sum.put(
        note(
            "Monthly actual = food + rent + transport + other. An unpaid commitment reduces what"
                + " is available but counts as spending only once its payment is saved."));
    page.put(sum);
    page.gap(16);

    receipts.setName("ledger.receipts");
    page.put(receipts);
    page.gap(16);

    // Statement reports, saved as PDF.
    Col reports = card();
    reports.put(title("Download PDF"));
    reports.gap(4);
    reports.put(
        note("Statements of this month's ledger with an AI spending summary when available."));
    reports.gap(10);
    Btn monthToDate = primary("Month to date", () -> export(false));
    monthToDate.setName("ledger.pdf.partial");
    monthToDate.setToolTipText(
        "Report through " + date(desk.service.today()) + ". Available any day of the month.");
    Btn fullMonth = secondary("Completed month", () -> export(true));
    fullMonth.setName("ledger.pdf.full");
    fullMonth.setToolTipText(
        "Report the whole month, " + month(p.month) + ". Choose it once the month has ended.");
    reports.put(buttons(monthToDate, fullMonth));
    page.put(reports);

    add(scroll(page));
    show(filter);
  }

  private static void header(JPanel g, int row) {
    String[] names = {"", "Planned", "Actual", "Difference"};
    for (int i = 0; i < names.length; i++) {
      GridBagConstraints c = cell(i, row);
      JLabel l = label(names[i], 12, Font.BOLD, MUTED);
      l.setHorizontalAlignment(i == 0 ? SwingConstants.LEFT : SwingConstants.RIGHT);
      g.add(l, c);
    }
  }

  private static GridBagConstraints cell(int x, int y) {
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = x;
    c.gridy = y;
    c.insets = new Insets(3, 6, 3, 6);
    c.anchor = x == 0 ? GridBagConstraints.WEST : GridBagConstraints.EAST;
    c.weightx = x == 0 ? 1 : 0;
    c.fill = x == 0 ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
    return c;
  }

  private void line(
      JPanel g, int row, String name, String planned, Category c, long actual, long diff, boolean unpaid) {
    boolean total = c == null;
    g.add(label(name, 14, total ? Font.BOLD : Font.PLAIN, INK), cell(0, row));
    JLabel p = label(planned, 14, MUTED);
    p.setHorizontalAlignment(SwingConstants.RIGHT);
    g.add(p, cell(1, row));
    Btn open = link(rm(actual), () -> select(c));
    open.setName(c == null ? "ledger.total.all" : "ledger.total." + c.name());
    open.getAccessibleContext()
        .setAccessibleName(
            (total ? "All receipts" : pretty(c.name()) + " receipts") + ", total " + rm(actual));
    open.setToolTipText(total ? "Show all receipts" : "Show " + pretty(c.name()).toLowerCase() + " receipts");
    g.add(open, cell(2, row));
    JComponent diffCell;
    if (unpaid) diffCell = pill("Not paid yet", Tone.NEUTRAL);
    else if (c == Category.OTHER) diffCell = label(actual == 0 ? "—" : "No plan", 14, MUTED);
    else if (diff == 0) diffCell = pill("On plan", Tone.OK);
    else diffCell = pill(rm(Math.abs(diff)) + (diff > 0 ? " under" : " over"), diff > 0 ? Tone.OK : Tone.BAD);
    GridBagConstraints dc = cell(3, row);
    g.add(diffCell, dc);
  }

  private void select(Category c) {
    desk.ledgerFilter = c;
    desk.ledgerSelected = null;
    show(c);
    SwingUtilities.invokeLater(() -> receipts.scrollRectToVisible(new Rectangle(0, 0, receipts.getWidth(), Math.min(receipts.getHeight(), 300))));
  }

  /**
   * A month-to-date report cuts off at today; a completed-month report covers
   * the whole month and is clearly labeled as such.
   */
  private void export(boolean completedMonth) {
    MonthData data = desk.service.data();
    if (data == null || data.plan == null) {
      Dialogs.info(this, "Download PDF", "Save the monthly plan first; there is nothing to report.");
      return;
    }
    YearMonth month = data.plan.month;
    LocalDate cutoff =
        completedMonth ? month.atEndOfMonth() : desk.service.today();
    if (!completedMonth && cutoff.isAfter(month.atEndOfMonth())) cutoff = month.atEndOfMonth();
    MonthlyStatement report;
    try {
      report = MonthlyStatement.forLedger(desk.service, cutoff);
    } catch (IllegalArgumentException ex) {
      Dialogs.info(this, "Download PDF", ex.getMessage());
      return;
    }
    String kind = completedMonth ? "completed-month" : "month-to-date";
    JFileChooser chooser = new JFileChooser();
    chooser.setSelectedFile(
        new java.io.File("Lunch-Ledger-" + month + "-" + kind + ".pdf"));
    if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
    Path path = chooser.getSelectedFile().toPath();
    if (!path.toString().toLowerCase().endsWith(".pdf"))
      path = path.resolveSibling(path.getFileName() + ".pdf");
    if (Files.exists(path)
        && !Dialogs.confirm(
            this,
            "Save report",
            "Replace " + path.getFileName() + "?",
            "Replace",
            "Cancel")) return;
    renderPdf(report, data, path, completedMonth, month, cutoff);
  }

  private void renderPdf(
      MonthlyStatement statement, MonthData reportMonth, Path path, boolean completedMonth,
      YearMonth month, LocalDate cutoff) {
    StatementPdfRenderer renderer = new StatementPdfRenderer();
    java.util.function.Consumer<String> done =
        label ->
            Dialogs.info(
                LedgerPane.this,
                "PDF saved",
                path + "\n\n"
                    + (completedMonth
                        ? "Completed-month statement for " + month + "."
                        : "Month-to-date statement through " + cutoff + "."));
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() throws Exception {
        SpendingSummary spending = SpendingSummary.forStatement(statement, desk.service, reportMonth);
        String summary = StatementSummary.generate(desk.interpreter, statement, spending);
        renderer.render(statement, summary, spending.flags(), path);
        return null;
      }

      @Override
      protected void done() {
        try {
          get();
          done.accept("saved");
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException ex) {
          Throwable cause = ex.getCause();
          Dialogs.info(
              LedgerPane.this,
              "Could not save report",
              cause instanceof java.io.IOException io && io.getMessage() != null
                  ? io.getMessage()
                  : String.valueOf(cause));
        }
      }
    }.execute();
  }

  private void show(Category only) {
    filter = only;
    receipts.removeAll();
    count = 0;
    MonthData d = desk.service.data();
    long sum = 0;
    for (int i = d.revisionCount() - 1; i >= 0; i--) {
      Expense e = d.row(i);
      if (e == d.latest(e.id) && (only == null || only == e.category)) {
        active[count++] = e;
        sum += e.amount;
      }
    }
    receipts.put(title("Receipts"));
    receipts.gap(8);
    Btn[] chips = new Btn[5];
    Grid row = grid(5, 8);
    for (int i = 0; i < chips.length; i++) {
      final Category c = i == 0 ? null : Category.values()[i - 1];
      chips[i] = secondary(c == null ? "All" : pretty(c.name()), () -> select(c));
      chips[i].putClientProperty("pill36", Boolean.TRUE);
      chips[i].setBorder(new EmptyBorder(6, 16, 6, 16));
      chips[i].setCurrent(c == only);
      chips[i].setName("ledger.filter." + (c == null ? "ALL" : c.name()));
      row.add(chips[i]);
    }
    receipts.put(row);
    receipts.gap(10);
    receipts.put(
        note(
            (only == null ? "All receipts" : pretty(only.name()) + " receipts")
                + "  ·  "
                + count
                + (count == 1 ? " receipt" : " receipts")
                + "  ·  "
                + rm(sum)));
    receipts.gap(10);
    if (count == 0) {
      receipts.put(
          body(
              d.revisionCount() == 0
                  ? "No receipts yet. Record rent, fares and lunches in Expense chat and they appear here."
                  : "No receipts in this selection."));
      if (d.revisionCount() == 0) {
        receipts.gap(10);
        receipts.put(buttons(primary("Log expense", () -> desk.showPage(Desk.CHAT))));
      }
    } else {
      String[] cols = {"ID", "Date", "Description", "Category", "Lunch slot", "RM", "Rev"};
      JTable table =
          table(
              new AbstractTableModel() {
                public int getColumnCount() {
                  return cols.length;
                }

                public int getRowCount() {
                  return count;
                }

                public String getColumnName(int i) {
                  return cols[i];
                }

                public Object getValueAt(int row, int col) {
                  Expense e = active[row];
                  return switch (col) {
                    case 0 -> e.id;
                    case 1 -> Style.date(e.date);
                    case 2 -> e.description;
                    case 3 -> pretty(e.category.name());
                    case 4 -> e.plannedLunchDate().map(Style::date).orElse("—");
                    case 5 -> Money.digits(e.amount);
                    default -> e.revision;
                  };
                }
              });
      table.setName("ledger.table");
      table.getAccessibleContext().setAccessibleName("Receipts");
      int[] widths = {56, 100, 190, 110, 100, 80, 46};
      for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
      table.getColumnModel().getColumn(5).setCellRenderer(new Right());
      table.getColumnModel().getColumn(6).setCellRenderer(new Right());
      int pick = 0;
      for (int i = 0; i < count; i++) if (active[i].id.equals(desk.ledgerSelected)) pick = i;
      table.setRowSelectionInterval(pick, pick);
      receipts.put(tableBlock(table));
      receipts.gap(12);

      Runnable correct =
          () -> {
            int i = table.getSelectedRow();
            if (i < 0) return;
            Expense e = active[i];
            boolean ok =
                new ReviewDialog(
                        desk,
                        new Draft(Money.digits(e.amount), e.date.toString(), e.description, e.category),
                        e,
                        desk.service.review(e),
                        "Correct " + e.id,
                        null)
                    .open();
            if (ok) {
              desk.ledgerFilter = filter;
              desk.ledgerSelected = e.id;
              desk.showPage(Desk.LEDGER);
            }
          };
      Btn fix = primary("Correct receipt", correct);
      fix.setName("ledger.correct");
      Btn history =
          secondary(
              "History",
              () -> {
                int i = table.getSelectedRow();
                if (i >= 0) Dialogs.history(desk, active[i].id);
              });
      history.setName("ledger.history");
      receipts.put(buttons(fix, history));
      receipts.gap(6);
      receipts.put(note("Select a row, then Correct receipt or History. Enter also opens a correction."));
      table.addMouseListener(
          new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
              if (e.getClickCount() == 2) correct.run();
            }
          });
      table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "correct");
      table.getActionMap()
          .put(
              "correct",
              new AbstractAction() {
                public void actionPerformed(ActionEvent e) {
                  correct.run();
                }
              });
    }
    invalidateTree(page);
    page.revalidate();
    page.repaint();
  }
}
