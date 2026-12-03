package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.time.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;

/** Screen 1: enter commitments, preferences and lunch dates, check the sum, then lock the plan. */
final class PlanPane extends JPanel {
  private final Desk desk;
  private final LocalDate today;
  private final YearMonth month;
  private final Input allowance = new Input(""),
      rent = new Input(""),
      commute = new Input("0.00"),
      minutes = new Input("");
  private final Field allowanceF = new Field("Allowance (RM)", allowance),
      rentF = new Field("Full rent (RM)", rent),
      commuteF = new Field("Monthly commute cost (RM)", commute),
      minutesF = new Field("One-way travel minutes", minutes);
  private final JComboBox<Plan.Mode> mode = new JComboBox<>(Plan.Mode.values());
  private final String[] foodNames, tagNames;
  private final JCheckBox[] foods, tags;
  private final DayBtn[] days = new DayBtn[32];
  private final Banner banner = new Banner(true);
  private final Banner datesBanner = new Banner(true);
  private final Wrap calc = new Wrap("", 16, Font.BOLD, INK),
      calcDetail = new Wrap("", 14, Font.PLAIN, MUTED);
  private final JLabel selectedDates = label("", 14, Font.BOLD, ACCENT);
  private final Btn review;
  private boolean commuteIsDefault = true;

  PlanPane(Desk desk) {
    this.desk = desk;
    today = desk.service.today();
    month = YearMonth.from(today);
    setOpaque(false);
    setLayout(new BorderLayout());
    if (desk.service.data() != null) {
      foodNames = tagNames = new String[0];
      foods = tags = new JCheckBox[0];
      review = null;
      add(scroll(savedView()));
      return;
    }
    foodNames = distinct(true);
    tagNames = distinct(false);
    foods = choices("Any", foodNames);
    tags = choices("Any", tagNames);
    for (JTextField t : new JTextField[] {allowance, rent, commute, minutes}) {
      t.setColumns(8);
    }
    allowance.setName("plan.allowance");
    rent.setName("plan.rent");
    commute.setName("plan.commute");
    minutes.setName("plan.minutes");
    mode.setName("plan.mode");
    mode.setRenderer(
        new DefaultListCellRenderer() {
          @Override
          public Component getListCellRendererComponent(
              JList<?> l, Object v, int i, boolean sel, boolean foc) {
            return super.getListCellRendererComponent(
                l, pretty(v.toString()), i, sel, foc);
          }
        });
    mode.getAccessibleContext().setAccessibleName("Commute mode");
    mode.setSelectedItem(Plan.Mode.BUS);
    commute.setText("");
    if (desk.demo) {
      allowance.setText("360.00");
      rent.setText("300.00");
      commute.setText("28.00");
      commuteIsDefault = false;
      minutes.setText("35");
      tags[0].setSelected(false);
      for (int i = 1; i < tags.length; i++)
        tags[i].setSelected(tagNames[i - 1].equals("VEGETARIAN"));
    }

    Page page = new Page();
    page.setBorder(new EmptyBorder(4, 28, 18, 28));
    page.put(banner);
    page.gap(8);
    Grid columns = grid(2, 16);
    Col left = new Col();
    left.put(commitmentsCard());
    left.gap(16);
    left.put(preferencesCard());
    columns.add(left);
    columns.add(calendarCard());
    page.put(columns);
    add(scroll(page));

    review = primary("Review plan", this::review);
    review.setName("plan.review");
    add(calcBar(), BorderLayout.SOUTH);

    mode.addActionListener(e -> modeChanged());
    DocumentListener listener =
        new DocumentListener() {
          public void changedUpdate(DocumentEvent e) {
            edited();
          }

          public void insertUpdate(DocumentEvent e) {
            edited();
          }

          public void removeUpdate(DocumentEvent e) {
            edited();
          }
        };
    for (JTextField t : new JTextField[] {allowance, rent, commute, minutes})
      t.getDocument().addDocumentListener(listener);
    commute.getDocument()
        .addDocumentListener(
            new DocumentListener() {
              void typed() {
                if (!settingCommute) commuteIsDefault = false;
              }

              public void changedUpdate(DocumentEvent e) {
                typed();
              }

              public void insertUpdate(DocumentEvent e) {
                typed();
              }

              public void removeUpdate(DocumentEvent e) {
                typed();
              }
            });
    labelForMode();
    refresh();
  }

