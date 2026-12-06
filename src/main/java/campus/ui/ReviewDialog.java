package campus.ui;

import static campus.model.Money.rm;
import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.event.*;

final class ReviewDialog extends JDialog {
  private final Desk desk;
  private final AccountSession accountSession;
  private final Review token;
  private final JTextField amount, date, description;
  private final JComboBox<Category> category = new JComboBox<>(Category.values());
  private final JCheckBox claim = new JCheckBox();
  private final JButton confirm;
  private boolean saved;

  ReviewDialog(Desk desk, Draft draft, Expense base, Review token, String title, String notice) {
    super(desk, title, true);
    this.desk = desk;
    accountSession = desk.accountSession;
    this.token = token;
    setDefaultCloseOperation(DISPOSE_ON_CLOSE);
    JPanel body = column();
    body.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
    Style.add(body, heading(title));
    gap(body, 12);
    if (notice != null && !notice.isBlank()) {
      JTextArea warning = note(notice);
      warning.setColumns(42);
      warning.setForeground(BAD);
      Style.add(body, warning);
      gap(body, 12);
    }
    amount = input(draft.amount());
    date = input(draft.date());
    description = input(draft.description());
    category.setSelectedItem(draft.category());
    JPanel g = grid(2, 10);
    g.add(field("Amount (RM)", amount));
    g.add(field("Expense date (YYYY-MM-DD)", date));
    Style.add(body, g);
    gap(body, 12);
    Style.add(body, field("Description", description));
    gap(body, 12);
    Style.add(body, field("Category", category));
    gap(body, 10);
    claim.setOpaque(false);
    refreshClaim();
    claim.setSelected(claim.isEnabled() && base != null && base.plannedLunchDate().isPresent());
    Style.add(body, claim);
    gap(body, 12);
    date.getDocument()
        .addDocumentListener(
            new DocumentListener() {
              public void insertUpdate(DocumentEvent e) {
                refreshClaim();
              }

              public void removeUpdate(DocumentEvent e) {
                refreshClaim();
              }

              public void changedUpdate(DocumentEvent e) {
                refreshClaim();
              }
            });
    category.addActionListener(e -> refreshClaim());
    confirm = button("Confirm", true, this::save);
    Style.add(body, row(confirm, button("Cancel", false, this::dispose)));
    setContentPane(body);
    setMinimumSize(new Dimension(470, 380));
    pack();
    setLocationRelativeTo(desk);
  }

  private void refreshClaim() {
    claim.setSelected(false);
    claim.setEnabled(false);
    claim.setText("Use a planned lunch on the expense date");
    try {
      LocalDate d = LocalDate.parse(date.getText().strip());
      if (category.getSelectedItem() == Category.FOOD
          && BudgetService.vacant(desk.service.data(), d, token.id())) {
        claim.setEnabled(true);
        claim.setText("Use " + Style.date(d) + " planned lunch");
      }
    } catch (DateTimeException ignored) {
    } catch (IllegalStateException ignored) {
    }
  }

  private void save() {
    if (accountSession != null && !accountSession.isActive()) {
      staleReview();
      return;
    }
    BudgetService.Budget before;
    try {
      before = desk.service.budget();
    } catch (IllegalStateException ex) {
      staleReview();
      return;
    }
    confirm.setEnabled(false);
    Expense[] receipt = new Expense[1];
    boolean ok;
    try {
      ok =
          desk.attempt(
              this,
              () ->
                  receipt[0] =
                      desk.service.confirm(
                          token,
                          amount.getText(),
                          date.getText(),
                          (Category) category.getSelectedItem(),
                          description.getText(),
                          claim.isSelected()),
              s ->
                  switch (s) {
                    case "Amount" -> amount;
                    case "Date" -> date;
                    case "Category" -> category;
                    case "Description" -> description;
                    case "Planned lunch" -> claim;
                    default -> confirm;
                  });
    } catch (IllegalStateException ex) {
      staleReview();
      return;
    }
    if (!ok) {
      confirm.setEnabled(true);
      return;
    }
    saved = true;
    dispose();
    var after = desk.service.budget();
    Expense e = receipt[0];
    var suggestions = MealFinder.find(desk.service.data(), after, desk.departure);
    String diff = "";
    if (e.revision == 1 && e.plannedLunchDate().isPresent() && e.date.equals(before.next())) {
      long delta = e.amount - before.cap();
      diff =
          delta == 0
              ? "At the planned cap."
              : rm(Math.abs(delta)) + (delta > 0 ? " over " : " under ") + "the planned cap.";
    }
    String menu = suggestions.explanation();
    if (suggestions.open().length > 0) {
      MealItem m = suggestions.open()[0];
      menu =
          m.name()
              + " costs "
              + rm(m.price())
              + ", "
              + rm(after.cap() - m.price())
              + " under the cap.";
    }
    desk.message(
        "Receipt " + e.id + " · revision " + e.revision,
        lines(
            e.description + "   " + rm(e.amount),
            e.date + "   ·   " + e.category,
            diff,
            "Available   " + rm(after.available()) + "     Deficit   " + rm(after.deficit()),
            after.remaining() == 0
                ? "No lunches planned."
                : after.remaining()
                    + " lunches remaining. Next lunch   "
                    + Style.date(after.next()),
            after.remaining() == 0
                ? ""
                : (before.remaining() == 0 ? "New cap   " : "Cap   " + rm(before.cap()) + " → ")
                    + rm(after.cap())
                    + "   ·   "
                    + after.remainder()
                    + " sen held.",
            menu));
  }

  private void staleReview() {
    JOptionPane.showMessageDialog(
        this, "This account session ended. The draft was discarded.", "Session ended",
        JOptionPane.WARNING_MESSAGE);
    dispose();
  }

  boolean open() {
    setVisible(true);
    token.cancel();
    return saved;
  }
}
