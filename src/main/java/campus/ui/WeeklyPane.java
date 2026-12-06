package campus.ui;

import static campus.ui.Style.*;
import campus.model.Money;
import campus.service.BudgetService;
import campus.service.WeeklyMeals;
import campus.service.WeeklyMeals.Meal;
import java.awt.*;
import java.beans.PropertyChangeListener;
import java.time.*;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

final class WeeklyPane extends JPanel {
  private static final String WEEK = "planner.week";
  private static final String FOCUS = "planner.selectedMeal";
  private final Desk desk;
  private final WeeklyMeals planner;
  private LocalDate start;
  private final JLabel range = heading("");
  private final JPanel metrics = grid(3, 8);
  private Meal[] meals = new Meal[0];
  private String[] statuses = new String[0];
  private final AbstractTableModel rows = new AbstractTableModel() {
    private final String[] columns = {"Day", "Outlet", "Estimate", "Receipt"};
    public int getRowCount() { return meals.length; }
    public int getColumnCount() { return columns.length; }
    public String getColumnName(int column) { return columns[column]; }
    public Object getValueAt(int row, int col) {
      Meal meal = meals[row];
      return switch (col) {
        case 0 -> date(meal.day());
        case 1 -> meal.outlet();
        case 2 -> Money.rm(meal.estimate());
        default -> statuses[row];
      };
    }
  };
  private final JTable table = new JTable(rows);
  private final JTextArea details = note("");
  private final JCheckBox slot = new JCheckBox("Use this date’s planned lunch");
  private final JButton eaten, cancel, previous, next;
  private LocalDate displayedDay;
  private final Timer dayChange;
  private final PropertyChangeListener updates = e -> {
    if (WEEK.equals(e.getPropertyName())) start = (LocalDate) e.getNewValue();
    refresh();
  };

  static WeeklyMeals planner(Desk desk) {
    return (WeeklyMeals) desk.getRootPane().getClientProperty(WeeklyMeals.class);
  }
  static void open(Desk desk) { open(desk, desk.service.today()); }
  static void open(Desk desk, Meal meal) {
    desk.getRootPane().putClientProperty(FOCUS, meal.key());
    open(desk, meal.day());
  }
  static void open(Desk desk, LocalDate day) {
    desk.getRootPane().putClientProperty(WEEK, WeeklyMeals.monday(day));
    desk.showPage(2);
    desk.toFront();
  }

