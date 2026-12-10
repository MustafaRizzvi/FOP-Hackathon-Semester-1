package campus.ui;

import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;

/**
 * The one review form: new expenses, split drafts, cart orders and corrections all pass through
 * it. It opens as a drawer inside the main window.
 */
final class ReviewDialog {
  private static final String PLACEHOLDER = "Choose a category…";

  private final Desk desk;
  private final Review token;
  private final Expense base;
  private final int part, parts;
  private final Input amount, date, description;
  private final Field amountF, dateF, descriptionF, categoryF;
  private final JComboBox<Object> category = combo(new JComboBox<>());
  private final JCheckBox claim = check("");
  private final Wrap claimHelp = new Wrap("", 13, Font.PLAIN, MUTED);
  private final Banner problem = new Banner(true);
  private final Btn confirm, cancel;
  private LocalDate lastDate;
  private Object lastCategory;
  private boolean saved, locked;
  private Expense result;
  private final Sheet sheet;

  ReviewDialog(Desk desk, Draft draft, Expense base, Review token, String title, String notice) {
    this(desk, draft, base, token, title, notice, 1, 1);
  }

  ReviewDialog(
      Desk desk,
      Draft draft,
      Expense base,
      Review token,
      String title,
      String notice,
      int part,
      int parts) {
    this.desk = desk;
    sheet =
        new Sheet(
            title,
            base == null
                ? "Check the details. Nothing is saved until you confirm."
                : "The current version stays in History. Saving adds version " + (base.revision + 1) + ".");
    sheet.setName("review");
    this.token = token;
    this.base = base;
    this.part = part;
    this.parts = parts;

    amount = new Input(draft.amount() == null ? "" : draft.amount());
    date = new Input(draft.date() == null ? "" : draft.date());
    description = new Input(draft.description() == null ? "" : draft.description());
    amount.setName("review.amount");
    date.setName("review.date");
    description.setName("review.description");
    category.setName("review.category");
    claim.setName("review.claim");
    amountF = new Field("Amount (RM)", amount);
    dateF = new Field("Expense date (YYYY-MM-DD)", date);
    descriptionF = new Field("Description", description);
    category.addItem(PLACEHOLDER);
    for (Category c : Category.values()) category.addItem(c);
    category.setRenderer(new ComboRenderer(v -> v instanceof Category c ? pretty(c.name()) : String.valueOf(v)));
    category.setSelectedItem(draft.category() == null ? PLACEHOLDER : draft.category());
    categoryF = new Field("Category", category);

    Page body = sheet.body();
    if (notice != null && !notice.isBlank()) {
      body.put(new Banner(true, notice));
      body.gap(12);
    }
    Grid top = adaptiveGrid(2, 190, 12);
    top.add(amountF);
    Col dateCol = new Col();
    dateCol.put(dateF);
    LocalDate today = desk.service.today();
    Btn todayB = link("Today", () -> date.setText(today.toString()));
    todayB.setName("review.today");
    Btn yesterdayB = link("Yesterday", () -> date.setText(today.minusDays(1).toString()));
    yesterdayB.setName("review.yesterday");
    yesterdayB.setEnabled(YearMonth.from(today.minusDays(1)).equals(YearMonth.from(today)));
    JPanel quick = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
    quick.setOpaque(false);
    quick.setBorder(new EmptyBorder(0, -10, 0, 0));
    quick.add(todayB);
    quick.add(yesterdayB);
    quick.setAlignmentX(Component.LEFT_ALIGNMENT);
    quick.setMaximumSize(new Dimension(Integer.MAX_VALUE, quick.getPreferredSize().height));
    dateCol.put(quick);
    top.add(dateCol);
    body.put(top);
    body.gap(12);
    body.put(descriptionF);
    body.gap(12);
    body.put(categoryF);
    body.gap(14);
    Col slot = new Col();
    slot.put(claim);
    slot.put(claimHelp);
    claimHelp.setBorder(new EmptyBorder(0, 24, 0, 0));
    body.put(slot);
    body.gap(12);
    body.put(problem);
    body.gap(4);

    confirm = primary(base == null ? "Save expense" : "Save correction", this::save);
    confirm.setName("review.confirm");
    cancel = secondary("Cancel", sheet::close);
    cancel.setName("review.cancel");
    sheet.actions(cancel, confirm);
    sheet.focusFirst(draft.amount() == null || draft.amount().isBlank() ? amount : confirm);

    lastDate = parse();
    lastCategory = category.getSelectedItem();
    refreshClaim(true);
    claim.setSelected(claim.isEnabled() && base != null && base.plannedLunchDate().isPresent());
    DocumentListener changed =
        new DocumentListener() {
          public void insertUpdate(DocumentEvent e) {
            edited();
          }

          public void removeUpdate(DocumentEvent e) {
            edited();
          }

          public void changedUpdate(DocumentEvent e) {
            edited();
          }
        };
    amount.getDocument().addDocumentListener(changed);
    date.getDocument().addDocumentListener(changed);
    description.getDocument().addDocumentListener(changed);
    category.addActionListener(e -> edited());

  }

