package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.time.*;
import javax.swing.*;
import javax.swing.event.*;

/**
 * The monthly-plan inputs and their validation. The full Plan screen and the onboarding steps
 * both use it, so there is one place that reads the form.
 */
final class PlanForm {
  /** What the student will get, shown before anything is saved. */
  record Preview(Plan plan, BudgetService.Budget budget, String line, String detail, boolean bad) {}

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
  private final JComboBox<Plan.Mode> mode = combo(new JComboBox<>(Plan.Mode.values()));
  private final String[] foodNames, tagNames;
  private final Chip[] foods, tags;
  private final DayBtn[] days = new DayBtn[32];
  private final Banner banner = new Banner(true);
  private final Banner datesBanner = new Banner(true);
  private final JLabel selectedDates = label("", 14, Font.BOLD, INK);
  private boolean commuteIsDefault = true, settingCommute;
  private Runnable changed = () -> {};

  PlanForm(Desk desk) {
    this.desk = desk;
    today = desk.service.today();
    month = YearMonth.from(today);
    foodNames = distinct(true);
    tagNames = distinct(false);
    foods = choices("Any", foodNames);
    tags = choices("Any", tagNames);
    for (int i = 0; i < foods.length; i++) foods[i].setName("plan.food." + (i == 0 ? "ANY" : foodNames[i - 1]));
    for (int i = 0; i < tags.length; i++) tags[i].setName("plan.tag." + (i == 0 ? "ANY" : tagNames[i - 1]));
    allowance.setName("plan.allowance");
    rent.setName("plan.rent");
    commute.setName("plan.commute");
    minutes.setName("plan.minutes");
    mode.setName("plan.mode");
    mode.setRenderer(new ComboRenderer(v -> pretty(v.toString())));
    mode.getAccessibleContext().setAccessibleName("Commute mode");
    mode.setSelectedItem(Plan.Mode.BUS);
    commute.setText("");
    buildDays();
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
    for (JTextField t : new JTextField[] {allowance, rent, commute, minutes}) {
      t.setColumns(8);
      t.getDocument().addDocumentListener(listener);
    }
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
    updateDateText();
    if (desk.demo) fillDemo();
  }

  /** Aina's December from the specification, for walkthroughs. */
  void fillDemo() {
    mode.setSelectedItem(Plan.Mode.BUS);
    allowance.setText("360.00");
    rent.setText("300.00");
    commute.setText("28.00");
    commuteIsDefault = false;
    minutes.setText("35");
    tags[0].setSelected(false);
    for (int i = 1; i < tags.length; i++) tags[i].setSelected(tagNames[i - 1].equals("VEGETARIAN"));
    for (int i = 1; i <= month.lengthOfMonth(); i++)
      days[i].setSelected(days[i].isEnabled() && (i == 1 || i == 8 || i == 15 || i == 22));
    edited();
  }

  void onChange(Runnable r) {
    changed = r;
  }

  Banner banner() {
    return banner;
  }

  YearMonth yearMonth() {
    return month;
  }

  // ---------------------------------------------------------------- cards

  Col commitmentsContent() {
    Col c = new Col();
    c.put(title("Commitments and commute"));
    c.gap(14);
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
    c.gap(10);
    c.put(
        note(
            "Enter full rent and the full monthly pass or expected total fares, including any"
                + " already paid. Walk and cycle default to RM 0.00."));
    return c;
  }

  Col preferencesContent() {
    Col c = new Col();
    c.put(title("Meal preferences"));
    c.gap(12);
    c.put(caption("Food categories"));
    c.gap(6);
    c.put(chips(foods));
    c.gap(10);
    c.put(caption("Required dietary tags"));
    c.gap(6);
    c.put(chips(tags));
    return c;
  }

