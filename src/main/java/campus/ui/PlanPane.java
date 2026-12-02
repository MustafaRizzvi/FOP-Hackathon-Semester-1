package campus.ui;

import static campus.model.Money.rm;
import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.event.*;

final class PlanPane extends JPanel {
  private final Desk desk;
  private final LocalDate today;
  private final YearMonth month;
  private final JTextField allowance = input(""),
      rent = input(""),
      commute = input("0.00"),
      minutes = input("");
  private final JLabel commuteCaption = label("", 13, MUTED);
  private final JComboBox<Plan.Mode> mode = new JComboBox<>(Plan.Mode.values());
  private final JCheckBox[] foods = choices("Any", "Rice", "Wrap", "Fruit", "Noodles"),
      tags = choices("Any", "Vegetarian", "Omnivore");
  private final JToggleButton[] dates = new JToggleButton[32];
  private final JTextArea preview = note("");
  private final JPanel calendar = card();
  private final JLabel selectedDates = label("", 14, PINE);

  PlanPane(Desk desk) {
    this.desk = desk;
    today = desk.service.today();
    month = YearMonth.from(today);
    setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
    setOpaque(false);
    if (desk.service.data() != null) {
      saved();
      return;
    }
    if (desk.demo) {
      allowance.setText("360.00");
      rent.setText("300.00");
      mode.setSelectedItem(Plan.Mode.BUS);
      commute.setText("28.00");
      minutes.setText("35");
      tags[0].setSelected(false);
      tags[1].setSelected(true);
    }
    JPanel columns = grid(2, 16);
    JPanel left = card();
    Style.add(left, heading("Monthly commitments"));
    gap(left, 12);
    JPanel money = grid(2, 10);
    money.add(field("Allowance (RM)", allowance));
    money.add(field("Full rent (RM)", rent));
    Style.add(left, money);
    gap(left, 13);
    Style.add(left, field("Commute mode", mode));
    gap(left, 12);
    JPanel travel = grid(2, 10);
    JPanel commuteInput = buildCommuteInput();
    travel.add(commuteInput);
    travel.add(field("One-way minutes", minutes));
    Style.add(left, travel);
    gap(left, 10);
    Style.add(left, note("Include rent and fares already paid this month."));
    gap(left, 14);
    Style.add(left, heading("Meal preferences"));
    gap(left, 8);
    Style.add(left, label("Food categories", 13, MUTED));
    Style.add(left, checkGrid(foods, 3));
    gap(left, 6);
    Style.add(left, label("Required dietary tags", 13, MUTED));
    Style.add(left, checkGrid(tags, 2));
    columns.add(left);
    buildCalendar();
    columns.add(calendar);
    Style.add(this, columns);
    gap(this, 12);
    JPanel footer = card();
    Style.add(footer, preview);
    gap(footer, 8);
    Style.add(footer, button("Review monthly plan", true, this::review));
    Style.add(this, footer);
    mode.addActionListener(
        e -> {
          Plan.Mode m = (Plan.Mode) mode.getSelectedItem();
          commute.setText(m == Plan.Mode.WALK || m == Plan.Mode.CYCLE ? "0.00" : "");
          updateCommuteDescription();
          update();
        });
    updateCommuteDescription();
    DocumentListener listener =
        new DocumentListener() {
          public void changedUpdate(DocumentEvent e) {
            update();
          }

          public void insertUpdate(DocumentEvent e) {
            update();
          }

          public void removeUpdate(DocumentEvent e) {
            update();
          }
        };
    for (JTextField t : new JTextField[] {allowance, rent, commute, minutes})
      t.getDocument().addDocumentListener(listener);
    update();
  }

  private JPanel buildCommuteInput() {
    JPanel wrapper = panel(new BorderLayout(0, 5));
    commuteCaption.setLabelFor(commute);
    wrapper.add(commuteCaption, BorderLayout.NORTH);
    wrapper.add(commute);
    return wrapper;
  }

  private void updateCommuteDescription() {
    Plan.Mode selectedMode = (Plan.Mode) mode.getSelectedItem();
    String description =
        switch (selectedMode) {
          case BUS -> "Monthly bus pass / fares (RM)";
          case RAIL -> "Monthly rail pass / fares (RM)";
          case CAR -> "Monthly car commute cost (RM)";
          case CYCLE -> "Monthly cycle cost (RM)";
          case WALK -> "Monthly walk cost (RM)";
        };
    commuteCaption.setText(description);
    commuteCaption.getAccessibleContext().setAccessibleName(description);
    commute.getAccessibleContext().setAccessibleName(description);
  }

