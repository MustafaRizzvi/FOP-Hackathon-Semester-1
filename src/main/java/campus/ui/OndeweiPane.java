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
    setOpaque(false);
    add(header, BorderLayout.NORTH);
    rows = new MenuRows(columns);
    results = table(rows);
    results.setName("ondewei.results");
    results.setRowSelectionAllowed(true);
    results.setColumnSelectionAllowed(false);
    results.setSelectionBackground(Theme.ICE_LINE);
    results.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
    results.getAccessibleContext().setAccessibleName("Dishes");
    results.setToolTipText("Double-click a dish, or press Enter, to add it to your cart");
    int[] weights = {38, 26, 20, 16};
    for (int i = 0; i < columns.length; i++)
      results.getColumnModel().getColumn(i).setPreferredWidth(weights[Math.min(i, 3)] * 6);
    results.getColumnModel().getColumn(columns.length - 1).setCellRenderer(new Right());
    results.getColumnModel().getColumn(columns.length - 1).setMinWidth(76);
    scroller = scroll(results);
    scroller.setBorder(new javax.swing.border.LineBorder(RULE));
    scroller.getViewport().setBackground(CARD);
    scroller.getVerticalScrollBar().setOpaque(false);
    add(scroller, BorderLayout.CENTER);
    results.addMouseListener(
        new java.awt.event.MouseAdapter() {
          @Override
          public void mouseClicked(java.awt.event.MouseEvent e) {
            if (e.getClickCount() == 2 && addToCart.isEnabled()) addSelection();
          }
        });
    results.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ENTER"), "ondewei.add");
    results.getActionMap()
        .put(
            "ondewei.add",
            new AbstractAction() {
              public void actionPerformed(java.awt.event.ActionEvent e) {
                if (addToCart.isEnabled()) addSelection();
              }
            });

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
      cartStatus.setForeground(Theme.OK_FG);
      cartStatus.setText("Added " + item.name() + ". Cart: " + cart.count() + " dish" + (cart.count() == 1 ? "" : "es") + ", " + rm(cart.totalSen()) + ".");
      refreshCartButton();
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

  /** Opens the full menu as a drawer. View cart swaps it for the cart, so only one is open. */
  static void show(Desk desk, Component owner, String title, OndeweiPane pane) {
    Sheet sheet = new Sheet(title, "Search 2,000+ dishes from campus outlets. Double-click a dish to add it.");
    sheet.setName("ondewei.menu");
    pane.sheet = sheet;
    pane.connectCart(desk);
    sheet.fill(pane);
    sheet.showModal(owner);
  }

  private Sheet sheet;
  private Runnable afterCart = () -> {};

  /** Runs after the cart changes from this pane, so a page can refresh its cart summary. */
  void afterCart(Runnable r) {
    afterCart = r;
  }

  private void refreshCartButton() {
    viewCart.setText(cart.count() == 0 ? "View cart" : "View cart (" + cart.count() + ")");
    viewCart.revalidate();
    afterCart.run();
  }

  void connectCart(Desk desk) {
    refreshCartButton();
    viewCart.addActionListener(e -> {
      cartStatus.setText("");
      if (sheet != null) {
        sheet.close();
        SwingUtilities.invokeLater(() -> OndeweiCartPane.show(desk, catalogue, cart, desk));
      } else OndeweiCartPane.show(this, catalogue, cart, desk);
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
    Grid filters = adaptiveGrid(3, 200, 12);
    filters.add(new Field("Search dishes, outlets or areas", search));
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
          : String.format(java.util.Locale.ENGLISH, "%,d", result.itemCount()) + " dishes from " + result.groupCount()
              + " outlets. Prices from Ondewei; check opening hours with the outlet.");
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
    JPanel titleRow = new JPanel(new BorderLayout(12, 0));
    titleRow.setOpaque(false);
    Col words = new Col();
    words.put(title("Recommended for you"));
    words.gap(4);
    words.put(note("From your preferences: " + names(plan.categories).replace("Any", "any food") + " · " + names(plan.tags).replace("Any", "no dietary needs") + "."));
    titleRow.add(words);
    titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
    header.put(titleRow);
    header.gap(12);
    Taste[] tastes = Taste.values();
    Chip[] selected = new Chip[tastes.length];
    for (int i = 0; i < tastes.length; i++) {
      selected[i] = new Chip(tastes[i].toString());
      selected[i].setName("ondewei.taste." + tastes[i].name());
    }
    header.put(wrap(selected));
    header.gap(8);

    boolean hasCap = budget.next() != null;
    JCheckBox limit = check(hasCap ? "Within next lunch cap (" + rm(budget.cap()) + ")"
        : "No upcoming lunch cap");
    limit.setSelected(hasCap);
    limit.setEnabled(hasCap);
    limit.setName("ondewei.limit");
    JCheckBox bought = check("Bought before");
    bought.setName("ondewei.previouslyBought");
    header.put(purchases.isEmpty() ? buttons(limit) : buttons(limit, bought));
    header.gap(6);
    Wrap status = note("");
    header.put(status);

    OndeweiPane pane = new OndeweiPane(header, catalogue, cart, "Dish", "Outlet", "Area", "Price");
    pane.setName("finder.recommendations");
    pane.scroller.setPreferredSize(new Dimension(0, 292));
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
        status.setText("Ondewei does not list verified " + names(plan.tags).toLowerCase(java.util.Locale.ENGLISH)
            + " dishes, so none can be recommended safely. Browse the full menu and check with the outlet,"
            + " or tick Bought before to see dishes you have ordered.");
      } else if (picks.length == 0) {
        status.setText(bought.isSelected() ? "No previously bought items match these filters."
            : limit.isSelected() ? "No matches within your lunch cap."
                : "No dishes match these tastes and your saved food categories.");
      } else {
        status.setText(picks.length + " dish" + (picks.length == 1 ? "" : "es")
            + (limit.isSelected() ? " within your cap" : "") + ", cheapest first. Double-click to add to your cart.");
      }
    };
    for (Chip c : selected) c.addActionListener(e -> refresh.run());
    limit.addActionListener(e -> refresh.run());
    bought.addActionListener(e -> refresh.run());
    refresh.run();
    return pane;
  }
}
