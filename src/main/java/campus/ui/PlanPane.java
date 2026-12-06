package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.border.*;

/** Screen 1: enter commitments, preferences and lunch dates, check the sum, then lock the plan. */
final class PlanPane extends JPanel {
  private final Desk desk;
  private final LocalDate today;
  private final YearMonth month;
  private PlanForm form;
  private final Wrap calc = new Wrap("", 16, Font.BOLD, INK),
      calcDetail = new Wrap("", 14, Font.PLAIN, MUTED);

  PlanPane(Desk desk) {
    this.desk = desk;
    today = desk.service.today();
    month = YearMonth.from(today);
    setOpaque(false);
    setLayout(new BorderLayout());
    if (desk.service.data() != null) {
      add(scroll(savedView()));
      return;
    }
    form = new PlanForm(desk);
    Page page = new Page();
    page.setBorder(new EmptyBorder(0, 32, 20, 32));
    page.put(form.banner());
    page.gap(8);
    Grid kpis = grid(3, 16);
    kpis.add(allowanceKpi);
    kpis.add(poolKpi);
    kpis.add(capKpi);
    page.put(kpis);
    page.gap(16);
    Grid columns = grid(2, 16);
    columns.add(form.commitmentsAndPreferencesCard());
    columns.add(form.calendarCard());
    page.put(columns);
    add(scroll(page));
    Btn review = primary("Review & Save Plan →", () -> review(desk, form));
    review.setName("plan.review");
    add(calcBar(review), BorderLayout.SOUTH);
    form.onChange(this::refresh);
    refresh();
  }

  /** A summary figure that updates as the form changes. */
  private static final class Kpi extends Card {
    private final JLabel value = label("—", 26, Font.BOLD, INK);
    private final Wrap detail = new Wrap("", 13, Font.PLAIN, MUTED);

    private final boolean hero;

    Kpi(String name, boolean hero) {
      super(CARD, RULE, 18, 22, true);
      this.hero = hero;
      put(caption(name));
      gap(6);
      put(value);
      gap(4);
      put(detail);
    }

    @Override
    void paintBody(Graphics2D g, Rectangle r) {
      if (hero) paintHero(g, r);
      else super.paintBody(g, r);
    }

    void set(String v, String d, Color color) {
      value.setText(v);
      value.setForeground(color);
      detail.setText(d);
      invalidateTree(this);
      revalidate();
    }
  }

  private final Kpi allowanceKpi = new Kpi("Monthly Allowance", false),
      poolKpi = new Kpi("Food Budget Pool", true),
      capKpi = new Kpi("Per-Lunch Cap", false);

