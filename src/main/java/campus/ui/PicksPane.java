package campus.ui;

import static campus.ui.Style.*;
import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.Money;
import campus.model.ValidationException;
import campus.service.MealFinder;
import campus.service.MealFinder.Pick;
import campus.service.MealFinder.Taste;
import java.awt.*;
import javax.swing.*;
import javax.swing.table.AbstractTableModel;

final class PicksPane extends JDialog {
  interface AddItem { String add(CatalogueItem item) throws ValidationException; }
  private final Desk desk;
  private final Catalogue catalogue;
  private final AddItem addItem;
  private final Taste[] tastes = Taste.values();
  private final JCheckBox[] selected = new JCheckBox[tastes.length];
  private final JCheckBox limit = new JCheckBox();
  private final JLabel note = label("", 14, MUTED);
  private Pick[] picks = new Pick[0];
  private final PickRows rows = new PickRows();
  private final JTable table = new JTable(rows);
  private final JButton add;

  PicksPane(Desk desk, JComponent owner, Catalogue catalogue, AddItem addItem, Runnable viewCart) {
    super(SwingUtilities.getWindowAncestor(owner), "Recommended for you", Dialog.ModalityType.DOCUMENT_MODAL);
    this.desk = desk;
    this.catalogue = catalogue;
    this.addItem = addItem;
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    JPanel body = new JPanel(new BorderLayout(0, 12));
    body.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
    JPanel header = column();
    Style.add(header, heading("Recommended for you"));
    Style.add(header, label("Choose the dishes you like. Matches are sorted by menu price.", 14, MUTED));
    JPanel options = grid(4, 4);
    Taste[] likes = WeeklyPane.planner(desk).likes();
    for (int i = 0; i < tastes.length; i++) {
      selected[i] = new JCheckBox(tastes[i].toString());
      for (Taste like : likes) if (like == tastes[i]) selected[i].setSelected(true);
      selected[i].addActionListener(e -> refresh());
      options.add(selected[i]);
    }
    Style.add(header, options);
    var budget = desk.service.budget();
    limit.setText(budget.next() == null ? "No upcoming lunch cap" : "Within next lunch cap (" + Money.rm(budget.cap()) + ")");
    limit.setEnabled(budget.next() != null);
    limit.setSelected(budget.next() != null);
    limit.addActionListener(e -> refresh());
    Style.add(header, row(limit, button("Save my tastes", false, () -> {
      if (desk.attempt(this, () -> WeeklyPane.planner(desk).saveLikes(choices()), s -> null)) {
        refresh();
        note.setText("Preferences saved. " + note.getText());
      }
    })));
    Style.add(header, note);
    body.add(header, BorderLayout.NORTH);
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setRowHeight(28);
    table.setFillsViewportHeight(true);
    table.getColumnModel().getColumn(0).setPreferredWidth(260);
    table.getColumnModel().getColumn(1).setPreferredWidth(180);
    body.add(new JScrollPane(table), BorderLayout.CENTER);
    add = button("Add to cart", true, this::addPick);
    table.getSelectionModel().addListSelectionListener(e -> add.setEnabled(table.getSelectedRow() >= 0));
    body.add(row(add, button("View cart", false, () -> {
      dispose();
      viewCart.run();
    }), button("Back to menu", false, this::dispose)), BorderLayout.SOUTH);
    setContentPane(body);
    setSize(820, 540);
    setLocationRelativeTo(owner);
    refresh();
  }

  void open() { setVisible(true); }
  private Taste[] choices() {
    Taste[] values = new Taste[tastes.length];
    int count = 0;
    for (int i = 0; i < tastes.length; i++) if (selected[i].isSelected()) values[count++] = tastes[i];
    return java.util.Arrays.copyOf(values, count);
  }
  private void refresh() {
    Long ceiling = limit.isSelected() ? desk.service.budget().cap() : null;
    String tags = desk.preferences().tags();
    picks = desk.account == null
        ? MealFinder.recommend(catalogue, desk.service.data().plan, choices(), ceiling)
        : MealFinder.recommendFor(desk.account, catalogue, choices(), ceiling);
    rows.fireTableDataChanged();
    add.setEnabled(false);
    String message = !tags.equals("ANY") ? "Ondewei has no verified dietary tags for " + pretty(tags) + ". See Lunch finder for verified matches."
        : picks.length == 0 ? "No matches. Try a different taste or adjust the price limit."
        : picks.length + " matches · Restaurant hours unverified";
    note.setText(message);
  }

  private void addPick() {
    int row = table.getSelectedRow();
    if (row < 0) return;
    if (desk.attempt(this, () -> note.setText(addItem.add(picks[row].item())), s -> table))
      table.requestFocusInWindow();
  }

  private final class PickRows extends AbstractTableModel {
    private final String[] columns = {"Dish", "Outlet", "Taste match", "Price"};
    public int getColumnCount() { return columns.length; }
    public int getRowCount() { return picks.length; }
    public String getColumnName(int col) { return columns[col]; }
    public Object getValueAt(int row, int col) {
      Pick pick = picks[row];
      return switch (col) {
        case 0 -> pick.item().name();
        case 1 -> pick.outlet().name();
        case 2 -> pick.taste().toString();
        default -> pick.item().priceLabel();
      };
    }
  }
}