  Col calendarContent() {
    Col c = new Col();
    c.put(title("Lunch dates in " + month(month)));
    c.gap(4);
    c.put(note("Each date is one planned campus lunch. Past dates are unavailable."));
    c.gap(14);
    Grid g = grid(7, 4);
    for (String d : new String[] {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"}) {
      JLabel h = label(d, 12, Font.BOLD, MUTED);
      h.setHorizontalAlignment(SwingConstants.CENTER);
      g.add(h);
    }
    for (int i = 1; i < month.atDay(1).getDayOfWeek().getValue(); i++) g.add(new JLabel());
    for (int i = 1; i <= month.lengthOfMonth(); i++) g.add(days[i]);
    c.put(g);
    c.gap(12);
    c.put(buttons(link("All weekdays", this::selectWeekdays), link("Clear dates", this::clearDates)));
    c.gap(10);
    c.put(selectedDates);
    c.gap(8);
    c.put(datesBanner);
    return c;
  }

  private static Col inCard(Col... parts) {
    Col card = card();
    for (int i = 0; i < parts.length; i++) {
      if (i > 0) card.gap(20);
      card.put(parts[i]);
    }
    return card;
  }

  /** Commitments, commute and pill preferences in one card. */
  JComponent commitmentsAndPreferencesCard() {
    return inCard(commitmentsContent(), preferencesContent());
  }

  JComponent calendarCard() {
    return inCard(calendarContent());
  }

  private void buildDays() {
    for (int i = 1; i <= month.lengthOfMonth(); i++) {
      LocalDate d = month.atDay(i);
      DayBtn b = new DayBtn(i, d.equals(today));
      b.setEnabled(!d.isBefore(today));
      b.setName("plan.day." + i);
      b.setToolTipText(longDate(d));
      b.getAccessibleContext().setAccessibleName(longDate(d));
      b.addActionListener(e -> edited());
      bindArrows(b, i);
      days[i] = b;
    }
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

  private static Chip[] choices(String any, String[] names) {
    Chip[] boxes = new Chip[names.length + 1];
    boxes[0] = new Chip(any);
    boxes[0].setSelected(true);
    for (int i = 0; i < names.length; i++) boxes[i + 1] = new Chip(pretty(names[i]));
    return boxes;
  }

  private JPanel chips(Chip[] boxes) {
    for (Chip b : boxes)
      b.addActionListener(
          e -> {
            if (b == boxes[0] && b.isSelected())
              for (int j = 1; j < boxes.length; j++) boxes[j].setSelected(false);
            if (b != boxes[0] && b.isSelected()) boxes[0].setSelected(false);
            boolean any = false;
            for (Chip c : boxes) any |= c.isSelected();
            if (!any) boxes[0].setSelected(true);
            edited();
          });
    return wrap(boxes);
  }

  private static String selected(AbstractButton[] boxes, String[] names) {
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
    edited();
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
    datesBanner.hideMessage();
    updateDateText();
    changed.run();
  }

  private void updateDateText() {
    int count = dateCount();
    selectedDates.setText(
        count == 0 ? "No lunches planned." : count + " campus lunch" + (count == 1 ? "" : "es") + " selected");
  }

  private void selectWeekdays() {
    for (int i = 1; i <= month.lengthOfMonth(); i++) {
      DayOfWeek w = month.atDay(i).getDayOfWeek();
      if (days[i].isEnabled()) days[i].setSelected(w != DayOfWeek.SATURDAY && w != DayOfWeek.SUNDAY);
    }
    edited();
  }

  private void clearDates() {
    for (int i = 1; i <= month.lengthOfMonth(); i++) days[i].setSelected(false);
    edited();
  }

  int dateCount() {
    int n = 0;
    for (DayBtn d : days) if (d != null && d.isSelected()) n++;
    return n;
  }

  String preferenceText() {
    return names(selected(foods, foodNames)).replace("Any", "Any category")
        + "  ·  "
        + names(selected(tags, tagNames)).replace("Any", "Any")
        + " diet";
  }

  // ---------------------------------------------------------------- validation

  private long amount(Input in, Field f, String name, boolean show) throws ValidationException {
    try {
      if (in.getText().isBlank())
        throw new ValidationException(name, "Required. Enter an RM amount, or 0.00 if none.");
      return Money.parse(in.getText(), name);
    } catch (ValidationException ex) {
      if (show) f.fail(ex.getMessage());
      throw ex;
    }
  }

  private int travelMinutes(boolean show) throws ValidationException {
    String raw = minutes.getText().strip();
    try {
      if (raw.isEmpty())
        throw new ValidationException("Minutes", "Required. Enter whole minutes from 0 to 1,440.");
      if (!raw.matches("[0-9]{1,6}") || Integer.parseInt(raw) > 1440)
        throw new ValidationException("Minutes", "Enter whole minutes from 0 to 1,440.");
      return Integer.parseInt(raw);
    } catch (ValidationException ex) {
      if (show) minutesF.fail(ex.getMessage());
      throw ex;
    }
  }

  /** Checks only the four commitment fields (onboarding step 2). Marks every bad field. */
  boolean checkCommitments(boolean show) {
    Field first = null;
    Object[][] checks = {{allowance, allowanceF, "Allowance"}, {rent, rentF, "Rent"}, {commute, commuteF, "Commute cost"}};
    for (Object[] c : checks) {
      try {
        amount((Input) c[0], (Field) c[1], (String) c[2], show);
      } catch (ValidationException ex) {
        if (first == null) first = (Field) c[1];
      }
    }
    try {
      travelMinutes(show);
    } catch (ValidationException ex) {
      if (first == null) first = minutesF;
    }
    if (first != null && show) {
      banner.show("Some fields need attention. Fix the marked fields, then continue.");
      first.control.requestFocusInWindow();
    }
    return first == null;
  }

  /** Reads the whole form. With {@code show} set, every bad field is marked at once. */
  Plan collect(boolean show) {
    if (!checkCommitments(show)) return null;
    try {
      LocalDate[] slots = new LocalDate[month.lengthOfMonth()];
      int n = 0;
      for (int i = 1; i < days.length; i++)
        if (days[i] != null && days[i].isSelected()) slots[n++] = month.atDay(i);
      return new Plan(
          month,
          Money.parse(allowance.getText(), "Allowance"),
          Money.parse(rent.getText(), "Rent"),
          (Plan.Mode) mode.getSelectedItem(),
          Money.parse(commute.getText(), "Commute cost"),
          Integer.parseInt(minutes.getText().strip()),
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

  void showInvalid(ValidationException ex) {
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

  /** The sum and what it means, or null while the form is incomplete. */
  Preview preview() {
    Plan p = collect(false);
    if (p == null) return null;
    BudgetService.Budget b = BudgetService.calculate(new MonthData(p), today);
    long left = p.allowance - p.rent - p.commute;
    String line =
        rm(p.allowance) + " − " + rm(p.rent) + " − " + rm(p.commute) + " = " + rm(left) + (b.shortfall() > 0 ? "" : " for food");
    String detail;
    if (b.shortfall() > 0)
      detail = "Commitments exceed the allowance by " + rm(b.shortfall()) + ". Food target " + rm(b.target()) + ".";
    else if (b.remaining() == 0) detail = "No lunches planned. Food target " + rm(b.target()) + ".";
    else
      detail =
          b.remaining()
              + " lunch"
              + (b.remaining() == 1 ? "" : "es")
              + " at "
              + rm(b.cap())
              + " each"
              + (b.remainder() == 0 ? "." : ", with " + b.remainder() + " sen held for later.");
    return new Preview(p, b, line, detail, b.shortfall() > 0);
  }
}
