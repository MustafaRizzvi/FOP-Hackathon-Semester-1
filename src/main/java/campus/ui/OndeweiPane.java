package campus.ui;

import static campus.ui.Style.*;

import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.MealItem.CatalogueOutlet;
import campus.model.Plan;
import campus.model.ValidationException;
import campus.service.BudgetService.Budget;
import campus.service.MealFinder;
import campus.service.MealFinder.CatalogueFilter;
import campus.service.MealFinder.MealPlan;
import campus.service.MealFinder.Pick;
import campus.service.MealFinder.Taste;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;

final class OndeweiPane extends JPanel {
  private record MenuRow(CatalogueItem item, String outlet, String detail) {}

  private final MealPlan cart;
  private final Catalogue catalogue;
  private final MenuRows rows;
  private final JTable results;
  private final Btn addToCart;
  private final JScrollPane scroller;
  private final Btn viewCart = secondary("View cart", null);
  private final Wrap cartStatus = note("");
  private final JPanel actions = new JPanel(new BorderLayout());

  private OndeweiPane(JComponent header, Catalogue catalogue, MealPlan cart, String... columns) {
    super(new BorderLayout(0, 12));
    this.cart = cart;
    setBackground(BG);
    setBorder(new EmptyBorder(18, 22, 18, 22));
    add(header, BorderLayout.NORTH);
    rows = new MenuRows(columns);
    results = table(rows);
    results.setName("ondewei.results");
    results.setRowSelectionAllowed(true);
    results.setColumnSelectionAllowed(false);
    results.setSelectionBackground(Theme.ICE_LINE);
    results.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
    for (int i = 0; i < columns.length; i++) {
      results.getColumnModel().getColumn(i).setPreferredWidth(i == 0 ? 300 : i == 1 ? 200 : 135);
    }
    scroller = scroll(results);
    scroller.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
    add(scroller, BorderLayout.CENTER);

    addToCart = primary("Add to cart", this::addSelection);
    addToCart.setName("ondewei.add");
    addToCart.setEnabled(false);
    results.getSelectionModel().addListSelectionListener(e -> {
      CatalogueItem item = selectedItem();
      addToCart.setEnabled(item != null && item.priceSen() >= 0);
      addToCart.setToolTipText(item != null && item.priceSen() < 0 ? "Price unavailable" : null);
    });
    this.catalogue = catalogue;
    viewCart.setName("ondewei.viewCart");
    actions.setOpaque(false);
    actions.add(buttons(addToCart, viewCart), BorderLayout.CENTER);
    Col footer = new Col();
    footer.put(actions);
    footer.gap(4);
    footer.put(cartStatus);
    add(footer, BorderLayout.SOUTH);
  }

  private CatalogueItem selectedItem() {
    int viewRow = results.getSelectedRow();
    return viewRow < 0 ? null : rows.items.get(results.convertRowIndexToModel(viewRow)).item();
  }

  private void addSelection() {
    CatalogueItem item = selectedItem();
    if (item == null) return;
    try {
      cart.add(item, 1);
      cartStatus.setForeground(MUTED);
      cartStatus.setText("Added " + item.name() + " · Cart total " + rm(cart.totalSen()));
    } catch (ValidationException e) {
      cartStatus.setForeground(BAD);
      cartStatus.setText(e.getMessage());
    }
  }

  private void showRows(List<MenuRow> items) {
    results.clearSelection();
    rows.items = items;
    rows.fireTableDataChanged();
  }

  private static final class MenuRows extends AbstractTableModel {
    private final String[] columns;
    private List<MenuRow> items = List.of();

    MenuRows(String[] columns) {
      this.columns = columns;
    }

    @Override public int getRowCount() { return items.size(); }
    @Override public int getColumnCount() { return columns.length; }
    @Override public String getColumnName(int col) { return columns[col]; }

    @Override
    public Object getValueAt(int row, int col) {
      MenuRow entry = items.get(row);
      return switch (col) {
        case 0 -> entry.item().name();
        case 1 -> entry.outlet();
        case 2 -> entry.detail();
        default -> entry.item().priceLabel();
      };
    }
  }

  static void show(Desk desk, Component owner, String title, OndeweiPane pane) {
    JDialog dialog = Dialogs.make(owner, title);
    pane.connectCart(desk);
    pane.actions.add(secondary("Close", dialog::dispose), BorderLayout.EAST);
    dialog.setContentPane(pane);
    Dimension screen = dialog.getGraphicsConfiguration().getBounds().getSize();
    dialog.setSize(Math.min(940, screen.width - 48), Math.min(610, screen.height - 96));
    dialog.setLocationRelativeTo(owner);
    dialog.setVisible(true);
  }

  void connectCart(Desk desk) {
    viewCart.addActionListener(e -> {
      OndeweiCartPane.show(this, catalogue, cart, desk);
      cartStatus.setText("");
    });
  }

