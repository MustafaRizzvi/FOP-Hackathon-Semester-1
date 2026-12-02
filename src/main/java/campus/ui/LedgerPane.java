package campus.ui;

import static campus.model.Money.rm;
import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.model.*;
import java.awt.*;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

final class LedgerPane extends JPanel {
  private final Desk desk;
  private final JPanel entries = card();
  private final Expense[] active;
  private int count;

  LedgerPane(Desk desk) {
    this.desk = desk;
    MonthData d = desk.service.data();
    var b = desk.service.budget();
    active = new Expense[d.revisionCount()];
    setOpaque(false);
    setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
    JPanel totals = grid(2, 10);
    totals.add(metric("Original food target", rm(b.target())));
    totals.add(metric("Food actual", rm(b.food())));
    totals.add(metric("Signed variance", signed(b.target() - b.food())));
    totals.add(metric("Monthly actual", rm(b.actual())));
    Style.add(this, totals);
    gap(this, 10);
    Style.add(
        this,
        label(
            "Allowance less actual spending   " + signed(d.plan.allowance - b.actual()),
            15,
            INK));
    gap(this, 18);
    Style.add(this, label("Choose a category total to inspect its receipts.", 14, MUTED));
    gap(this, 6);
    JPanel categories = grid(2, 8);
    for (Category c : Category.values())
      categories.add(button(pretty(c.name()) + "   " + rm(b.total(c)), false, () -> show(c)));
    Style.add(this, categories);
    gap(this, 12);
    Style.add(this, entries);
    show(null);
  }

  private void show(Category filter) {
    entries.removeAll();
    count = 0;
    MonthData d = desk.service.data();
    for (int i = d.revisionCount() - 1; i >= 0; i--) {
      Expense e = d.row(i);
      if (e == d.latest(e.id) && (filter == null || filter == e.category)) active[count++] = e;
    }
    JPanel header = panel(new BorderLayout());
    header.add(heading(filter == null ? "All receipts" : pretty(filter.name()) + " receipts"));
    header.add(
        button("All receipts · " + rm(desk.service.budget().actual()), false, () -> show(null)),
        BorderLayout.EAST);
    Style.add(entries, header);
    gap(entries, 10);
    if (count == 0) {
      Style.add(entries, note("No receipts in this selection."));
    } else {
      JTable table =
          new JTable(
              new AbstractTableModel() {
                final String[] columns = {
                  "Receipt", "Date", "Description", "Category", "Amount (RM)", "Revision"
                };

                public int getColumnCount() {
                  return columns.length;
                }

                public int getRowCount() {
                  return count;
                }

                public String getColumnName(int i) {
                  return columns[i];
                }

                public Object getValueAt(int row, int col) {
                  Expense e = active[row];
                  return switch (col) {
                    case 0 -> e.id;
                    case 1 -> e.date;
                    case 2 -> e.description;
                    case 3 -> pretty(e.category.name());
                    case 4 -> Money.digits(e.amount);
                    default -> e.revision;
                  };
                }
              });
      table.setRowHeight(32);
      table.setShowVerticalLines(false);
      table.setGridColor(RULE);
      table.setSelectionBackground(PALE);
      table.setSelectionForeground(INK);
      table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
      table.getColumnModel().getColumn(2).setPreferredWidth(180);
      table.getTableHeader().setReorderingAllowed(false);
      table.getTableHeader().setBackground(PAPER);
      table.setPreferredScrollableViewportSize(new Dimension(600, Math.min(250, 32 * count)));
      table.setRowSelectionInterval(0, 0);
      Style.add(entries, new JScrollPane(table));
      gap(entries, 10);
      Runnable correct =
          () -> {
            int i = table.getSelectedRow();
            if (i < 0) return;
            Expense e = active[i];
            boolean ok =
                new ReviewDialog(
                        desk,
                        new Draft(
                            Money.digits(e.amount), e.date.toString(), e.description, e.category),
                        e,
                        desk.service.review(e),
                        "Correct " + e.id,
                        null)
                    .open();
            if (ok) desk.showPage(3);
          };
      table.addMouseListener(
          new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent e) {
              if (e.getClickCount() == 2) correct.run();
            }
          });
      Style.add(
          entries,
          row(
              button("Correct receipt", true, correct),
              button(
                  "History",
                  false,
                  () -> {
                    int i = table.getSelectedRow();
                    if (i < 0) return;
                    String id = active[i].id;
                    StringBuilder h = new StringBuilder();
                    for (int j = 0; j < d.revisionCount(); j++) {
                      Expense e = d.row(j);
                      if (e.id.equals(id))
                        h.append("Revision ")
                            .append(e.revision)
                            .append("   ·   ")
                            .append(e.date)
                            .append("   ·   ")
                            .append(rm(e.amount))
                            .append("\n")
                            .append(e.category)
                            .append("   ·   ")
                            .append(e.description)
                            .append(e.plannedLunchDate().isPresent() ? "   ·   Planned lunch" : "")
                            .append("\n\n");
                    }
                    desk.message(id + " history", h.toString());
                  })));
    }
    entries.revalidate();
    entries.repaint();
  }

  private static String signed(long amount) {
    return (amount < 0 ? "− " : "+ ") + rm(Math.abs(amount));
  }
}
