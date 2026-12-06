package campus.ui;

import static campus.ui.Style.*;
import static campus.model.Money.rm;
import campus.model.*;
import campus.service.MonthlyStatement;
import java.awt.*;
import java.nio.file.*;
import java.time.*;
import java.util.OptionalLong;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

final class Dashboard extends JPanel {
  private final Desk desk;
  private final LocalDate today;
  private final JPanel content = column();
  private final JLabel title = heading("");
  private final JButton next;
  private MonthlyStatement report;

  Dashboard(Desk desk) {
    this.desk = desk;
    today = desk.service.today();
    setOpaque(false);
    setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
    next = button("Next", false, () -> load(report.month.plusMonths(1)));
    Style.add(this, row(button("Previous", false, () -> load(report.month.minusMonths(1))),
        title, next, button("This month", false, () -> load(YearMonth.from(today)))));
    gap(this, 12);
    Style.add(this, content);
    load(YearMonth.from(today));
  }

  private void load(YearMonth month) {
    LocalDate cutoff = today.isBefore(month.atEndOfMonth()) ? today : month.atEndOfMonth();
    if (!desk.attempt(this, () -> report = MonthlyStatement.forAccount(desk.account, month, cutoff), s -> null)) {
      if (report == null) {
        removeAll();
        Style.add(this, button("Reload statement", true, () -> desk.showPage(4)));
      }
      return;
    }
    title.setText(month(month));
    next.setEnabled(month.isBefore(YearMonth.from(today)));
    content.removeAll();
    JPanel metrics = grid(3, 10);
    JPanel paid = metric("Total spent through " + date(cutoff), rm(report.totalSen));
    paid.setBackground(PINE);
    for (Component child : paid.getComponents()) child.setForeground(WHITE);
    metrics.add(paid);
    metrics.add(metric("Food spent", rm(report.foodActualSen)));
    metrics.add(metric("Original food target", amount(report.foodTargetSen)));
    Style.add(content, metrics);
    gap(content, 10);
    if (desk.service.data() != null && month.equals(YearMonth.from(today))) {
      Style.add(content, row(button("Browse menus", true, () -> CataloguePane.show(desk)),
          button("Recommended for you", false, () -> CataloguePane.showPicks(desk)),
          button("Weekly plan", false, () -> WeeklyPane.open(desk)),
          button("Log expense", false, () -> desk.showPage(2))));
      gap(content, 10);
    }
    JPanel columns = grid(2, 12);
    JPanel chart = card();
    Style.add(chart, heading("Weekly spending"));
    gap(chart, 10);
    long peak = 1;
    for (int i = 0; i < report.weekCount(); i++) peak = Math.max(peak, report.week(i).totalSen());
    for (int i = 0; i < report.weekCount(); i++) {
      var week = report.week(i);
      JPanel line = panel(new BorderLayout(12, 0));
      line.add(label(week.start().getDayOfMonth() + " – " + week.end().getDayOfMonth()
          + " " + week.end().getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH),
          14, INK), BorderLayout.WEST);
      line.add(label(rm(week.totalSen()), 14, INK), BorderLayout.EAST);
      line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
      Style.add(chart, line);
      JProgressBar bar = new JProgressBar(0, 1000);
      bar.setValue((int) Math.round(1000.0 * week.totalSen() / peak));
      bar.setBackground(PALE);
      bar.setForeground(PINE);
      bar.setBorderPainted(false);
      bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 8));
      bar.getAccessibleContext().setAccessibleName("Week of " + week.start() + " " + rm(week.totalSen()));
      Style.add(chart, bar);
      gap(chart, 10);
    }
    if (month.equals(YearMonth.from(today)) && desk.service.data() != null) {
      var budget = desk.service.budget();
      gap(chart, 4);
      Style.add(chart, label("Food balance    " + rm(budget.balance()), 16, budget.balance() < 0 ? BAD : PINE));
      gap(chart, 5);
      Style.add(chart, label(budget.next() == null ? "No upcoming campus lunches"
          : "Next lunch   " + date(budget.next()) + "   ·   Cap " + rm(budget.cap()), 14, MUTED));
    }
    chart.add(Box.createVerticalGlue());
    columns.add(chart);
    JPanel breakdown = card();
    Style.add(breakdown, heading("Receipts by category"));
    gap(breakdown, 8);
    for (Category category : Category.values()) {
      var group = report.group(category);
      JButton open = button(pretty(category.name()) + "  (" + group.count() + ")", false, () -> receipts(group));
      open.setEnabled(group.count() > 0);
      JPanel line = panel(new BorderLayout(8, 0));
      line.add(open, BorderLayout.WEST);
      line.add(label(rm(group.totalSen), 15, INK), BorderLayout.EAST);
      Style.add(breakdown, line);
      gap(breakdown, 4);
    }
    columns.add(breakdown);
    Style.add(content, columns);
    gap(content, 10);
    JPanel insight = card();
    Style.add(insight, label("Unpaid commitments     Rent  " + amount(report.unpaidRentSen)
        + "     Transport  " + amount(report.unpaidTransportSen), 15, PINE));
    gap(insight, 8);
    JTextArea summary = note(report.summary);
    summary.setColumns(54);
    summary.setRows(3);
    Style.add(insight, summary);
    Style.add(content, insight);
    gap(content, 8);
    JButton draft = button("Save month-end email draft", false, () -> export(true));
    draft.setEnabled(cutoff.equals(month.atEndOfMonth()));
    draft.setToolTipText("Available at month end. Save an email draft with the PDF attached.");
    Style.add(content, row(button("Download receipt book", true, () -> export(false)), draft));
    revalidate();
    repaint();
  }

  private static String amount(OptionalLong sen) {
    return sen.isPresent() ? rm(sen.getAsLong()) : "No plan";
  }

  private void receipts(MonthlyStatement.Group group) {
    JTable table = new JTable(new AbstractTableModel() {
      final String[] names = {"Date", "Receipt", "Description", "Amount"};
      public int getColumnCount() { return names.length; }
      public int getRowCount() { return group.count(); }
      public String getColumnName(int col) { return names[col]; }
      public Object getValueAt(int row, int col) {
        var line = group.line(row);
        return switch (col) {
          case 0 -> line.date();
          case 1 -> line.id() + " · v" + line.revision();
          case 2 -> ReceiptBook.description(line);
          default -> rm(line.amountSen());
        };
      }
    });
    table.setRowHeight(30);
    table.getColumnModel().getColumn(2).setPreferredWidth(350);
    table.setPreferredScrollableViewportSize(new Dimension(720, Math.min(300, group.count() * 30)));
    JTextArea detail = note("");
    detail.setRows(3);
    detail.setColumns(48);
    table.getSelectionModel().addListSelectionListener(e -> {
      if (table.getSelectedRow() >= 0) detail.setText(table.getValueAt(table.getSelectedRow(), 2).toString());
    });
    table.setRowSelectionInterval(0, 0);
    JPanel list = column();
    Style.add(list, new JScrollPane(table));
    gap(list, 8);
    Style.add(list, detail);
    JOptionPane.showMessageDialog(this, list, pretty(group.category.name()) + " · " + month(report.month)
        + " · " + rm(group.totalSen), JOptionPane.PLAIN_MESSAGE);
  }

  private void export(boolean draft) {
    JFileChooser chooser = new JFileChooser();
    String ext = draft ? ".eml" : ".pdf";
    chooser.setSelectedFile(new java.io.File("Lunch-Ledger-" + report.month + ext));
    if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION || !desk.account.isActive()) return;
    Path path = chooser.getSelectedFile().toPath();
    if (!path.toString().toLowerCase().endsWith(ext)) path = path.resolveSibling(path.getFileName() + ext);
    if (Files.exists(path) && JOptionPane.showConfirmDialog(this, "Replace " + path.getFileName() + "?",
        "Save report", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
    try {
      ReceiptBook.save(path, report, desk.account.profile().name(), draft);
      desk.message(draft ? "Email draft saved" : "Receipt book saved", path.toString()
          + (draft ? "\nOpen in a mail app, review the attachment and choose a recipient." : ""));
    } catch (java.io.IOException ex) {
      desk.message("Could not save report", ex.getMessage());
    }
  }
}