  private boolean settingCommute;

  // ---------------------------------------------------------------- cards

  private JComponent commitmentsCard() {
    Col c = card();
    c.put(title("Monthly commitments"));
    c.gap(12);
    Grid money = grid(2, 12);
    money.add(allowanceF);
    money.add(rentF);
    c.put(money);
    c.gap(14);
    c.put(new Field("Commute mode", mode));
    c.gap(14);
    Grid travel = grid(2, 12);
    travel.add(commuteF);
    travel.add(minutesF);
    c.put(travel);
    c.gap(8);
    c.put(
        note(
            "Enter full rent and the full monthly pass or expected total fares, including any already"
                + " paid. Walk and cycle default to RM 0.00."));
    return c;
  }

  private JComponent preferencesCard() {
    Col c = card();
    c.put(title("Meal preferences"));
    c.gap(10);
    c.put(caption("Food categories"));
    c.gap(4);
    c.put(checkGrid(foods, 2));
    c.gap(10);
    c.put(caption("Required dietary tags"));
    c.gap(4);
    c.put(checkGrid(tags, 2));
    return c;
  }

  private JComponent calendarCard() {
    Col c = card();
    c.put(title("Lunch dates in " + month(month)));
    c.gap(4);
    c.put(note("Each date is one planned campus lunch. Past dates are unavailable."));
    c.gap(12);
    Grid g = grid(7, 4);
    for (String d : new String[] {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"}) {
      JLabel h = label(d, 12, Font.BOLD, MUTED);
      h.setHorizontalAlignment(SwingConstants.CENTER);
      g.add(h);
    }
    for (int i = 1; i < month.atDay(1).getDayOfWeek().getValue(); i++) g.add(new JLabel());
    for (int i = 1; i <= month.lengthOfMonth(); i++) {
      LocalDate d = month.atDay(i);
      DayBtn b = new DayBtn(i, d.equals(today));
      b.setEnabled(!d.isBefore(today));
      b.setName("plan.day." + i);
      b.setToolTipText(longDate(d));
      b.getAccessibleContext().setAccessibleName(longDate(d));
      b.setSelected(desk.demo && !d.isBefore(today) && (i == 1 || i == 8 || i == 15 || i == 22));
      b.addActionListener(e -> refresh());
      final int day = i;
      bindArrows(b, day);
      days[i] = b;
      g.add(b);
    }
    c.put(g);
    c.gap(12);
    c.put(
        buttons(
            link("Select remaining weekdays", this::selectWeekdays),
            link("Clear dates", this::clearDates)));
    c.gap(10);
    c.put(selectedDates);
    c.gap(8);
    c.put(datesBanner);
    return c;
  }

  private void bindArrows(DayBtn b, int day) {
    int[][] keys = {{KeyEvent.VK_LEFT, -1}, {KeyEvent.VK_RIGHT, 1}, {KeyEvent.VK_UP, -7}, {KeyEvent.VK_DOWN, 7}};
    for (int[] k : keys) {
      String name = "move" + k[0];
      b.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(k[0], 0), name);
      b.getActionMap()
          .put(
              name,
              new AbstractAction() {
                public void actionPerformed(java.awt.event.ActionEvent e) {
                  int to = day + k[1];
                  while (to >= 1 && to <= month.lengthOfMonth() && !days[to].isEnabled()) to += k[1];
                  if (to >= 1 && to <= month.lengthOfMonth()) days[to].requestFocusInWindow();
                }
              });
    }
  }

