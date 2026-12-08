package campus.ui;

import static campus.ui.Style.*;

import campus.model.MealItem.Catalogue;
import campus.model.MealItem.CatalogueItem;
import campus.model.MealItem.CatalogueOutlet;
import campus.model.Plan;
import campus.service.BudgetService.Budget;
import campus.service.MealFinder;
import campus.service.MealFinder.CatalogueFilter;
import campus.service.MealFinder.Pick;
import campus.service.MealFinder.Taste;
import java.awt.*;
import java.util.ArrayList;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

final class OndeweiPane extends JPanel {
  private final DefaultTableModel rows;

  private OndeweiPane(JComponent header, String... columns) {
    super(new BorderLayout(0, 12));
    setBackground(BG);
    setBorder(new EmptyBorder(18, 22, 18, 22));
    add(header, BorderLayout.NORTH);
    rows = new DefaultTableModel(columns, 0) {
      @Override
      public boolean isCellEditable(int row, int column) {
        return false;
      }
    };
    JTable results = table(rows);
    results.setName("ondewei.results");
    results.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
    for (int i = 0; i < columns.length; i++) {
      results.getColumnModel().getColumn(i).setPreferredWidth(i == 0 ? 300 : i == 1 ? 200 : 135);
    }
    JScrollPane scroller = scroll(results);
    scroller.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
    add(scroller, BorderLayout.CENTER);
  }

  static void show(Component owner, String title, OndeweiPane pane) {
    JDialog dialog = Dialogs.make(owner, title);
    pane.add(buttons(primary("Close", dialog::dispose)), BorderLayout.SOUTH);
    dialog.setContentPane(pane);
    Dimension screen = dialog.getGraphicsConfiguration().getBounds().getSize();
    dialog.setSize(Math.min(940, screen.width - 48), Math.min(610, screen.height - 96));
    dialog.setLocationRelativeTo(owner);
    dialog.setVisible(true);
  }

  static OndeweiPane browse(Catalogue catalogue) {
    Input search = new Input("");
    JComboBox<String> outlets = combo(new JComboBox<>());
    outlets.addItem("All outlets");
    for (int i = 0; i < catalogue.outletCount(); i++) {
      CatalogueOutlet outlet = catalogue.outlets()[i];
      outlets.addItem(outlet.name() + " · " + outlet.location());
    }

    Col header = new Col();
    header.put(title("Browse Ondewei menu"));
    header.gap(8);
    Grid filters = grid(2, 12);
    filters.add(new Field("Search dishes, outlets or locations", search));
    filters.add(new Field("Outlet", outlets));
    header.put(filters);
    header.gap(8);
    Wrap status = note("");
    header.put(status);

    OndeweiPane pane = new OndeweiPane(header, "Menu item", "Outlet", "Location", "Price");
    Runnable refresh = () -> {
      int index = outlets.getSelectedIndex() - 1;
      String outletId = index < 0 ? null : catalogue.outlets()[index].id();
      var result = MealFinder.browse(catalogue,
          new CatalogueFilter(search.getText(), outletId, null, null, null, null));
      pane.rows.setRowCount(0);
      for (int i = 0; i < result.groupCount(); i++) {
        var group = result.groups()[i];
        for (int j = 0; j < group.itemCount(); j++) {
          CatalogueItem item = group.items()[j];
          pane.rows.addRow(new Object[] {
              item.name(), group.outlet().name(), group.outlet().location(), item.priceLabel()
          });
        }
      }
      status.setText(result.itemCount() == 0 ? "No menu items match your search."
          : result.itemCount() + " menu items · " + result.groupCount()
              + " outlets · Prices from Ondewei. Check hours with the outlet.");
    };
    search.getDocument().addDocumentListener(new DocumentListener() {
      public void insertUpdate(DocumentEvent event) { refresh.run(); }
      public void removeUpdate(DocumentEvent event) { refresh.run(); }
      public void changedUpdate(DocumentEvent event) { refresh.run(); }
    });
    outlets.addActionListener(e -> refresh.run());
    refresh.run();
    return pane;
  }

  static OndeweiPane recommendations(Catalogue catalogue, Plan plan, Budget budget) {
    Col header = new Col();
    header.put(title("Recommended for you"));
    header.gap(4);
    header.put(note("Choose tastes to narrow the dishes. Results are sorted by price."));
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
    header.put(limit);
    header.gap(4);
    Wrap status = note("");
    header.put(status);

    OndeweiPane pane = new OndeweiPane(header, "Dish", "Outlet", "Taste match", "Price");
    Runnable refresh = () -> {
      var favourites = new ArrayList<Taste>();
      for (int i = 0; i < tastes.length; i++) {
        if (selected[i].isSelected()) favourites.add(tastes[i]);
      }
      Pick[] picks = MealFinder.recommend(catalogue, plan, favourites.toArray(Taste[]::new),
          limit.isSelected() ? budget.cap() : null);
      pane.rows.setRowCount(0);
      for (Pick pick : picks) {
        pane.rows.addRow(new Object[] {
            pick.item().name(), pick.outlet().name(), pick.taste().toString(),
            pick.item().priceLabel()
        });
      }
      if (!plan.tags.equals("ANY")) {
        status.setText("Ondewei has no verified dietary tags for " + pretty(plan.tags)
            + ". Check the Finder for matches to your dietary preferences.");
      } else if (picks.length == 0) {
        status.setText(limit.isSelected() ? "No matches within your lunch cap."
            : "No dishes match these tastes and your saved food categories.");
      } else {
        status.setText(picks.length + " dishes · Taste matches use menu wording. Check outlet hours.");
      }
    };
    for (JCheckBox choice : selected) choice.addActionListener(e -> refresh.run());
    limit.addActionListener(e -> refresh.run());
    refresh.run();
    return pane;
  }
}
