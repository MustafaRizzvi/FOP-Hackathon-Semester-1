package campus.ui;

import static campus.ui.Style.*;
import campus.ai.ChatInterpreter;
import campus.io.StorageException;
import campus.model.*;
import campus.service.*;
import campus.service.AccountSession.*;
import java.awt.*;
import java.nio.file.Path;
import java.time.*;
import java.util.Arrays;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public final class StudentAccess {
  private final Path root;
  private final Clock clock;
  private final ChatInterpreter ai;
  private final Accounts accounts;
  private final JFrame entry = new JFrame("Lunch Ledger · Student access");
  private Desk desk;
  private final JLabel error = label(" ", 14, BAD);

  public static void start(Path root, Clock clock, ChatInterpreter ai) {
    try {
      new StudentAccess(root, clock, ai).route();
    } catch (StorageException ex) {
      JOptionPane.showMessageDialog(null, ex.getMessage(), "Cannot open accounts", JOptionPane.ERROR_MESSAGE);
    }
  }

  private StudentAccess(Path root, Clock clock, ChatInterpreter ai) throws StorageException {
    this.root = root;
    this.clock = clock;
    this.ai = ai;
    accounts = new Accounts(root, clock);
    entry.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    entry.setSize(700, 590);
    entry.setLocationRelativeTo(null);
  }

  private void route() {
    try {
      var startup = accounts.startup();
      switch (startup.screen()) {
        case WELCOME, SIGN_IN -> credentials(startup.screen() == Accounts.Screen.WELCOME);
        case ONBOARDING -> setup(startup.step());
        case DASHBOARD -> {
          AccountSession user = accounts.current();
          var ledger = user.ledger();
          var planner = new WeeklyMeals(ledger, root.resolve(user.accountId()).resolve("months"));
          desk = new Desk(ledger, ai, false, this::route, user, this::logout);
          desk.getRootPane().putClientProperty(WeeklyMeals.class, planner);
          entry.dispose();
          entry.setContentPane(new JPanel());
          desk.setVisible(true);
        }
      }
    } catch (StorageException ex) {
      screen("Account storage", label("Unable to open your saved data.", 16, BAD),
          row(button("Retry", true, this::route), button("Sign out", false, this::logout)));
      JOptionPane.showMessageDialog(entry, ex.getMessage());
    }
  }

  private void logout() {
    try {
      accounts.logout();
    } catch (StorageException ex) {
      JOptionPane.showMessageDialog(desk, ex.getMessage());
      if (accounts.current() != null) return;
    }
    if (desk != null) desk.dispose();
    desk = null;
    route();
  }

  private void screen(String title, JComponent body, JPanel actions) {
    JPanel page = new JPanel(new BorderLayout(0, 18));
    page.setBackground(PAPER);
    page.setBorder(new EmptyBorder(25, 36, 25, 36));
    JPanel header = column();
    Style.add(header, label("LUNCH LEDGER     /     CAMPUS BUDGET", 13, PINE));
    gap(header, 10);
    JLabel h = heading(title);
    h.setFont(serif(32));
    Style.add(header, h);
    page.add(header, BorderLayout.NORTH);
    JPanel middle = panel(new BorderLayout());
    middle.add(body, BorderLayout.NORTH);
    page.add(scroll(middle));
    JPanel bottom = column();
    error.setText(" ");
    Style.add(bottom, error);
    Style.add(bottom, actions);
    page.add(bottom, BorderLayout.SOUTH);
    entry.setContentPane(page);
    entry.getRootPane().setDefaultButton((JButton) actions.getComponent(0));
    entry.revalidate();
    entry.repaint();
    entry.setVisible(true);
  }

  private void credentials(boolean join) {
    JTextField name = input("");
    JPasswordField pass = new JPasswordField(18);
    pass.setFont(sans(16, Font.PLAIN));
    JPanel body = card();
    Style.add(body, field("Username", name));
    gap(body, 15);
    Style.add(body, field(join ? "Password · 8–256 characters" : "Password", pass));
    gap(body, 18);
    Style.add(body, label("Sign out when sharing this computer. This app remembers your session.", 14, MUTED));
    JButton submit = button(join ? "Create account" : "Sign in", true, () -> {
      char[] secret = pass.getPassword();
      try {
        if (join) accounts.register(name.getText(), secret);
        else accounts.signIn(name.getText(), secret);
        route();
      } catch (ValidationException | StorageException ex) {
        error.setText(ex.getMessage());
      } finally {
        Arrays.fill(secret, '\0');
        pass.setText("");
      }
    });
    screen(join ? "Create your student account" : "Welcome back", body,
        row(submit, button(join ? "Sign in instead" : "Create an account", false, () -> credentials(!join))));
    name.requestFocusInWindow();
  }

  private String answer(Step step, int i, String fallback) {
    String[] saved = accounts.current().answer(step);
    return saved.length > i ? saved[i] : fallback;
  }

  private void setup(Step step) {
    var user = accounts.current();
    JPanel body = card();
    LocalDate today = LocalDate.now(clock);
    String title;
    Desk.SaveAction save;
    switch (step) {
      case NAME, AGE -> {
        title = "1 of 4   About you";
        JTextField name = input(answer(Step.NAME, 0, ""));
        JTextField age = input(answer(Step.AGE, 0, ""));
        Style.add(body, field("Display name", name));
        gap(body, 14);
        Style.add(body, field("Age in years", age));
        save = () -> {
          int years;
          try { years = Integer.parseInt(age.getText().strip()); }
          catch (NumberFormatException e) { throw new ValidationException("Age", "Enter a whole number for age."); }
          user.saveName(name.getText());
          user.saveAge(years);
        };
      }
      case ALLOWANCE, COMMITMENTS, TRAVEL -> {
        title = "2 of 4   Monthly budget";
        BudgetFields fields = new BudgetFields(new Defaults(
            Long.parseLong(answer(Step.ALLOWANCE, 0, "0")), Long.parseLong(answer(Step.COMMITMENTS, 0, "0")),
            Long.parseLong(answer(Step.TRAVEL, 1, "0")), Plan.Mode.valueOf(answer(Step.TRAVEL, 0, "WALK")),
            Integer.parseInt(answer(Step.TRAVEL, 2, "0"))));
        if (user.answer(Step.ALLOWANCE).length == 0) fields.allowance.setText("");
        Style.add(body, fields);
        save = () -> {
          Defaults d = fields.read();
          user.saveAllowance(d.allowance());
          user.saveCommitments(d.rent());
          user.saveTravel(d.mode(), d.commute(), d.minutes());
        };
      }
      case PREFERENCES, DATES -> {
        title = "3 of 4   Food & campus days";
        FoodFields food = new FoodFields(new Preferences(answer(Step.PREFERENCES, 0, "ANY"),
            answer(Step.PREFERENCES, 1, "ANY")));
        Style.add(body, food);
        gap(body, 8);
        YearMonth month = YearMonth.from(today);
        Style.add(body, label(month(month) + " · Choose lunch dates or leave empty", 14, MUTED));
        JPanel days = grid(7, 3);
        for (String day : new String[]{"Mon","Tue","Wed","Thu","Fri","Sat","Sun"}) days.add(label(day, 13, PINE));
        for (int i = 1; i < month.atDay(1).getDayOfWeek().getValue(); i++) days.add(new JLabel());
        JToggleButton[] buttons = new JToggleButton[month.lengthOfMonth()];
        String[] saved = user.answer(Step.DATES);
        for (int i = 0; i < buttons.length; i++) {
          LocalDate date = month.atDay(i + 1);
          JToggleButton b = new JToggleButton(Integer.toString(i + 1));
          buttons[i] = b;
          b.setEnabled(!date.isBefore(today));
          for (String value : saved) if (b.isEnabled() && date.toString().equals(value)) b.setSelected(true);
          days.add(b);
        }
        Style.add(body, days);
        save = () -> {
          LocalDate[] dates = new LocalDate[buttons.length];
          int count = 0;
          for (int i = 0; i < buttons.length; i++) if (buttons[i].isSelected()) dates[count++] = month.atDay(i + 1);
          user.savePreferences(food.read());
          user.saveDates(Arrays.copyOf(dates, count));
        };
      }
      default -> {
        title = "4 of 4   Review your plan";
        try {
          Plan p = user.previewFirstPlan(false);
          var budget = BudgetService.calculate(new MonthData(p), today);
          Style.add(body, heading(month(p.month) + " · " + p.slotCount + " lunches"));
          gap(body, 12);
          Style.add(body, label("Allowance  " + Money.rm(p.allowance) + "     Rent  " + Money.rm(p.rent)
              + "     Travel  " + Money.rm(p.commute), 15, INK));
          Style.add(body, label(pretty(p.categories) + "   ·   Diet: " + pretty(p.tags), 15, MUTED));
          Style.add(body, metric("Original food target", Money.rm(budget.target())));
          if (budget.shortfall() > 0) Style.add(body, label("Shortfall  " + Money.rm(budget.shortfall()), 15, BAD));
          Style.add(body, label("Saving locks this month's plan. You can edit your food preferences later.", 14, MUTED));
        } catch (ValidationException ex) {
          setup(user.nextStep());
          return;
        }
        save = () -> user.confirmFirstPlan(today.getDayOfMonth() == 1);
      }
    }
    JButton next = button(step == Step.REVIEW ? "Save plan" : "Continue", true, () -> {
      try {
        save.run();
        Step following = switch (step) {
          case NAME, AGE -> Step.ALLOWANCE;
          case ALLOWANCE, COMMITMENTS, TRAVEL -> Step.PREFERENCES;
          case PREFERENCES, DATES -> Step.REVIEW;
          default -> null;
        };
        if (following == null) route();
        else setup(following);
      } catch (ValidationException | StorageException ex) { error.setText(ex.getMessage()); }
    });
    JPanel actions = row(next);
    Step previous = switch (step) {
      case NAME, AGE -> null;
      case ALLOWANCE, COMMITMENTS, TRAVEL -> Step.NAME;
      case PREFERENCES, DATES -> Step.ALLOWANCE;
      case REVIEW -> Step.PREFERENCES;
    };
    if (previous != null) actions.add(button("Back", false, () -> setup(previous)));
    actions.add(button("Sign out", false, this::logout));
    screen(title, body, actions);
  }

  private static final class BudgetFields extends JPanel {
    final JTextField allowance, rent, commute, minutes;
    final JComboBox<Plan.Mode> mode = new JComboBox<>(Plan.Mode.values());
    BudgetFields(Defaults d) {
      super(new GridLayout(0, 2, 12, 14));
      setOpaque(false);
      allowance = input(Money.digits(d.allowance()));
      rent = input(Money.digits(d.rent()));
      commute = input(Money.digits(d.commute()));
      minutes = input(Integer.toString(d.minutes()));
      mode.setSelectedItem(d.mode());
      add(field("Monthly allowance (RM)", allowance));
      add(field("Monthly rent (RM)", rent));
      add(field("Commute mode", mode));
      add(field("Monthly transport (RM)", commute));
      add(field("One-way minutes", minutes));
    }
    Defaults read() throws ValidationException {
      int duration;
      try { duration = Integer.parseInt(minutes.getText().strip()); }
      catch (NumberFormatException e) { throw new ValidationException("Minutes", "Enter whole travel minutes."); }
      return new Defaults(Money.parse(allowance.getText(), "Allowance"), Money.parse(rent.getText(), "Rent"),
          Money.parse(commute.getText(), "Transport"), (Plan.Mode) mode.getSelectedItem(), duration);
    }
  }

  private static final class FoodFields extends JPanel {
    private final JCheckBox[] categories, tags;
    FoodFields(Preferences p) {
      setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
      setOpaque(false);
      categories = choices("Food categories", p.categories(), "Any", "Rice", "Wrap", "Fruit", "Noodles");
      tags = choices("Required dietary tags", p.tags(), "Any", "Vegetarian", "Omnivore");
    }
    private JCheckBox[] choices(String label, String saved, String... values) {
      JCheckBox[] boxes = new JCheckBox[values.length];
      JPanel line = row(label(label, 14, MUTED));
      for (int i = 0; i < values.length; i++) {
        boxes[i] = new JCheckBox(values[i], ("," + saved + ",").contains("," + values[i].toUpperCase() + ","));
        boxes[i].setOpaque(false);
        boxes[i].addActionListener(event -> {
          if (event.getSource() == boxes[0]) {
            for (int j = 1; j < boxes.length; j++) boxes[j].setSelected(false);
          }
          boolean specific = false;
          for (int j = 1; j < boxes.length; j++) specific |= boxes[j].isSelected();
          boxes[0].setSelected(!specific);
        });
        line.add(boxes[i]);
      }
      Style.add(this, line);
      return boxes;
    }
    private static String csv(JCheckBox[] boxes) {
      StringBuilder result = new StringBuilder();
      for (var b : boxes) if (b.isSelected()) {
        if (!result.isEmpty()) result.append(',');
        result.append(b.getText().toUpperCase());
      }
      return result.isEmpty() ? "ANY" : result.toString();
    }
    Preferences read() { return new Preferences(csv(categories), csv(tags)); }
  }

  static void profile(Desk desk) {
    var profile = desk.account.profile();
    var food = new FoodFields(profile.preferences());
    var defaults = new BudgetFields(profile.defaults());
    JTabbedPane tabs = new JTabbedPane();
    tabs.addTab("Food preferences", food);
    tabs.addTab("Future monthly defaults", defaults);
    JPanel panel = column();
    Style.add(panel, heading(profile.name() + " · " + profile.age() + " years"));
    Style.add(panel, label("OK saves the selected tab. Food preferences apply immediately.", 14, MUTED));
    Style.add(panel, tabs);
    while (JOptionPane.showConfirmDialog(desk, panel, "My profile", JOptionPane.OK_CANCEL_OPTION,
        JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
      if (desk.attempt(desk, () -> {
        if (tabs.getSelectedIndex() == 0) desk.account.updatePreferences(food.read());
        else desk.account.updateDefaults(defaults.read());
      }, key -> null)) {
        desk.showPage(desk.service.data() == null ? 0 : 1);
        break;
      }
    }
  }
}