  private static JCheckBox[] choices(String... names) {
    JCheckBox[] boxes = new JCheckBox[names.length];
    for (int i = 0; i < boxes.length; i++) {
      boxes[i] = new JCheckBox(names[i], i == 0);
      boxes[i].setOpaque(false);
    }
    return boxes;
  }

  private JPanel checkGrid(JCheckBox[] boxes, int cols) {
    JPanel grid = grid(cols, 0);
    for (JCheckBox b : boxes) {
      grid.add(b);
      b.addActionListener(
          e -> {
            if (b == boxes[0] && b.isSelected()) {
              for (int j = 1; j < boxes.length; j++) boxes[j].setSelected(false);
            }
            if (b != boxes[0] && b.isSelected()) boxes[0].setSelected(false);
            boolean any = false;
            for (JCheckBox c : boxes) any |= c.isSelected();
            if (!any) boxes[0].setSelected(true);
            update();
          });
    }
    return grid;
  }

  private static String selected(JCheckBox[] boxes) {
    StringBuilder s = new StringBuilder();
    for (JCheckBox b : boxes)
      if (b.isSelected()) {
        if (s.length() > 0) s.append(',');
        s.append(b.getText().toUpperCase(java.util.Locale.ROOT));
      }
    return s.toString();
  }

  private void buildCalendar() {
    Style.add(calendar, heading(month(month)));
    gap(calendar, 5);
    JTextArea instruction = note("Select the dates you plan to have lunch on campus.");
    instruction.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
    Style.add(calendar, instruction);
    gap(calendar, 12);
    JPanel g = grid(7, 3);
    String[] initials = {"M", "T", "W", "T", "F", "S", "S"};
    String[] weekdays = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
    for (int i = 0; i < initials.length; i++) {
      JLabel h = label(initials[i], 13, MUTED);
      h.setHorizontalAlignment(SwingConstants.CENTER);
      h.setToolTipText(weekdays[i]);
      h.getAccessibleContext().setAccessibleName(weekdays[i]);
      g.add(h);
    }
    for (int i = 1; i < month.atDay(1).getDayOfWeek().getValue(); i++) g.add(new JLabel());
    for (int i = 1; i <= month.lengthOfMonth(); i++) {
      LocalDate d = month.atDay(i);
      JToggleButton b = new JToggleButton("" + i);
      b.setMargin(new Insets(6, 1, 6, 1));
      b.setPreferredSize(new Dimension(35, 37));
      b.setEnabled(!d.isBefore(today));
      b.setToolTipText(date(d));
      b.getAccessibleContext().setAccessibleName(date(d));
      b.setSelected(desk.demo && !d.isBefore(today) && (i == 1 || i == 8 || i == 15 || i == 22));
      b.setUI(
          new javax.swing.plaf.basic.BasicToggleButtonUI() {
            @Override
            protected void paintButtonPressed(Graphics g, AbstractButton b) {
              g.setColor(PINE);
              g.fillRect(0, 0, b.getWidth(), b.getHeight());
            }
          });
      paintDate(b);
      b.addActionListener(
          e -> {
            paintDate(b);
            update();
          });
      dates[i] = b;
      g.add(b);
    }
    g.setMaximumSize(new Dimension(Integer.MAX_VALUE, g.getPreferredSize().height));
    Style.add(calendar, g);
    gap(calendar, 16);
    Style.add(calendar, selectedDates);
    calendar.add(Box.createVerticalGlue());
  }

  private void paintDate(JToggleButton b) {
    b.setOpaque(true);
    b.setBackground(b.isSelected() ? PINE : WHITE);
    b.setForeground(b.isSelected() ? WHITE : INK);
    b.setBorder(BorderFactory.createLineBorder(b.isSelected() ? PINE : RULE));
  }

  private Plan collect() throws ValidationException {
    long a = Money.parse(allowance.getText(), "Allowance"),
        r = Money.parse(rent.getText(), "Rent"),
        c = Money.parse(commute.getText(), "Commute cost");
    int m;
    try {
      String raw = minutes.getText().strip();
      if (!raw.matches("[0-9]+")) throw new NumberFormatException();
      m = Integer.parseInt(raw);
    } catch (NumberFormatException ex) {
      throw new ValidationException("Minutes", "Enter whole minutes from 0 to 1,440.");
    }
    LocalDate[] slots = new LocalDate[month.lengthOfMonth()];
    int n = 0;
    for (int i = 1; i < dates.length; i++)
      if (dates[i] != null && dates[i].isSelected()) slots[n++] = month.atDay(i);
    return new Plan(
        month,
        a,
        r,
        (Plan.Mode) mode.getSelectedItem(),
        c,
        m,
        selected(foods),
        selected(tags),
        slots,
        n,
        today.getDayOfMonth() == 1);
  }

