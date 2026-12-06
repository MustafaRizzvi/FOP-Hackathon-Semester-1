package campus.ui;

import static campus.ui.Style.*;

import campus.model.MealItem;
import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.MealItem.CatalogueOutlet;
import campus.model.Money;
import campus.model.ValidationException;
import campus.service.MealFinder;
import campus.service.MealFinder.CatalogueFilter;
import campus.service.MealFinder.CatalogueGroup;
import campus.service.MealFinder.MealPlan;
import java.awt.*;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

final class CataloguePane extends JPanel {
  private static final String WINDOW_KEY = "ondewei.catalogue";
  private static final String ALL = "Any";
  private final Catalogue catalogue;
  private final Desk desk;
  private final JTextField search = new JTextField(23);
  private final JTextField maxPrice = new JTextField(8);
  private final JComboBox<String> location;
  private final JComboBox<String> type;
  private final JComboBox<String> category;
  private final JList<CatalogueGroup> outlets = new JList<>();
  private final JLabel count = label("", 14, MUTED);
  private final JLabel outletName = heading("");
  private final JLabel outletInfo = label("", 13, MUTED);
  private final MenuRows menu = new MenuRows();
  private final MealPlan plan = new MealPlan();
  private final JLabel planTotal = label("", 15, INK);

  static void show(Desk desk) {
    if (desk.getRootPane().getClientProperty(WINDOW_KEY) instanceof JDialog existing) {
      existing.setVisible(true);
      existing.toFront();
      return;
    }
    try (InputStream outlets = CataloguePane.class.getResourceAsStream("/ondewei/outlets.csv");
        InputStream items = CataloguePane.class.getResourceAsStream("/ondewei/menu.csv")) {
      if (outlets == null || items == null) throw new IOException("The Ondewei dataset is missing.");
      var catalogue = MealItem.readCatalogue(outlets, items);
      JDialog window = new JDialog(desk, "Ondewei menu", Dialog.ModalityType.MODELESS);
      window.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
      window.setContentPane(new CataloguePane(catalogue, desk));
      window.setMinimumSize(new Dimension(850, 500));
      window.setSize(1100, 690);
      window.setLocationRelativeTo(desk);
      desk.getRootPane().putClientProperty(WINDOW_KEY, window);
      window.setVisible(true);
    } catch (IOException e) {
      desk.message("Catalogue unavailable", e.getMessage());
    }
  }

  CataloguePane(Catalogue catalogue) {
    this(catalogue, null);
  }

  static void showPicks(Desk desk) {
    show(desk);
    if (desk.getRootPane().getClientProperty(WINDOW_KEY) instanceof JDialog dialog)
      ((CataloguePane) dialog.getContentPane()).picks();
  }

  private void picks() {
    new PicksPane(desk, this, catalogue, item -> {
      plan.add(item, 1);
      refreshPlanTotal();
      return "Added " + item.name() + " · Cart total " + Money.rm(plan.totalSen());
    }, this::viewCart).open();
  }

  private void viewCart() {
    MealPlanPane.show(this, plan, planOutletName(), this::refreshPlanTotal, desk);
  }

  private CataloguePane(Catalogue catalogue, Desk desk) {
    this.catalogue = catalogue;
    this.desk = desk;
    this.location = new JComboBox<>(locations());
    this.type = new JComboBox<>(itemChoices(true));
    this.type.setRenderer(new DefaultListCellRenderer() {
      @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
          boolean selected, boolean focused) {
        return super.getListCellRendererComponent(list, typeLabel((String) value), index, selected, focused);
      }
    });
    this.category = new JComboBox<>(itemChoices(false));
    this.location.setPrototypeDisplayValue("Faculty or residential college");
    this.category.setPrototypeDisplayValue("Menu category (all available)");
    setLayout(new BorderLayout(0, 14));
    setBackground(PAPER);
    setBorder(new EmptyBorder(20, 22, 20, 22));
    JPanel controls = column();
    JPanel titleBar = row(heading("Browse Ondewei menus"));
    if (desk != null) titleBar.add(button("Recommended for you", false, this::picks));
    Style.add(controls, titleBar);
    Style.add(controls, label("Menu prices exclude delivery and platform fees.", 13, MUTED));
    gap(controls, 10);
    Style.add(controls, row(labeled("Search dish or outlet", search), labeled("Location", location)));
    Style.add(controls, row(labeled("Item type", type), labeled("Menu category", category),
        labeled("Max price (RM)", maxPrice), button("Apply filters", true, this::apply),
        button("Reset", false, this::reset)));
    gap(controls, 6);
    Style.add(controls, count);
    add(controls, BorderLayout.NORTH);

