package campus.ui;

import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.model.Category;
import campus.model.MealItem.Catalogue;
import campus.model.Money;
import campus.model.ValidationException;
import campus.service.MealFinder.MealPlan;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.text.ParseException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;

final class OndeweiCartPane extends JPanel {
  private final MealPlan cart;
  private final Catalogue catalogue;
  private final CartRows rows = new CartRows();
  private final JTable items;
  private final Wrap outlet = note("");
  private final Wrap error = note("");
  private final JLabel total = label("", 18, Font.BOLD, INK);
  private final Btn logExpense = primary("Log cart expense", null);
  private final JSpinner quantity = new JSpinner(
      new SpinnerNumberModel(1, 1, MealPlan.MAX_QUANTITY, 1)) {
        @Override
        public Dimension getPreferredSize() {
          Dimension d = super.getPreferredSize();
          return new Dimension(Math.max(d.width, 76), Math.max(d.height, 36));
        }

        @Override
        public Dimension getMaximumSize() {
          return getPreferredSize();
        }
      };

  /** Opens the cart as a drawer. Log expense swaps it for the review form. */
  static void show(Component owner, Catalogue catalogue, MealPlan cart, Desk desk) {
    Sheet sheet = new Sheet("Your cart", "Estimated menu prices. Log the amount you actually paid.");
    sheet.setName("ondewei.cart");
    OndeweiCartPane pane = new OndeweiCartPane(catalogue, cart);
    pane.logExpense.setName("ondewei.cart.log");
    pane.logExpense.addActionListener(e -> {
      sheet.close();
      SwingUtilities.invokeLater(() -> pane.logCartExpense(desk));
    });
    Btn close = secondary("Close", sheet::close);
    close.setName("ondewei.cart.close");
    sheet.fill(pane);
    sheet.actions(close, pane.logExpense);
    sheet.onClose(() -> {
      if (desk.currentPage() == Desk.FINDER && !desk.settingUp()) desk.refreshCart();
    });
    sheet.showModal(owner);
  }

  OndeweiCartPane(Catalogue catalogue, MealPlan cart) {
    super(new BorderLayout(0, 12));
    this.cart = cart;
    this.catalogue = catalogue;
    setOpaque(false);
    Col header = new Col();
    header.put(outlet);
    add(header, BorderLayout.NORTH);

    items = table(rows);
    items.setName("ondewei.cart.items");
    items.getColumnModel().getColumn(0).setPreferredWidth(280);
    items.getColumnModel().getColumn(2).setCellRenderer(new Right());
    items.getColumnModel().getColumn(3).setCellRenderer(new Right());
    items.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
    items.getColumnModel().getColumn(1).setMinWidth(44);
    items.getColumnModel().getColumn(2).setMinWidth(96);
    items.getColumnModel().getColumn(3).setMinWidth(96);
    JScrollPane sc = scroll(items);
    sc.setBorder(new javax.swing.border.LineBorder(RULE));
    sc.getViewport().setBackground(CARD);
    add(sc, BorderLayout.CENTER);

    Btn update = secondary("Update", this::updateQuantity);
    update.setName("ondewei.cart.update");
    Btn remove = secondary("Remove", this::removeSelection);
    remove.setName("ondewei.cart.remove");
    update.setEnabled(false);
    remove.setEnabled(false);
    quantity.setEnabled(false);
    quantity.setName("ondewei.cart.quantity");
    items.getSelectionModel().addListSelectionListener(e -> {
      int row = selectedRow();
      boolean hasSelection = row >= 0;
      update.setEnabled(hasSelection);
      remove.setEnabled(hasSelection);
      quantity.setEnabled(hasSelection);
      if (hasSelection) quantity.setValue(cart.line(row).quantity());
    });
    JLabel quantityLabel = caption("Quantity");
    quantityLabel.setLabelFor(quantity);
    quantity.getAccessibleContext().setAccessibleName("Quantity");
    total.setName("ondewei.cart.total");
    error.setForeground(BAD);
    Col footer = new Col();
    footer.put(buttons(quantityLabel, quantity, update, remove));
    footer.put(error);
    footer.gap(4);
    footer.gap(8);
    footer.put(total);
    footer.gap(2);
    footer.put(note("Menu prices only. Delivery and platform fees are not included."));
    add(footer, BorderLayout.SOUTH);
    refreshSummary();
  }

  private boolean logCartExpense(Desk desk) {
    String description = cart.count() == 1
        ? cart.line(0).item().name() + " (" + outletName() + ")"
        : "Ondewei order from " + outletName();
    if (description.codePointCount(0, description.length()) > 120)
      description = description.substring(0, description.offsetByCodePoints(0, 120));
    Draft draft = new Draft(Money.digits(cart.totalSen()), desk.service.today().toString(),
        description, Category.FOOD);
    var itemIds = new java.util.ArrayList<String>();
    for (int i = 0; i < cart.count(); i++) itemIds.add(cart.line(i).item().id());
    ReviewDialog review = new ReviewDialog(desk, draft, null, desk.service.reviewCart(itemIds),
        "Review expense", "Check the amount you actually paid, including any fees.");
    if (!review.open()) return false;
    while (cart.count() > 0) cart.remove(cart.count() - 1);
    desk.showPage(Desk.FINDER);
    return true;
  }

  private int selectedRow() {
    int row = items.getSelectedRow();
    return row < 0 ? -1 : items.convertRowIndexToModel(row);
  }

  private void updateQuantity() {
    int row = selectedRow();
    if (row < 0) return;
    try {
      quantity.commitEdit();
      cart.setQuantity(row, (Integer) quantity.getValue());
      rows.fireTableRowsUpdated(row, row);
      refreshSummary();
    } catch (ParseException e) {
      error.setText("Choose 1 to " + MealPlan.MAX_QUANTITY + " per item.");
    } catch (ValidationException e) {
      error.setText(e.getMessage());
    }
  }

  private void removeSelection() {
    int row = selectedRow();
    if (row < 0) return;
    items.clearSelection();
    cart.remove(row);
    rows.fireTableRowsDeleted(row, row);
    refreshSummary();
  }

  private void refreshSummary() {
    error.setText("");
    outlet.setText(cart.count() == 0 ? "Your cart is empty. Add dishes from your recommendations or the menu." : "From " + outletName() + ". Select a dish to change its quantity or remove it.");
    total.setText("Estimated total  " + rm(cart.totalSen()));
    logExpense.setEnabled(cart.totalSen() > 0);
  }

  private String outletName() {
    String outletId = cart.line(0).item().outletId();
    for (int i = 0; i < catalogue.outletCount(); i++) {
      if (catalogue.outlets()[i].id().equals(outletId)) return catalogue.outlets()[i].name();
    }
    return "";
  }

  private final class CartRows extends AbstractTableModel {
    private static final String[] COLUMNS = {"Item", "Qty", "Unit price", "Subtotal"};

    @Override public int getRowCount() { return cart.count(); }
    @Override public int getColumnCount() { return COLUMNS.length; }
    @Override public String getColumnName(int column) { return COLUMNS[column]; }

    @Override
    public Object getValueAt(int row, int column) {
      var line = cart.line(row);
      return switch (column) {
        case 0 -> line.item().name();
        case 1 -> line.quantity();
        case 2 -> line.item().priceLabel();
        default -> rm(line.subtotalSen());
      };
    }
  }
}
