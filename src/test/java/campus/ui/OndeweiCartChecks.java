package campus.ui;

import campus.model.MonthData;
import campus.model.Plan;
import campus.service.BudgetService;
import campus.service.MealFinder;
import campus.service.MealFinder.MealPlan;
import java.awt.Component;
import java.awt.Container;
import java.time.LocalDate;
import java.time.YearMonth;
import javax.swing.*;

public final class OndeweiCartChecks {
  public static void main(String[] args) throws Exception {
    var catalogue = MealFinder.loadOndewei();
    LocalDate lunch = LocalDate.of(2026, 12, 1);
    Plan plan = new Plan(YearMonth.from(lunch), 800, 0, Plan.Mode.BUS, 0, 35,
        "ANY", "ANY", new LocalDate[] {lunch}, 1, true);
    var budget = BudgetService.calculate(new MonthData(plan), lunch);

    SwingUtilities.invokeAndWait(() -> {
      MealPlan cart = new MealPlan();
      OndeweiPane browse = OndeweiPane.browse(catalogue, cart);
      JTable menu = find(browse, JTable.class, "ondewei.results");
      JButton addMenu = find(browse, JButton.class, "ondewei.add");
      check(!addMenu.isEnabled(), "menu add starts disabled");
      check(find(browse, JButton.class, "ondewei.viewCart").isEnabled(), "menu can view the empty cart");
      menu.setRowSelectionInterval(0, 0);
      find(browse, JTextField.class, null).setText("nasi ayam geprek");
      check(!addMenu.isEnabled(), "search clears the previous menu selection");
      select(menu, "Nasi Ayam Geprek", "Ayam Geprek KK12");
      check(addMenu.isEnabled(), "menu selection enables add");
      addMenu.doClick(0);

      OndeweiPane recommendations = OndeweiPane.recommendations(catalogue, plan, budget, cart);
      JTable picks = find(recommendations, JTable.class, "ondewei.results");
      JButton addPick = find(recommendations, JButton.class, "ondewei.add");
      check(!addPick.isEnabled(), "recommendation add starts disabled");
      check(find(recommendations, JButton.class, "ondewei.viewCart").isEnabled(),
          "recommendations can view the cart");
      picks.setRowSelectionInterval(0, 0);
      find(recommendations, JCheckBox.class, "ondewei.limit").doClick(0);
      check(!addPick.isEnabled(), "changing the recommendation filter clears selection");
      select(picks, "Nasi Ayam Penyet", "Ayam Geprek KK12");
      check(addPick.isEnabled(), "recommendation selection enables add");
      addPick.doClick(0);

      OndeweiCartPane view = new OndeweiCartPane(catalogue, cart);
      JTable items = find(view, JTable.class, "ondewei.cart.items");
      JLabel total = find(view, JLabel.class, "ondewei.cart.total");
      check(items.getRowCount() == 2
          && items.getValueAt(0, 0).equals("Nasi Ayam Geprek")
          && items.getValueAt(1, 0).equals("Nasi Ayam Penyet"), "both filtered dishes are in the shared cart");
      check(total.getText().contains("RM 13.40") && cart.totalSen() == 1340, "two-dish total");

      items.setRowSelectionInterval(0, 0);
      find(view, JSpinner.class, "ondewei.cart.quantity").setValue(2);
      find(view, JButton.class, "ondewei.cart.update").doClick(0);
      check(items.getValueAt(0, 1).equals(2) && total.getText().contains("RM 20.10"),
          "quantity change updates the total");
      items.setRowSelectionInterval(1, 1);
      find(view, JButton.class, "ondewei.cart.remove").doClick(0);
      check(items.getRowCount() == 1 && total.getText().contains("RM 13.40"),
          "removal updates the total");
    });
    System.out.println("OndeweiCartChecks passed: two filtered dishes from both screens, total RM 13.40.");
  }

  private static void select(JTable table, String dish, String outlet) {
    for (int row = 0; row < table.getRowCount(); row++) {
      if (dish.equals(table.getValueAt(row, 0)) && outlet.equals(table.getValueAt(row, 1))) {
        table.setRowSelectionInterval(row, row);
        return;
      }
    }
    throw new AssertionError("Missing dish " + dish + " at " + outlet);
  }

  private static void check(boolean passed, String description) {
    if (!passed) throw new AssertionError(description);
  }

  private static <T extends Component> T find(Component root, Class<T> type, String name) {
    if (type.isInstance(root) && (name == null || name.equals(root.getName()))) return type.cast(root);
    if (root instanceof Container container) {
      for (Component child : container.getComponents()) {
        T match = find(child, type, name);
        if (match != null) return match;
      }
    }
    return null;
  }
}