  static OndeweiPane browse(Catalogue catalogue, MealPlan cart) {
    Input search = new Input("");
    JComboBox<String> outlets = combo(new JComboBox<>());
    outlets.addItem("All outlets");
    for (int i = 0; i < catalogue.outletCount(); i++) {
      CatalogueOutlet outlet = catalogue.outlets()[i];
      outlets.addItem(outlet.name() + " · " + outlet.location());
    }

    var locations = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    for (int i = 0; i < catalogue.outletCount(); i++) {
      String location = catalogue.outlets()[i].location();
      if (!location.isBlank()) locations.add(location);
    }
    JComboBox<String> areas = combo(new JComboBox<>());
    areas.addItem("All areas");
    locations.forEach(areas::addItem);
    areas.setName("ondewei.area");
    outlets.setName("ondewei.outlet");

    Col header = new Col();
    header.put(title("Browse Ondewei menu"));
    header.gap(8);
    Grid filters = grid(3, 12);
    filters.add(new Field("Search dishes, outlets or locations", search));
    filters.add(new Field("Outlet", outlets));
    filters.add(new Field("Area", areas));
    header.put(filters);
    header.gap(8);
    Wrap status = note("");
    header.put(status);

    OndeweiPane pane = new OndeweiPane(header, catalogue, cart, "Menu item", "Outlet", "Location", "Price");
    Runnable refresh = () -> {
      int index = outlets.getSelectedIndex() - 1;
      String outletId = index < 0 ? null : catalogue.outlets()[index].id();
      String location = areas.getSelectedIndex() <= 0 ? null : (String) areas.getSelectedItem();
      var result = MealFinder.browse(catalogue,
          new CatalogueFilter(search.getText(), outletId, location, null, null, null));
      var entries = new ArrayList<MenuRow>();
      for (int i = 0; i < result.groupCount(); i++) {
        var group = result.groups()[i];
        for (int j = 0; j < group.itemCount(); j++) {
          CatalogueItem item = group.items()[j];
          entries.add(new MenuRow(item, group.outlet().name(), group.outlet().location()));
        }
      }
      pane.showRows(entries);
      status.setText(result.itemCount() == 0 ? "No menu items match these filters."
          : result.itemCount() + " menu items · " + result.groupCount()
              + " outlets · Prices from Ondewei. Check hours with the outlet.");
    };
    search.getDocument().addDocumentListener(new DocumentListener() {
      public void insertUpdate(DocumentEvent event) { refresh.run(); }
      public void removeUpdate(DocumentEvent event) { refresh.run(); }
      public void changedUpdate(DocumentEvent event) { refresh.run(); }
    });
    outlets.addActionListener(e -> refresh.run());
    areas.addActionListener(e -> refresh.run());
    refresh.run();
    return pane;
  }

  static OndeweiPane recommendations(
      Catalogue catalogue, Plan plan, Budget budget, MealPlan cart, Set<String> purchases) {
    Col header = new Col();
    header.put(title("Recommended for you"));
    header.gap(4);
    header.put(note("Profile preferences: " + pretty(plan.categories) + " | Diet: " + pretty(plan.tags)));
    header.gap(8);
    Grid options = adaptiveGrid(4, 150, 4);
    Taste[] tastes = Taste.values();
    JCheckBox[] selected = new JCheckBox[tastes.length];
    for (int i = 0; i < tastes.length; i++) {
      selected[i] = check(tastes[i].toString());
      options.add(selected[i]);
    }
    header.put(options);
    header.gap(8);

    boolean hasCap = budget.next() != null;
    JCheckBox limit = check(hasCap ? "Within next lunch cap (" + rm(budget.cap()) + ")"
        : "No upcoming lunch cap");
    limit.setSelected(hasCap);
    limit.setEnabled(hasCap);
    limit.setName("ondewei.limit");
    JCheckBox bought = check("Previously bought");
    bought.setName("ondewei.previouslyBought");
    Btn filter = primary("Filter", null);
    filter.setName("ondewei.filter");
    header.put(purchases.isEmpty() ? buttons(limit, filter) : buttons(limit, bought, filter));
    header.gap(4);
    Wrap status = note("");
    header.put(status);

    OndeweiPane pane = new OndeweiPane(header, catalogue, cart, "Dish", "Outlet", "Area", "Price");
    pane.setName("finder.recommendations");
    pane.scroller.setPreferredSize(new Dimension(0, 252));
    Runnable refresh = () -> {
      var favourites = new ArrayList<Taste>();
      for (int i = 0; i < tastes.length; i++) {
        if (selected[i].isSelected()) favourites.add(tastes[i]);
      }
      Pick[] picks = MealFinder.recommend(catalogue, plan, favourites.toArray(Taste[]::new),
          limit.isSelected() ? budget.cap() : null, bought.isSelected() ? purchases : null);
      var entries = new ArrayList<MenuRow>();
      for (Pick pick : picks) {
        entries.add(new MenuRow(pick.item(), pick.outlet().name(), pick.outlet().location()));
      }
      pane.showRows(entries);
      if (!plan.tags.equals("ANY") && !bought.isSelected()) {
        status.setText("Ondewei has no verified dietary tags for " + pretty(plan.tags)
            + ". Check dietary details with the outlet.");
      } else if (picks.length == 0) {
        status.setText(bought.isSelected() ? "No previously bought items match these filters."
            : limit.isSelected() ? "No matches within your lunch cap."
                : "No dishes match these tastes and your saved food categories.");
      } else {
        status.setText(picks.length + " menu items. Check hours and dietary details with the outlet.");
      }
    };
    filter.addActionListener(e -> refresh.run());
    refresh.run();
    return pane;
  }
}