    outlets.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    outlets.setCellRenderer(new DefaultListCellRenderer() {
      @Override
      public Component getListCellRendererComponent(JList<?> list, Object value, int index,
          boolean selected, boolean focused) {
        JLabel cell = (JLabel) super.getListCellRendererComponent(list, "", index, selected, focused);
        if (value instanceof CatalogueGroup group) {
          cell.putClientProperty("html.disable", Boolean.TRUE);
          cell.setText(group.outlet().name() + " (" + group.itemCount() + ")");
        }
        cell.setBorder(new EmptyBorder(8, 10, 8, 10));
        return cell;
      }
    });
    outlets.getAccessibleContext().setAccessibleName("Outlets");
    outlets.addListSelectionListener(e -> {
      if (!e.getValueIsAdjusting()) showOutlet();
    });
    JTable items = new JTable(menu);
    items.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    var cells = new DefaultTableCellRenderer();
    cells.putClientProperty("html.disable", Boolean.TRUE);
    items.setDefaultRenderer(Object.class, cells);
    items.setRowHeight(27);
    items.setFillsViewportHeight(true);
    items.getColumnModel().getColumn(0).setPreferredWidth(320);
    items.getColumnModel().getColumn(1).setPreferredWidth(105);
    items.getColumnModel().getColumn(2).setPreferredWidth(150);
    items.getColumnModel().getColumn(3).setPreferredWidth(95);
    items.getAccessibleContext().setAccessibleName("Selected outlet menu");
    JPanel details = new JPanel(new BorderLayout(0, 8));
    details.setOpaque(false);
    JPanel title = column();
    Style.add(title, outletName);
    Style.add(title, outletInfo);
    details.add(title, BorderLayout.NORTH);
    details.add(new JScrollPane(items), BorderLayout.CENTER);
    JSpinner quantity = MealPlanPane.quantityPicker();
    JButton addToPlan = button("Add selected to plan", true, () -> addSelection(items, quantity));
    addToPlan.setEnabled(false);
    items.getSelectionModel().addListSelectionListener(
        e -> addToPlan.setEnabled(items.getSelectedRow() >= 0));
    details.add(row(labeled("Quantity", quantity), addToPlan), BorderLayout.SOUTH);
    JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(outlets), details);
    split.setDividerLocation(295);
    split.setResizeWeight(0.28);
    split.setBorder(null);
    add(split, BorderLayout.CENTER);
    JButton viewPlan = button("View meal plan", false, this::viewCart);
    add(row(planTotal, viewPlan), BorderLayout.SOUTH);
    refreshPlanTotal();

    search.addActionListener(e -> apply());
    maxPrice.addActionListener(e -> apply());
    apply();
  }

  private void addSelection(JTable items, JSpinner quantity) {
    int row = items.getSelectedRow();
    if (row < 0) return;
    try {
      plan.add(menu.itemAt(items.convertRowIndexToModel(row)), MealPlanPane.quantity(quantity));
      refreshPlanTotal();
    } catch (ValidationException e) {
      JOptionPane.showMessageDialog(this, e.getMessage(), "Meal plan", JOptionPane.WARNING_MESSAGE);
    }
  }

  private String planOutletName() {
    if (plan.count() == 0) return "";
    String id = plan.line(0).item().outletId();
    for (int i = 0; i < catalogue.outletCount(); i++) {
      CatalogueOutlet outlet = catalogue.outlets()[i];
      if (outlet.id().equals(id)) return outlet.name();
    }
    return "";
  }

  private void refreshPlanTotal() {
    String place = plan.count() == 0 ? "" : " · " + planOutletName();
    planTotal.setText("Meal plan: " + Money.rm(plan.totalSen()) + place);
  }

  private JPanel labeled(String name, JComponent entry) {
    JPanel field = column();
    JLabel caption = label(name, 13, INK);
    caption.setLabelFor(entry);
    Style.add(field, caption);
    Style.add(field, entry);
    return field;
  }

  private void reset() {
    search.setText("");
    maxPrice.setText("");
    location.setSelectedIndex(0);
    type.setSelectedIndex(0);
    category.setSelectedIndex(0);
    apply();
  }

  private static String selected(JComboBox<String> field) {
    return field.getSelectedIndex() == 0 ? null : (String) field.getSelectedItem();
  }

  private void apply() {
    Long ceiling = null;
    if (!maxPrice.getText().isBlank()) {
      try {
        ceiling = Money.parse(maxPrice.getText(), "Max price");
      } catch (ValidationException e) {
        mark(maxPrice);
        count.setForeground(BAD);
        count.setText(e.getMessage());
        maxPrice.requestFocusInWindow();
        return;
      }
    }
    count.setForeground(MUTED);
    CatalogueGroup previous = outlets.getSelectedValue();
    var result = MealFinder.browse(catalogue, new CatalogueFilter(search.getText(), null,
        selected(location), selected(type), selected(category), ceiling));
    outlets.setListData(Arrays.copyOf(result.groups(), result.groupCount()));
    count.setText(result.itemCount() + " items · " + result.groupCount() + " outlets");
    int index = 0;
    if (previous != null) {
      for (int i = 0; i < result.groupCount(); i++) {
        if (result.groups()[i].outlet().id().equals(previous.outlet().id())) index = i;
      }
    }
    if (result.groupCount() > 0) {
      outlets.setSelectedIndex(index);
      outlets.ensureIndexIsVisible(index);
    }
    showOutlet();
  }

  private void showOutlet() {
    CatalogueGroup group = outlets.getSelectedValue();
    menu.setGroup(group);
    if (group == null) {
      outletName.setText("No matches");
      outletInfo.setText("Try a different search or filter.");
      outletInfo.setToolTipText(null);
      return;
    }
    CatalogueOutlet outlet = group.outlet();
    outletName.setText(outlet.name());
    String hours = outlet.weeklyHours().isBlank() ? "Opening hours unverified" : outlet.weeklyHours();
    String place = outlet.location().isBlank() ? "Location unavailable" : outlet.location();
    outletInfo.setText(place + " · " + hours
        + (group.itemCount() == 0 ? " · No menu items available" : ""));
    outletInfo.setToolTipText(outlet.sourceUrl());
  }

  private String[] locations() {
    String[] labels = new String[catalogue.outletCount()];
    int count = 0;
    for (int i = 0; i < catalogue.outletCount(); i++) {
      count = appendUnique(labels, count, catalogue.outlets()[i].location());
    }
    return options(labels, count);
  }

  private String[] itemChoices(boolean byType) {
    String[] labels = new String[catalogue.itemCount()];
    int count = 0;
    for (int i = 0; i < catalogue.itemCount(); i++) {
      CatalogueItem item = catalogue.items()[i];
      count = appendUnique(labels, count, byType ? item.type() : item.category());
    }
    return options(labels, count);
  }

  private static int appendUnique(String[] labels, int count, String label) {
    if (label.isBlank()) return count;
    for (int i = 0; i < count; i++) if (labels[i].equals(label)) return count;
    labels[count] = label;
    return count + 1;
  }

  private static String[] options(String[] labels, int count) {
    Arrays.sort(labels, 0, count, String.CASE_INSENSITIVE_ORDER);
    String[] values = new String[count + 1];
    values[0] = ALL;
    System.arraycopy(labels, 0, values, 1, count);
    return values;
  }

  private static final class MenuRows extends AbstractTableModel {
    private static final String[] COLUMNS = {"Item", "Type", "Menu category", "Price"};
    private CatalogueGroup group;

    void setGroup(CatalogueGroup group) {
      this.group = group;
      fireTableDataChanged();
    }

    @Override public int getRowCount() { return group == null ? 0 : group.itemCount(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int column) { return COLUMNS[column]; }

    CatalogueItem itemAt(int row) { return group.items()[row]; }

    @Override
    public Object getValueAt(int row, int column) {
      CatalogueItem item = itemAt(row);
      return switch (column) {
        case 0 -> item.name();
        case 1 -> typeLabel(item.type());
        case 2 -> item.category().isBlank() ? "Unknown" : item.category();
        case 3 -> item.priceLabel();
        default -> throw new IndexOutOfBoundsException(column);
      };
    }
  }

  private static String typeLabel(String value) {
    return switch (value == null ? "" : value) {
      case "Makanan" -> "Food";
      case "Minuman" -> "Drink";
      case "Tambahan" -> "Add-on";
      case "", "Belum diketahui" -> "Unknown";
      default -> value;
    };
  }
}