  private void update() {
    try {
      Plan p = collect();
      var b = BudgetService.calculate(new MonthData(p), today);
      selectedDates.setText(
          p.slotCount == 0
              ? "No lunches planned."
              : p.slotCount + " campus lunch" + (p.slotCount == 1 ? "" : "es") + " selected");
      StringBuilder dateList = new StringBuilder();
      for (int i = 0; i < p.slotCount; i++) {
        if (i > 0) dateList.append(", ");
        dateList.append(date(p.slot(i)));
      }
      long beforeFood = p.allowance - p.rent - p.commute;
      preview.setText(
          lines(
              rm(p.allowance)
                  + " allowance − "
                  + rm(p.rent)
                  + " rent − "
                  + rm(p.commute)
                  + " commute = "
                  + rm(beforeFood)
                  + " before food",
              "Original food target   "
                  + rm(b.target())
                  + "     Commitment shortfall   "
                  + rm(b.shortfall()),
              b.remaining() == 0
                  ? "No lunches planned."
                  : b.remaining()
                      + " lunches · "
                      + dateList
                      + " · "
                      + rm(b.cap())
                      + " per campus day; "
                      + b.remainder()
                      + " sen held.",
              pretty(p.tags.replace(",", ", "))
                  + " · "
                  + pretty(p.categories.replace(",", ", "))
                  + " · "
                  + p.minutes
                  + " minutes one way"));
    } catch (ValidationException ex) {
      selectedDates.setText("Plan preview updates as you enter valid values.");
      preview.setText(ex.field + " · " + ex.getMessage());
    }
  }

  private JComponent fieldFor(String s) {
    return switch (s) {
      case "Allowance" -> allowance;
      case "Rent" -> rent;
      case "Commute cost" -> commute;
      case "Minutes" -> minutes;
      default -> calendar;
    };
  }

  private void review() {
    desk.attempt(
        this,
        () -> {
          Plan p = collect();
          var b = BudgetService.calculate(new MonthData(p), today);
          String text =
              lines(
                  rm(p.allowance)
                      + " − "
                      + rm(p.rent)
                      + " − "
                      + rm(p.commute)
                      + " = "
                      + rm(p.allowance - p.rent - p.commute),
                  "Food target   " + rm(b.target()) + "     Shortfall   " + rm(b.shortfall()),
                  b.remaining() == 0
                      ? "No lunches planned."
                      : b.remaining()
                          + " lunches at "
                          + rm(b.cap())
                          + " each, with "
                          + b.remainder()
                          + " sen held.",
                  "",
                  "Saving locks the original commitments and lunch dates for this month.");
          if (JOptionPane.showOptionDialog(
                      this,
                      text,
                      "Review monthly plan",
                      JOptionPane.DEFAULT_OPTION,
                      JOptionPane.PLAIN_MESSAGE,
                      null,
                      new String[] {"Save plan", "Back"},
                      "Save plan")
                  == 0
              && desk.attempt(this, () -> desk.service.savePlan(p), this::fieldFor))
            desk.showPage(1);
        },
        this::fieldFor);
  }

  private void saved() {
    Plan p = desk.service.data().plan;
    var b = desk.service.budget();
    JPanel metrics = grid(3, 10);
    metrics.add(metric("Allowance", rm(p.allowance)));
    metrics.add(metric("Original food target", rm(b.target())));
    metrics.add(metric("Planned lunches", "" + p.slotCount));
    Style.add(this, metrics);
    gap(this, 14);
    JPanel notes = card();
    Style.add(notes, heading("Saved monthly plan"));
    gap(notes, 10);
    StringBuilder datesText = new StringBuilder();
    for (int i = 0; i < p.slotCount; i++) {
      if (i > 0) datesText.append(", ");
      datesText.append(date(p.slot(i)));
    }
    Style.add(
        notes,
        note(
            lines(
                "Rent   " + rm(p.rent),
                "Commute   "
                    + pretty(p.mode.name())
                    + " · "
                    + rm(p.commute)
                    + " monthly · "
                    + p.minutes
                    + " min one way",
                "Food categories   " + p.categories,
                "Dietary tags   " + p.tags,
                "Campus dates   " + (p.slotCount == 0 ? "No lunches planned." : datesText),
                "",
                "The original plan stays locked so you can compare it with actual spending.")));
    gap(notes, 12);
    Style.add(notes, button("Budget details", false, desk::details));
    Style.add(this, notes);
  }
}
