package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.border.*;

/** The month's plan: commitments, lunch dates and how the food budget is worked out. */
final class PlanPane extends JPanel {
  private final Desk desk;
  private final LocalDate today;
  private final YearMonth month;
  private PlanForm form;
  private final Wrap calc = new Wrap("", 15, Font.BOLD, INK),
      calcDetail = new Wrap("", 13, Font.PLAIN, MUTED);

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
    page.setBorder(new EmptyBorder(4, 32, 20, 32));
    page.put(Kit.pageHead("Set up " + month(java.time.YearMonth.from(desk.service.today())), "Monthly plan"));
    page.gap(16);
    page.put(form.banner());
    page.gap(8);
    Grid kpis = adaptiveGrid(3, 200, 16);
    kpis.add(allowanceKpi);
    kpis.add(poolKpi);
    kpis.add(capKpi);
    page.put(kpis);
    page.gap(16);
    Grid columns = adaptiveGrid(2, 380, 16);
    columns.add(form.commitmentsAndPreferencesCard());
    columns.add(form.calendarCard());
    page.put(columns);
    add(scroll(page));
    Btn save = primary("Save plan", null);
    save.setName("plan.review");
    save.addActionListener(e -> save(desk, form, save));
    add(calcBar(save), BorderLayout.SOUTH);
    form.onChange(this::refresh);
    refresh();
  }

  /** A summary figure that updates as the form changes. */
  private static final class Kpi extends Card {
    private final JLabel value = label("—", 26, HEAVY, INK);
    private final Wrap detail = new Wrap("", 13, Font.PLAIN, MUTED);

    private final boolean hero;

    Kpi(String name, boolean hero) {
      super(CARD, RULE, 18, 20, true);
      this.hero = hero;
      put(caption(name));
      gap(8);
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

  private final Kpi allowanceKpi = new Kpi("Monthly allowance", false),
      poolKpi = new Kpi("Food budget", true),
      capKpi = new Kpi("Per lunch", false);

  private JComponent calcBar(Btn save) {
    JPanel bar = new JPanel(new BorderLayout(16, 8)) {
      @Override
      public Insets getInsets() {
        int w = getWidth();
        int side = w < PHONE ? 16 : w < TABLET ? 24 : 32;
        return new Insets(12, side, 14, side);
      }
    };
    bar.setOpaque(true);
    bar.setBackground(CARD);
    bar.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
    Col text = new Col();
    text.put(caption("Your food budget"));
    text.gap(3);
    text.put(calc);
    text.gap(2);
    text.put(calcDetail);
    bar.add(text);
    JPanel east = new JPanel(new BorderLayout());
    east.setOpaque(false);
    east.add(save, BorderLayout.SOUTH);
    bar.add(east, BorderLayout.EAST);
    return bar;
  }

  private void refresh() {
    PlanForm.Preview p = form.preview();
    if (p == null) {
      allowanceKpi.set("—", "Enter your allowance.", MUTED);
      poolKpi.set("—", "Allowance minus rent and commute.", MUTED);
      capKpi.set("—", "Needs a food budget and lunch dates.", MUTED);
      calc.setText("Enter your allowance, rent and commute cost to see your food budget.");
      calc.setForeground(MUTED);
      calcDetail.setText("Saving locks the food budget for " + month(month) + ".");
      return;
    }
    allowanceKpi.set(rm(p.plan().allowance), "Before rent and commute.", INK);
    poolKpi.set(
        rm(p.budget().target()),
        p.bad() ? "Commitments exceed the allowance by " + rm(p.budget().shortfall()) + "." : "Left for food after rent and commute.",
        p.bad() ? BAD : INK);
    capKpi.set(
        p.budget().remaining() == 0 ? "—" : rm(p.budget().cap()),
        p.budget().remaining() == 0 ? "No lunch dates chosen." : "across " + p.budget().remaining() + " lunch" + (p.budget().remaining() == 1 ? "" : "es"),
        p.budget().remaining() == 0 ? MUTED : Theme.OK_FG);
    calc.setForeground(p.bad() ? BAD : INK);
    calc.setText(p.line());
    calcDetail.setText(p.detail() + "  Saving locks the food budget for " + month(month) + ".");
    invalidateTree(calc.getParent());
    calc.getParent().revalidate();
  }

  /**
   * Saves the first plan of the month in one step. The live summary already shows the sum, so
   * there is no separate review window.
   */
  static void save(Desk desk, PlanForm form, Btn button) {
    form.banner().hideMessage();
    Plan p = form.collect(true);
    if (p == null) return;
    String label = button.getText();
    desk.save(
        desk,
        () -> desk.service.savePlan(p, desk.profile()),
        new Desk.Outcome() {
          public void busy(boolean on) {
            button.setEnabled(!on);
            button.setText(on ? "Saving…" : label);
          }

          public void saved() {
            desk.finishSetup();
            BudgetService.Budget b = desk.service.budget();
            Toast.show(
                desk,
                "Plan saved for " + month(p.month),
                b.remaining() == 0
                    ? "Food budget " + rm(b.target()) + "."
                    : "Food budget " + rm(b.target()) + " · " + rm(b.cap()) + " per lunch across " + b.remaining() + " lunch" + (b.remaining() == 1 ? "" : "es") + ".");
          }

          public void invalid(ValidationException ex) {
            form.showInvalid(ex);
          }

          public void failed(String message) {
            form.banner().show(message);
          }
        });
  }

  // ---------------------------------------------------------------- saved view

  private JComponent savedView() {
    MonthData data = desk.service.data();
    Plan p = data.plan;
    BudgetService.Budget b = desk.service.budget();
    Page page = new Page();
    page.setBorder(new EmptyBorder(4, 32, 28, 32));

    Btn edit = primary("Edit plan", desk::openProfile);
    edit.setName("plan.edit");
    edit.setToolTipText("Change commitments, preferences and lunch dates");
    page.put(Kit.pageHead(month(p.month) + " · food budget locked when you saved", "Monthly plan", edit));
    page.gap(20);

    Grid metrics = adaptiveGrid(4, 200, 16);
    metrics.add(metric("Allowance", rm(p.allowance), "this month", INK));
    metrics.add(metric("Rent and commute", rm(p.rent + p.commute), "Rent " + rm(p.rent) + " · " + pretty(p.mode.name()) + " " + rm(p.commute), INK));
    Col target =
        metric(
            "Food budget",
            rm(b.target()),
            b.shortfall() > 0 ? "Commitments exceed the allowance by " + rm(b.shortfall()) + "." : "Locked when you saved the plan",
            b.shortfall() > 0 ? BAD : INK);
    metrics.add(target);
    int logged = 0;
    for (int i = 0; i < p.slotCount; i++) if (!BudgetService.vacant(data, p.slot(i), null)) logged++;
    metrics.add(metric("Lunch dates", "" + p.slotCount, p.slotCount == 0 ? "No lunch dates chosen." : logged + " logged · " + b.remaining() + " still to come", INK));
    page.put(metrics);
    page.gap(16);

    Grid columns = adaptiveGrid(2, 380, 16);
    columns.add(calendar(data, p));
    Col right = new Col();
    Col prefs = card();
    prefs.put(title("Commitments and preferences"));
    prefs.gap(10);
    prefs.put(
        new Dialogs.Rows()
            .add("Rent", rm(p.rent))
            .add("Commute · " + pretty(p.mode.name()), rm(p.commute))
            .add("Food types", names(p.categories).replace("Any", "Any food"))
            .add("Dietary needs", names(p.tags).replace("Any", "None")));
    right.put(prefs);
    right.gap(16);
    Col details = card();
    details.setName("plan.details");
    details.put(Details.content(desk.service, true));
    right.put(details);
    columns.add(right);
    page.put(columns);
    return page;
  }

  /** The month as a calendar: logged, planned, missed and today at a glance. */
  private JComponent calendar(MonthData data, Plan p) {
    Col c = card();
    c.setName("plan.calendar");
    c.put(title("Lunch dates"));
    c.gap(4);
    c.put(note("Each marked day is one planned campus lunch."));
    c.gap(14);
    JPanel grid = new JPanel(new GridLayout(0, 7, 6, 6));
    grid.setOpaque(false);
    for (String d : new String[] {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"}) {
      JLabel h = label(d, 12, Font.BOLD, MUTED);
      h.setHorizontalAlignment(SwingConstants.CENTER);
      grid.add(h);
    }
    for (int i = 1; i < p.month.atDay(1).getDayOfWeek().getValue(); i++) grid.add(new JLabel());
    for (int i = 1; i <= p.month.lengthOfMonth(); i++) {
      LocalDate d = p.month.atDay(i);
      int state = !p.hasSlot(d) ? 0 : !BudgetService.vacant(data, d, null) ? 1 : d.isBefore(today) ? 3 : 2;
      grid.add(new Day(i, state, d.equals(today), longDate(d) + switch (state) {
        case 1 -> ": lunch logged";
        case 2 -> ": planned lunch";
        case 3 -> ": planned, nothing logged";
        default -> "";
      }));
    }
    grid.setAlignmentX(Component.LEFT_ALIGNMENT);
    grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
    c.put(grid);
    c.gap(14);
    JPanel legend = new JPanel(new WrapLayout(FlowLayout.LEFT, 14, 6));
    legend.setOpaque(false);
    legend.setBorder(new EmptyBorder(-6, -14, -6, 0));
    legend.add(key("Logged", 1));
    legend.add(key("Planned", 2));
    legend.add(key("Missed", 3));
    legend.add(key("Today", 4));
    legend.setAlignmentX(Component.LEFT_ALIGNMENT);
    c.put(legend);
    return c;
  }

  private static JLabel key(String text, int state) {
    JLabel l = label(text, 12, MEDIUM, INK);
    l.setIcon(
        new Icon() {
          public int getIconWidth() {
            return 14;
          }

          public int getIconHeight() {
            return 14;
          }

          public void paintIcon(Component comp, Graphics gr, int x, int y) {
            Graphics2D g = (Graphics2D) gr.create();
            smooth(g);
            Day.paintMark(g, x, y, 14, 14, state, state == 4);
            g.dispose();
          }
        });
    l.setIconTextGap(6);
    return l;
  }

  /** One calendar day. */
  private static final class Day extends JPanel {
    private final int day, state;
    private final boolean today;

    Day(int day, int state, boolean today, String tip) {
      super(null);
      setOpaque(false);
      this.day = day;
      this.state = state;
      this.today = today;
      setToolTipText(tip);
      getAccessibleContext().setAccessibleName(tip);
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(34, 38);
    }

    static void paintMark(Graphics2D g, int x, int y, int w, int h, int state, boolean today) {
      switch (state) {
        case 1 -> {
          g.setColor(Theme.PRIMARY);
          g.fillRoundRect(x, y, w - 1, h - 1, 10, 10);
        }
        case 2 -> {
          g.setColor(Theme.MINT);
          g.fillRoundRect(x, y, w - 1, h - 1, 10, 10);
        }
        case 3 -> {
          g.setColor(Theme.SUBTLE);
          g.fillRoundRect(x, y, w - 1, h - 1, 8, 8);
          g.setColor(Theme.OUTLINE);
          g.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[] {3f, 2f}, 0f));
          g.drawRoundRect(x, y, w - 1, h - 1, 8, 8);
          g.setStroke(new BasicStroke(1f));
        }
        default -> {}
      }
      if (today) {
        g.setColor(Theme.PRIMARY);
        g.setStroke(new BasicStroke(1.8f));
        g.drawRoundRect(x + 1, y + 1, w - 3, h - 3, 8, 8);
        g.setStroke(new BasicStroke(1f));
      }
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      smooth(g);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      int w = getWidth(), h = getHeight();
      paintMark(g, 0, 0, w, h, state, today);
      g.setFont(sans(13, state == 0 ? Font.PLAIN : Font.BOLD));
      FontMetrics fm = g.getFontMetrics();
      String t = String.valueOf(day);
      g.setColor(state == 1 ? Color.WHITE : state == 3 ? MUTED : INK);
      int ty = state == 1 ? h / 2 - 2 : (h - fm.getHeight()) / 2 + fm.getAscent();
      g.drawString(t, (w - fm.stringWidth(t)) / 2, ty);
      if (state == 1) {
        Graphics2D c = (Graphics2D) g.create();
        c.translate((w - 12) / 2, h / 2);
        Icons.paint(c, Icons.CHECK, 12, Theme.MINT);
        c.dispose();
      }
      g.dispose();
    }
  }
}