  private LocalDate parse() {
    try {
      return LocalDate.parse(date.getText().strip());
    } catch (DateTimeException ex) {
      return null;
    }
  }

  /** Editing clears stale errors. Moving the date or category clears the planned-lunch choice. */
  private void edited() {
    amountF.clear();
    dateF.clear();
    descriptionF.clear();
    categoryF.clear();
    problem.hideMessage();
    LocalDate now = parse();
    Object cat = category.getSelectedItem();
    boolean moved = !java.util.Objects.equals(now, lastDate) || !java.util.Objects.equals(cat, lastCategory);
    lastDate = now;
    lastCategory = cat;
    refreshClaim(moved);
  }

  private void refreshClaim(boolean clear) {
    if (clear) claim.setSelected(false);
    LocalDate d = parse();
    Object cat = category.getSelectedItem();
    boolean food = cat == Category.FOOD;
    boolean vacant = d != null && food && BudgetService.vacant(desk.service.data(), d, token.id());
    claim.setEnabled(vacant && !locked);
    if (!vacant) claim.setSelected(false);
    claim.setText(
        vacant
            ? "Use the " + Style.date(d) + " planned lunch"
            : "Use a planned lunch on the expense date");
    claimHelp.setText(
        vacant
            ? "Optional. Links this purchase to that lunch so it stops counting as an unfilled lunch."
            : !food
                ? "Only a food purchase can use a planned lunch."
                : d == null
                    ? "Enter a valid date to see whether a planned lunch is free."
                    : "No free planned lunch on this date. The purchase still counts as food spending.");
    invalidateTree(claim.getParent());
    claim.getParent().revalidate();
  }

  private void save() {
    problem.hideMessage();
    BudgetService.Budget before = desk.service.budget();
    Object cat = category.getSelectedItem();
    Category chosen = cat instanceof Category c ? c : null;
    Expense[] receipt = new Expense[1];
    desk.save(
        sheet,
        () ->
            receipt[0] =
                desk.service.confirm(
                    token,
                    amount.getText(),
                    date.getText(),
                    chosen,
                    description.getText(),
                    claim.isSelected()),
        new Desk.Outcome() {
          public void busy(boolean on) {
            confirm.setEnabled(!on && !locked);
            cancel.setEnabled(!on);
            sheet.setCancellable(!on);
            confirm.setText(on ? "Saving…" : base == null ? "Save expense" : "Save correction");
          }

          public void saved() {
            ReviewDialog.this.saved = true;
            ReviewDialog.this.result = receipt[0];
            sheet.close();
            desk.refreshHeader();
            Dialogs.receipt(desk, receipt[0], before, desk.service.budget(), part, parts);
          }

          public void invalid(ValidationException ex) {
            Field f =
                switch (ex.field) {
                  case "Amount" -> amountF;
                  case "Date" -> dateF;
                  case "Description" -> descriptionF;
                  case "Category" -> categoryF;
                  default -> null;
                };
            if (f != null) {
              f.fail(ex.getMessage());
              f.control.requestFocusInWindow();
              problem.show("Fix the marked field, then confirm again.");
            } else {
              problem.show(ex.getMessage());
              if (ex.field.equals("Review")) {
                locked = true;
                confirm.setEnabled(false);
              } else if (ex.field.equals("Planned lunch")) claim.requestFocusInWindow();
            }
          }

          public void failed(String message) {
            problem.show(message);
          }
        });
  }

  Expense result() {
    return result;
  }

  boolean open() {
    sheet.showModal(desk);
    token.cancel();
    return saved;
  }
}