  private JComponent calcBar() {
    JPanel bar = new JPanel(new BorderLayout(16, 0));
    bar.setOpaque(true);
    bar.setBackground(CARD);
    bar.setBorder(
        new CompoundBorder(new MatteBorder(1, 0, 0, 0, RULE), new EmptyBorder(12, 28, 14, 28)));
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

  // ---------------------------------------------------------------- preference boxes

  private static String[] distinct(boolean categories) {
    MealItem[] items = MealItem.fixtures();
    String[] out = new String[items.length * 3];
    int n = 0;
    for (MealItem m : items) {
      String[] values = categories ? new String[] {m.category()} : m.tags().split(",");
      for (String v : values) {
        boolean seen = false;
        for (int i = 0; i < n; i++) seen |= out[i].equals(v);
        if (!seen && !v.isBlank() && !v.equals("?")) out[n++] = v;
      }
    }
    return java.util.Arrays.copyOf(out, n);
  }

  private static JCheckBox[] choices(String any, String[] names) {
    JCheckBox[] boxes = new JCheckBox[names.length + 1];
    boxes[0] = check(any);
    boxes[0].setSelected(true);
    for (int i = 0; i < names.length; i++) boxes[i + 1] = check(pretty(names[i]));
    return boxes;
  }

  private JPanel checkGrid(JCheckBox[] boxes, int cols) {
    Grid grid = grid(cols, 4);
    for (JCheckBox b : boxes) {
      grid.add(b);
      b.addActionListener(
          e -> {
            if (b == boxes[0] && b.isSelected())
              for (int j = 1; j < boxes.length; j++) boxes[j].setSelected(false);
            if (b != boxes[0] && b.isSelected()) boxes[0].setSelected(false);
            boolean any = false;
            for (JCheckBox c : boxes) any |= c.isSelected();
            if (!any) boxes[0].setSelected(true);
            refresh();
          });
    }
    return grid;
  }

  private static String selected(JCheckBox[] boxes, String[] names) {
    StringBuilder s = new StringBuilder();
    for (int i = 1; i < boxes.length; i++)
      if (boxes[i].isSelected()) {
        if (s.length() > 0) s.append(',');
        s.append(names[i - 1]);
      }
    return s.length() == 0 ? "ANY" : s.toString();
  }

  // ---------------------------------------------------------------- behaviour

  private void modeChanged() {
    Plan.Mode m = (Plan.Mode) mode.getSelectedItem();
    boolean free = m == Plan.Mode.WALK || m == Plan.Mode.CYCLE;
    if (free && (commute.getText().isBlank() || commuteIsDefault)) setCommute("0.00", true);
    else if (!free && commuteIsDefault) setCommute("", true);
    labelForMode();
    refresh();
  }

  private void setCommute(String text, boolean isDefault) {
    settingCommute = true;
    commute.setText(text);
    settingCommute = false;
    commuteIsDefault = isDefault;
  }

  private void labelForMode() {
    Plan.Mode m = (Plan.Mode) mode.getSelectedItem();
    commuteF.setTitle(
        switch (m) {
          case WALK, CYCLE -> "Monthly commute cost (RM)";
          case BUS -> "Monthly bus cost (RM)";
          case RAIL -> "Monthly rail cost (RM)";
          case CAR -> "Monthly car cost (RM)";
        });
  }

  private void edited() {
    allowanceF.clear();
    rentF.clear();
    commuteF.clear();
    minutesF.clear();
    banner.hideMessage();
    refresh();
  }

  private void selectWeekdays() {
    for (int i = 1; i <= month.lengthOfMonth(); i++) {
      DayOfWeek w = month.atDay(i).getDayOfWeek();
      if (days[i].isEnabled())
        days[i].setSelected(w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY);
    }
    refresh();
  }

  private void clearDates() {
    for (int i = 1; i <= month.lengthOfMonth(); i++) days[i].setSelected(false);
    refresh();
  }

  private int dateCount() {
    int n = 0;
    for (DayBtn d : days) if (d != null && d.isSelected()) n++;
    return n;
  }

  /** Reads the form. With {@code show} set, every bad field is marked at once. */
  private Plan collect(boolean show) {
    boolean ok = true;
    Field first = null;
    long a = 0, r = 0, c = 0;
    int m = 0;
    Object[][] amounts = {{allowance, allowanceF}, {rent, rentF}, {commute, commuteF}};
    String[] names = {"Allowance", "Rent", "Commute cost"};
    long[] values = new long[3];
    for (int i = 0; i < 3; i++) {
      Input in = (Input) amounts[i][0];
      Field f = (Field) amounts[i][1];
      try {
        if (in.getText().isBlank())
          throw new ValidationException(names[i], "Required. Enter an RM amount, or 0.00 if none.");
        values[i] = Money.parse(in.getText(), names[i]);
      } catch (ValidationException ex) {
        ok = false;
        if (show) f.fail(ex.getMessage());
        if (first == null) first = f;
      }
    }
    a = values[0];
    r = values[1];
    c = values[2];
    try {
      String raw = minutes.getText().strip();
      if (raw.isEmpty())
        throw new ValidationException("Minutes", "Required. Enter whole minutes from 0 to 1,440.");
      if (!raw.matches("[0-9]{1,6}"))
        throw new ValidationException("Minutes", "Enter whole minutes from 0 to 1,440.");
      m = Integer.parseInt(raw);
      if (m > 1440) throw new ValidationException("Minutes", "Enter whole minutes from 0 to 1,440.");
    } catch (ValidationException ex) {
      ok = false;
      if (show) minutesF.fail(ex.getMessage());
      if (first == null) first = minutesF;
    }
    if (!ok) {
      if (show && first != null) {
        banner.show("Some fields need attention. Fix the marked fields, then review again.");
        first.control.requestFocusInWindow();
      }
      return null;
    }
    LocalDate[] slots = new LocalDate[month.lengthOfMonth()];
    int n = 0;
    for (int i = 1; i < days.length; i++)
      if (days[i] != null && days[i].isSelected()) slots[n++] = month.atDay(i);
    try {
      return new Plan(
          month,
          a,
          r,
          (Plan.Mode) mode.getSelectedItem(),
          c,
          m,
          selected(foods, foodNames),
          selected(tags, tagNames),
          slots,
          n,
          today.getDayOfMonth() == 1);
    } catch (ValidationException ex) {
      if (show) showInvalid(ex);
      return null;
    }
  }

  private void showInvalid(ValidationException ex) {
    Field f =
        switch (ex.field) {
          case "Allowance" -> allowanceF;
          case "Rent" -> rentF;
          case "Commute cost" -> commuteF;
          case "Minutes" -> minutesF;
          default -> null;
        };
    if (f != null) {
      f.fail(ex.getMessage());
      f.control.requestFocusInWindow();
    } else if (ex.field.equals("Dates")) {
      datesBanner.show(ex.getMessage());
      days[Math.max(1, today.getDayOfMonth())].requestFocusInWindow();
    }
    banner.show(ex.getMessage());
  }

  private void refresh() {
    int count = dateCount();
    selectedDates.setText(
        count == 0 ? "No lunches planned." : count + " campus lunch" + (count == 1 ? "" : "es") + " selected");
    datesBanner.hideMessage();
    Plan p = collect(false);
    if (p == null) {
      calc.setText("Enter allowance, rent, commute cost and travel time to see your food budget.");
      calc.setForeground(MUTED);
      calcDetail.setText(
          "Saving locks the allowance, rent, commute and lunch dates for " + month(month) + ".");
      return;
    }
    BudgetService.Budget b = BudgetService.calculate(new MonthData(p), today);
    long left = p.allowance - p.rent - p.commute;
    calc.setForeground(b.shortfall() > 0 ? BAD : INK);
    calc.setText(
        rm(p.allowance)
            + " − "
            + rm(p.rent)
            + " − "
            + rm(p.commute)
            + " = "
            + rm(left)
            + (b.shortfall() > 0 ? "" : " for food"));
    String line;
    if (b.shortfall() > 0)
      line = "Commitments exceed the allowance by " + rm(b.shortfall()) + ". Food target " + rm(b.target()) + ".";
    else if (b.remaining() == 0) line = "No lunches planned. Food target " + rm(b.target()) + ".";
    else
      line =
          b.remaining()
              + " lunch"
              + (b.remaining() == 1 ? "" : "es")
              + " at "
              + rm(b.cap())
              + " each"
              + (b.remainder() == 0 ? "." : ", with " + b.remainder() + " sen held for later.");
    calcDetail.setText(line + "  Saving locks this plan for " + month(month) + ".");
    invalidateTree(calc.getParent());
    calc.getParent().revalidate();
  }

  private void review() {
    banner.hideMessage();
    Plan p = collect(true);
    if (p == null) return;
    BudgetService.Budget b = BudgetService.calculate(new MonthData(p), today);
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
            .add("Original food target", rm(b.target()), true, ACCENT);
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
    c.put(new Banner(false, "Saving locks the allowance, rent, commute and lunch dates for "
        + month(month) + ". Your original food target stays visible for the whole month."));
    Banner problem = new Banner(true);
    c.gap(10);
    c.put(problem);

    JDialog d = new JDialog(SwingUtilities.getWindowAncestor(this), "Review monthly plan", Dialog.ModalityType.APPLICATION_MODAL);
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
                    desk.showPage(Desk.FINDER);
                  }

                  public void invalid(ValidationException ex) {
                    d.dispose();
                    showInvalid(ex);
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
    page.setBorder(new EmptyBorder(4, 28, 24, 28));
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