  private JComponent calcBar(Btn review) {
    JPanel bar = new JPanel(new BorderLayout(16, 0));
    bar.setOpaque(true);
    bar.setBackground(CARD);
    bar.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, RULE), new EmptyBorder(12, 32, 14, 32)));
    Col text = new Col();
    text.put(caption("YOUR FOOD BUDGET"));
    text.gap(3);
    text.put(calc);
    text.gap(2);
    text.put(calcDetail);
    bar.add(text);
    JPanel east = new JPanel(new BorderLayout());
    east.setOpaque(false);
    east.add(review, BorderLayout.SOUTH);
    bar.add(east, BorderLayout.EAST);
    return bar;
  }

  private void refresh() {
    PlanForm.Preview p = form.preview();
    if (p == null) {
      allowanceKpi.set("—", "Enter your commitments.", MUTED);
      poolKpi.set("—", "Allowance minus rent and commute.", MUTED);
      capKpi.set("—", "Needs a food budget and lunch dates.", MUTED);
      calc.setText("Enter allowance, rent, commute cost and travel time to see your food budget.");
      calc.setForeground(MUTED);
      calcDetail.setText("Saving locks the allowance, rent, commute and lunch dates for " + month(month) + ".");
      return;
    }
    allowanceKpi.set(rm(p.plan().allowance), "Before rent and commute.", INK);
    poolKpi.set(
        rm(p.budget().target()),
        p.bad() ? "Commitments exceed the allowance by " + rm(p.budget().shortfall()) + "." : "Left for food after rent and commute.",
        p.bad() ? BAD : INK);
    capKpi.set(
        p.budget().remaining() == 0 ? "—" : rm(p.budget().cap()),
        p.budget().remaining() == 0 ? "No lunches planned." : "across " + p.budget().remaining() + " lunch" + (p.budget().remaining() == 1 ? "" : "es"),
        p.budget().remaining() == 0 ? MUTED : Theme.OK_FG);
    calc.setForeground(p.bad() ? BAD : INK);
    calc.setText(p.line());
    calcDetail.setText(p.detail() + "  Saving locks this plan for " + month(month) + ".");
    invalidateTree(calc.getParent());
    calc.getParent().revalidate();
  }

  /** The lock-in step shared with onboarding: show the sum, then save off the Swing thread. */
  static void review(Desk desk, PlanForm form) {
    form.banner().hideMessage();
    Plan p = form.collect(true);
    if (p == null) return;
    YearMonth month = form.yearMonth();
    BudgetService.Budget b = BudgetService.calculate(new MonthData(p), desk.service.today());
    Col c = new Col();
    c.put(label("Review monthly plan", 20, Font.BOLD, INK));
    c.gap(4);
    c.put(note("Check the sum, then save. The original plan cannot be changed afterwards."));
    c.gap(14);
    Dialogs.Rows rows =
        new Dialogs.Rows()
            .add("Allowance", rm(p.allowance))
            .add("Rent", "− " + rm(p.rent))
            .add("Commute · " + pretty(p.mode.name()), "− " + rm(p.commute))
            .add("Left for food", rm(p.allowance - p.rent - p.commute), true, INK)
            .add("Original food target", rm(b.target()), true, INK);
    if (b.shortfall() > 0) rows.add("Shortfall", rm(b.shortfall()), true, BAD);
    c.put(rows);
    c.gap(10);
    StringBuilder dates = new StringBuilder();
    for (int i = 0; i < p.slotCount; i++) {
      if (i > 0) dates.append("  ·  ");
      dates.append(date(p.slot(i)));
    }
    c.put(
        body(
            p.slotCount == 0
                ? "No lunches planned."
                : p.slotCount
                    + " lunch"
                    + (p.slotCount == 1 ? "" : "es")
                    + " at "
                    + rm(b.cap())
                    + " each:  "
                    + dates
                    + (b.remainder() == 0 ? "" : "  (" + b.remainder() + " sen held)")));
    c.gap(4);
    c.put(
        note(
            pretty(p.mode.name())
                + " · "
                + p.minutes
                + " min one way · "
                + names(p.categories)
                + " food · "
                + names(p.tags)
                + " diet"));
    c.gap(14);
    c.put(
        new Banner(
            false,
            "Saving locks the allowance, rent, commute and lunch dates for "
                + month(month)
                + ". Your original food target stays visible for the whole month."));
    Banner problem = new Banner(true);
    c.gap(10);
    c.put(problem);

    JDialog d = new JDialog(desk, "Review monthly plan", Dialog.ModalityType.APPLICATION_MODAL);
    d.getContentPane().setBackground(BG);
    Btn save = primary("Save plan", null);
    Btn back = secondary("Back", d::dispose);
    save.setName("plan.save");
    back.setName("plan.back");
    save.addActionListener(
        e ->
            desk.save(
                d,
                () -> desk.service.savePlan(p),
                new Desk.Outcome() {
                  public void busy(boolean on) {
                    save.setEnabled(!on);
                    back.setEnabled(!on);
                    save.setText(on ? "Saving…" : "Save plan");
                  }

                  public void saved() {
                    d.dispose();
                    desk.finishSetup();
                  }

                  public void invalid(ValidationException ex) {
                    d.dispose();
                    form.showInvalid(ex);
                  }

                  public void failed(String message) {
                    problem.show(message);
                  }
                }));
    Page page = new Page();
    page.setBorder(new EmptyBorder(20, 24, 14, 24));
    page.put(c);
    JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
    south.setBackground(CARD);
    south.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
    south.add(back);
    south.add(save);
    d.setLayout(new BorderLayout());
    d.add(scroll(page));
    d.add(south, BorderLayout.SOUTH);
    d.getRootPane().setDefaultButton(save);
    d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
    int max = Math.max(380, desk.getHeight() - 60);
    d.setSize(540, max);
    for (int i = 0; i < 3; i++) {
      invalidateTree(d.getContentPane());
      d.getContentPane().validate();
    }
    d.setSize(540, Math.min(page.getPreferredSize().height + 110, max));
    invalidateTree(d.getContentPane());
    d.getContentPane().validate();
    d.setLocationRelativeTo(desk);
    d.setVisible(true);
  }

  // ---------------------------------------------------------------- locked view

  private JComponent savedView() {
    Plan p = desk.service.data().plan;
    BudgetService.Budget b = desk.service.budget();
    Page page = new Page();
    page.setBorder(new EmptyBorder(0, 32, 24, 32));
    page.put(
        new Banner(
            false,
            "Plan locked for "
                + month(p.month)
                + ". The original target stays visible so you can compare it with what you spend."));
    page.gap(14);
    Grid metrics = grid(3, 12);
    metrics.add(metric("Allowance", rm(p.allowance), null, INK));
    metrics.add(
        metric(
            "Original food target",
            rm(b.target()),
            b.shortfall() > 0 ? "Commitments exceed the allowance by " + rm(b.shortfall()) + "." : null,
            ACCENT));
    metrics.add(
        metric("Planned lunches", "" + p.slotCount, p.slotCount == 0 ? "No lunches planned." : null, INK));
    page.put(metrics);
    page.gap(16);

    Grid columns = grid(2, 16);
    Col left = card();
    left.put(title("Commitments and preferences"));
    left.gap(10);
    left.put(
        new Dialogs.Rows()
            .add("Rent", rm(p.rent))
            .add("Commute · " + pretty(p.mode.name()), rm(p.commute))
            .add("Travel, one way", p.minutes + " min")
            .add("Food categories", names(p.categories))
            .add("Dietary tags", names(p.tags)));
    left.gap(14);
    left.put(secondary("Budget details", desk::budgetDetails));
    columns.add(left);

    Col right = card();
    right.put(title("Lunch dates"));
    right.gap(10);
    if (p.slotCount == 0) right.put(body("No lunches planned."));
    else {
      Dialogs.Rows rows = new Dialogs.Rows();
      for (int i = 0; i < p.slotCount; i++) {
        LocalDate d = p.slot(i);
        boolean vacant = BudgetService.vacant(desk.service.data(), d, null);
        String status = !vacant ? "Lunch logged" : d.isBefore(today) ? "Passed, no lunch logged" : "Planned";
        rows.add(date(d), status, false, vacant && d.isBefore(today) ? MUTED : INK);
      }
      right.put(rows);
    }
    columns.add(right);
    page.put(columns);
    return page;
  }
}
