package campus.ui;

import static campus.model.Money.rm;
import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.io.StorageException;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.event.*;

final class ReviewDialog extends JDialog {
  private final Desk desk;
  private final Review token;
  private final JTextField amount, date, description;
  private final JComboBox<Category> category = new JComboBox<>(Category.values());
  private final JCheckBox claim = new JCheckBox();
  private final JTextArea saveStatus = note("");
  private final JButton confirm, dismiss;
  private boolean claimEligible;
  private boolean saved;

  ReviewDialog(Desk desk, Draft draft, Expense base, Review token, String title, String notice) {
    super(desk, title, true);
    this.desk = desk;
    this.token = token;
    setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
    addWindowListener(
        new java.awt.event.WindowAdapter() {
          @Override
          public void windowClosing(java.awt.event.WindowEvent e) {
            if (confirm.isEnabled()) dispose();
          }
        });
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
    dismiss = button("Cancel", false, this::dispose);
    Style.add(body, row(confirm, dismiss));
    gap(body, 8);
    saveStatus.setColumns(42);
    saveStatus.setRows(2);
    saveStatus.getAccessibleContext().setAccessibleName("Save status");
    Style.add(body, saveStatus);
    setContentPane(body);
    setMinimumSize(new Dimension(470, 420));
    pack();
    setLocationRelativeTo(desk);
  }

  private void refreshClaim() {
    claim.setSelected(false);
    claimEligible = false;
    claim.setEnabled(false);
    claim.setText("Use a planned lunch on the expense date");
    try {
      LocalDate d = LocalDate.parse(date.getText().strip());
      if (category.getSelectedItem() == Category.FOOD
          && BudgetService.vacant(desk.service.data(), d, token.id())) {
        claimEligible = true;
        claim.setEnabled(true);
        claim.setText("Use " + Style.date(d) + " planned lunch");
      }
    } catch (DateTimeException ignored) {
    }
  }

  private void save() {
    setFormEnabled(false);
    saveStatus.setForeground(MUTED);
    saveStatus.setText("Saving receipt…");
    saveAttempt();
  }

  private void saveAttempt() {
    var before = desk.service.budget();
    String amountValue = amount.getText();
    String dateValue = date.getText();
    String descriptionValue = description.getText();
    Category categoryValue = (Category) category.getSelectedItem();
    boolean claimValue = claim.isSelected();
    new SwingWorker<Expense, Void>() {
      protected Expense doInBackground() throws Exception {
        return desk.service.confirm(
            token, amountValue, dateValue, categoryValue, descriptionValue, claimValue);
      }

      protected void done() {
        try {
          Expense receipt = get();
          saved = true;
          dispose();
          showReceipt(receipt, before);
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          showSaveError("The save was interrupted. You can try again.");
        } catch (ExecutionException ex) {
          Throwable cause = ex.getCause();
          if (cause instanceof ValidationException validation) {
            JOptionPane.showMessageDialog(
                ReviewDialog.this,
                validation.getMessage(),
                validation.field,
                JOptionPane.WARNING_MESSAGE);
            showSaveError("Please correct the highlighted field.");
            Style.mark(fieldFor(validation.field));
          } else if (cause instanceof StorageException storage) {
            saveStatus.setForeground(BAD);
            saveStatus.setText("Storage error · " + storage.getMessage());
            if (JOptionPane.showOptionDialog(
                    ReviewDialog.this,
                    storage.getMessage(),
                    "Storage error",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.ERROR_MESSAGE,
                    null,
                    new String[] {"Retry", "Cancel"},
                    "Retry")
                == 0) {
              saveStatus.setForeground(MUTED);
              saveStatus.setText("Retrying save…");
              saveAttempt();
            } else {
              setFormEnabled(true);
            }
          } else {
            String message =
                cause == null || cause.getMessage() == null
                    ? "The receipt could not be saved."
                    : "The receipt could not be saved. " + cause.getMessage();
            showSaveError(message);
          }
        }
      }
    }.execute();
  }

  private JComponent fieldFor(String field) {
    return switch (field) {
      case "Amount" -> amount;
      case "Date" -> date;
      case "Category" -> category;
      case "Description" -> description;
      case "Planned lunch" -> claim;
      default -> confirm;
    };
  }

  private void setFormEnabled(boolean enabled) {
    amount.setEnabled(enabled);
    date.setEnabled(enabled);
    description.setEnabled(enabled);
    category.setEnabled(enabled);
    claim.setEnabled(enabled && claimEligible);
    confirm.setEnabled(enabled);
    dismiss.setEnabled(enabled);
  }

  private void showSaveError(String message) {
    saveStatus.setForeground(BAD);
    saveStatus.setText(message);
    setFormEnabled(true);
  }

  private void showReceipt(Expense e, BudgetService.Budget before) {
    var after = desk.service.budget();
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

  boolean open() {
    setVisible(true);
    token.cancel();
    return saved;
  }
}