  WeeklyPane(Desk desk) {
    this.desk = desk;
    dayChange = new Timer(1000, e -> {
      if (!desk.service.today().equals(displayedDay)) refresh();
    });
    planner = planner(desk);
    start = desk.getRootPane().getClientProperty(WEEK) instanceof LocalDate d ? d : WeeklyMeals.monday(desk.service.today());
    setLayout(new BorderLayout(0, 8));
    setBackground(WHITE);
    setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(RULE),
        BorderFactory.createEmptyBorder(12, 14, 12, 14)));
    JPanel header = column();
    Style.add(header, heading("Weekly meal plan"));
    previous = button("‹", false, () -> move(-1));
    previous.getAccessibleContext().setAccessibleName("Previous week");
    next = button("›", false, () -> move(1));
    next.getAccessibleContext().setAccessibleName("Next week");
    Style.add(header, row(previous, range, next, button("This week", false, () -> open(desk)),
        button("Choose food", false, () -> CataloguePane.show(desk))));
    Style.add(header, metrics);
    add(header, BorderLayout.NORTH);
    table.setRowHeight(29);
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.getColumnModel().getColumn(1).setPreferredWidth(185);
    table.setPreferredScrollableViewportSize(new Dimension(570, 96));
    table.setFillsViewportHeight(true);
    add(new JScrollPane(table), BorderLayout.CENTER);
    JPanel foot = column();
    details.setRows(4);
    var scroll = new JScrollPane(details);
    scroll.setBorder(null);
    Style.add(foot, scroll);
    eaten = button("Mark as eaten", true, this::confirm);
    cancel = button("Remove plan", false, this::remove);
    slot.setOpaque(false);
    Style.add(foot, row(eaten, slot, cancel));
    add(foot, BorderLayout.SOUTH);
    table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) selection(); });
    refresh();
  }

  @Override public void addNotify() {
    super.addNotify();
    desk.getRootPane().addPropertyChangeListener(WEEK, updates);
    refresh();
    dayChange.start();
  }
  @Override public void removeNotify() {
    dayChange.stop();
    desk.getRootPane().removePropertyChangeListener(WEEK, updates);
    super.removeNotify();
  }

  private void move(int weeks) {
    desk.getRootPane().putClientProperty(WEEK, start.plusWeeks(weeks));
  }
  void refresh() {
    displayedDay = desk.service.today();
    var month = desk.service.data().plan.month;
    LocalDate first = start.isBefore(month.atDay(1)) ? month.atDay(1) : start;
    LocalDate last = start.plusDays(6).isAfter(month.atEndOfMonth()) ? month.atEndOfMonth() : start.plusDays(6);
    range.setText(date(first) + " – " + date(last));
    previous.setEnabled(start.isAfter(month.atDay(1)));
    next.setEnabled(start.plusWeeks(1).isBefore(month.atEndOfMonth().plusDays(1)));
    var week = planner.week(start);
    metrics.removeAll();
    metrics.add(metric("Meal estimates", Money.rm(week.estimate())));
    metrics.add(metric("Still planned", Money.rm(week.awaiting())));
    metrics.add(metric("Food spent this week", Money.rm(week.foodSpent())));
    String key = selected() == null ? "" : selected().key();
    if (desk.getRootPane().getClientProperty(FOCUS) instanceof String focus) {
      key = focus;
      desk.getRootPane().putClientProperty(FOCUS, null);
    }
    table.clearSelection();
    meals = week.meals();
    statuses = new String[meals.length];
    int preferred = -1;
    for (int i = 0; i < meals.length; i++) {
      Meal m = meals[i];
      var receipt = planner.receipt(m);
      statuses[i] = receipt != null ? "Saved · " + receipt.id : m.freeEaten() ? "Eaten · free" : "Pending";
      if (m.key().equals(key)) preferred = i;
    }
    rows.fireTableDataChanged();
    if (meals.length > 0) table.setRowSelectionInterval(Math.max(0, preferred), Math.max(0, preferred));
    selection();
    revalidate();
    repaint();
  }

  private Meal selected() {
    int i = table.getSelectedRow();
    return i >= 0 && i < meals.length ? meals[i] : null;
  }
  private void selection() {
    Meal m = selected();
    var receipt = m == null ? null : planner.receipt(m);
    boolean pending = m != null && !m.freeEaten() && receipt == null;
    boolean due = pending && !m.day().isAfter(desk.service.today());
    eaten.setEnabled(due);
    cancel.setEnabled(pending);
    slot.setEnabled(due && m.estimate() > 0 && BudgetService.vacant(desk.service.data(), m.day(), null));
    slot.setSelected(false);
    String balance = "Food balance  " + Money.rm(desk.service.budget().balance());
    String message = m == null ? "No meals planned. Choose food from the catalogue." : m.items();
    if (m != null && pending) message += m.day().isAfter(desk.service.today())
        ? "\nAvailable on " + date(m.day()) + ". Today is " + date(desk.service.today()) + "."
        : "\nMark as eaten to record this expense.";
    if (receipt != null) message += "\nReceipt " + receipt.id + " · " + receipt.category + " · " + Money.rm(receipt.amount);
    details.setText(balance + "\n" + message);
    details.setCaretPosition(0);
  }

  private void confirm() {
    Meal m = selected();
    if (m == null) return;
    eaten.setEnabled(false);
    desk.attempt(this, () -> planner.eaten(m.key(), slot.isSelected()), s -> eaten);
    refresh();
  }
  private void remove() {
    Meal m = selected();
    if (m != null && JOptionPane.showConfirmDialog(this, "Remove the planned meal at " + m.outlet() + "?",
        "Remove meal", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
      desk.attempt(this, () -> planner.cancel(m.key()), s -> cancel);
      refresh();
    }
  }
}
