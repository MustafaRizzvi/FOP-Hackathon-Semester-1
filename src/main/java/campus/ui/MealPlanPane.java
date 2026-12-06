package campus.ui;

import static campus.ui.Style.*;

import campus.model.Money;
import campus.model.ValidationException;
import campus.service.MealFinder.MealPlan;
import campus.service.WeeklyMeals.Meal;
import java.awt.*;
import java.text.ParseException;
import java.time.LocalDate;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

final class MealPlanPane extends JPanel {
  private final MealPlan plan;
  private final String outlet;
  private final Runnable onChange;
  private final JLabel subtitle = label("", 15, INK);
  private final JLabel total = label("", 19, PINE);
  private final JLabel error = label("", 13, BAD);
  private final JSpinner quantity = quantityPicker();
  private final JTable table;

  static void show(JComponent owner, MealPlan plan, String outlet, Runnable onChange, Desk desk) {
    JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner),
        "Estimated receipt", Dialog.ModalityType.DOCUMENT_MODAL);
    dialog.setContentPane(new MealPlanPane(plan, outlet, onChange, desk));
    dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    dialog.setSize(730, 500);
    dialog.setLocationRelativeTo(owner);
    dialog.setVisible(true);
  }

  private MealPlanPane(MealPlan plan, String outlet, Runnable onChange, Desk desk) {
    this.plan = plan;
    this.outlet = outlet;
    this.onChange = onChange;
    setLayout(new BorderLayout(0, 12));
    setBorder(new EmptyBorder(18, 20, 18, 20));
    JPanel header = column();
    Style.add(header, heading("Estimated receipt"));
    Style.add(header, subtitle);
    add(header, BorderLayout.NORTH);

    table = new JTable(new ReceiptRows());
    var renderer = new DefaultTableCellRenderer();
    renderer.putClientProperty("html.disable", Boolean.TRUE);
    table.setDefaultRenderer(Object.class, renderer);
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setRowHeight(27);
    table.setFillsViewportHeight(true);
    table.getColumnModel().getColumn(0).setPreferredWidth(290);
    add(new JScrollPane(table), BorderLayout.CENTER);

    JButton update = button("Update quantity", false, this::update);
    JButton remove = button("Remove selected", false, this::remove);
    update.setEnabled(false);
    remove.setEnabled(false);
    table.getSelectionModel().addListSelectionListener(e -> {
      if (e.getValueIsAdjusting()) return;
      int selected = table.getSelectedRow();
      boolean hasSelection = selected >= 0;
      update.setEnabled(hasSelection);
      remove.setEnabled(hasSelection);
      if (hasSelection) quantity.setValue(plan.line(selected).quantity());
    });
    JLabel qtyLabel = label("Quantity", 13, INK);
    qtyLabel.setLabelFor(quantity);
    JPanel footer = column();
    Style.add(footer, row(qtyLabel, quantity, update, remove));
    Style.add(footer, error);
    Style.add(footer, total);
    Style.add(footer, label("Menu price estimate. Delivery and platform fees are excluded.", 13, MUTED));
    if (desk != null) {
      LocalDate today = desk.service.today();
      JComboBox<LocalDate> day = new JComboBox<>();
      for (LocalDate d = today; !d.isAfter(desk.service.data().plan.month.atEndOfMonth()); d = d.plusDays(1)) {
        day.addItem(d);
      }
      JButton save = button("Save receipt to Expense chat", true, () -> {
        LocalDate selected = (LocalDate) day.getSelectedItem();
        Meal[] saved = new Meal[1];
        if (!desk.attempt(this, () -> saved[0] = WeeklyPane.planner(desk).schedule(selected, outlet, plan), s -> day)) return;
        while (plan.count() > 0) plan.remove(plan.count() - 1);
        onChange.run();
        Window receipt = SwingUtilities.getWindowAncestor(this);
        Window catalogue = receipt.getOwner();
        receipt.dispose();
        catalogue.setVisible(false);
        WeeklyPane.open(desk, saved[0]);
      });
      Style.add(footer, row(field("Meal date", day), save));
    }
    add(footer, BorderLayout.SOUTH);
    refreshLabels();
  }

  static JSpinner quantityPicker() {
    return new JSpinner(new SpinnerNumberModel(1, 1, MealPlan.MAX_QUANTITY, 1));
  }

  static int quantity(JSpinner input) throws ValidationException {
    try {
      input.commitEdit();
      return (Integer) input.getValue();
    } catch (ParseException e) {
      throw new ValidationException("Quantity", "Choose 1 to " + MealPlan.MAX_QUANTITY + " per item.");
    }
  }

  private void update() {
    int row = table.getSelectedRow();
    if (row < 0) return;
    try {
      plan.setQuantity(row, quantity(quantity));
      ((AbstractTableModel) table.getModel()).fireTableRowsUpdated(row, row);
      changed();
    } catch (ValidationException e) {
      error.setText(e.getMessage());
    }
  }

  private void remove() {
    int row = table.getSelectedRow();
    if (row < 0) return;
    table.clearSelection();
    plan.remove(row);
    ((AbstractTableModel) table.getModel()).fireTableRowsDeleted(row, row);
    changed();
  }

  private void changed() {
    error.setText("");
    refreshLabels();
    onChange.run();
  }

  private void refreshLabels() {
    subtitle.setText(plan.count() == 0 ? "Select items from the catalogue to start a plan." : outlet);
    total.setText("Estimated total  " + Money.rm(plan.totalSen()));
  }

  private final class ReceiptRows extends AbstractTableModel {
    private static final String[] COLUMNS = {"Item", "Qty", "Unit price", "Subtotal"};

    @Override public int getRowCount() { return plan.count(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int col) { return COLUMNS[col]; }

    @Override public Object getValueAt(int row, int col) {
      var line = plan.line(row);
      return switch (col) {
        case 0 -> line.item().name();
        case 1 -> line.quantity();
        case 2 -> line.item().priceLabel();
        case 3 -> Money.rm(line.subtotalSen());
        default -> throw new IndexOutOfBoundsException(col);
      };
    }
  }
}
