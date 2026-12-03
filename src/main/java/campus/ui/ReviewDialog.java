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

/** The one review form: new expenses, split drafts and corrections all pass through it. */
final class ReviewDialog extends JDialog {
  private static final String PLACEHOLDER = "Choose a category…";

  private final Desk desk;
  private final Review token;
  private final Expense base;
  private final int part, parts;
  private final Input amount, date, description;
  private final Field amountF, dateF, descriptionF, categoryF;
  private final JComboBox<Object> category = new JComboBox<>();
  private final JCheckBox claim = check("");
  private final Wrap claimHelp = new Wrap("", 13, Font.PLAIN, MUTED);
  private final Banner problem = new Banner(true);
  private final Btn confirm, cancel;
  private LocalDate lastDate;
  private Object lastCategory;
  private boolean saved, locked;
  private Expense result;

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
    super(desk, title, true);
    this.desk = desk;
    this.token = token;
    this.base = base;
    this.part = part;
    this.parts = parts;
    setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
    addWindowListener(
        new java.awt.event.WindowAdapter() {
          @Override
          public void windowClosing(java.awt.event.WindowEvent e) {
            if (cancel.isEnabled()) dispose();
          }
        });
    getContentPane().setBackground(BG);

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
    category.setRenderer(
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> l, Object v, int i, boolean sel, boolean foc) {
            return super.getListCellRendererComponent(
                l, v instanceof Category c ? pretty(c.name()) : v, i, sel, foc);
          }
        });
    category.setSelectedItem(draft.category() == null ? PLACEHOLDER : draft.category());
    categoryF = new Field("Category", category);

    Col body = new Col();
    body.setBorder(new EmptyBorder(20, 24, 6, 24));
    body.put(label(title, 20, Font.BOLD, INK));
    body.gap(4);
    body.put(
        note(
            base == null
                ? "Check every field. Nothing is saved until you confirm."
                : "Revision " + base.revision + " stays in History. Confirming adds revision " + (base.revision + 1) + "."));
    body.gap(12);
    if (notice != null && !notice.isBlank()) {
      body.put(new Banner(true, notice));
      body.gap(12);
    }
    Grid top = grid(2, 12);
    top.add(amountF);
    top.add(dateF);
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

    confirm = primary("Confirm", this::save);
    confirm.setName("review.confirm");
    cancel = secondary("Cancel", this::dispose);
    cancel.setName("review.cancel");
    JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
    south.setBackground(CARD);
    south.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
    south.add(cancel);
    south.add(confirm);
    setLayout(new BorderLayout());
    add(body);
    add(south, BorderLayout.SOUTH);
    getRootPane().setDefaultButton(confirm);
    getRootPane()
        .registerKeyboardAction(
            e -> {
              if (cancel.isEnabled()) dispose();
            },
            KeyStroke.getKeyStroke("ESCAPE"),
            JComponent.WHEN_IN_FOCUSED_WINDOW);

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

    setSize(520, 560);
    for (int i = 0; i < 3; i++) {
      invalidateTree(getContentPane());
      getContentPane().validate();
    }
    setSize(520, Math.min(body.getPreferredSize().height + 110, Math.max(400, desk.getHeight() - 40)));
    invalidateTree(getContentPane());
    getContentPane().validate();
    setLocationRelativeTo(desk);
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
        this,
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
            confirm.setText(on ? "Saving…" : "Confirm");
          }

          public void saved() {
            ReviewDialog.this.saved = true;
            ReviewDialog.this.result = receipt[0];
            dispose();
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
    setVisible(true);
    token.cancel();
    return saved;
  }
}
