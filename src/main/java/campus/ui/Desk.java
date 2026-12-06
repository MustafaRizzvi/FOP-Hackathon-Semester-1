package campus.ui;

import static campus.ui.Style.*;

import campus.ai.*;
import campus.io.*;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

public final class Desk extends JFrame {
  final LedgerService service;
  final ChatInterpreter interpreter;
  final boolean demo;
  private final JPanel page = panel(new BorderLayout());
  private final JPanel rail = column();
  final AccountSession account;
  private final JButton[] nav;
  private final String[] names = {"Monthly plan", "Lunch finder", "Expense chat", "Month ledger", "Dashboard"};
  private final JLabel monthLabel = label("", 14, Color.WHITE);
  private final JLabel dayLabel = label("", 12, new Color(200, 213, 204));
  LocalTime departure = LocalTime.of(11, 25);
  private int current;
  private LocalDate displayedDay;
  private final Runnable rollover;
  private ChatPane chat;

  public Desk(LedgerService service, ChatInterpreter interpreter, boolean demo, Runnable rollover) {
    this(service, interpreter, demo, rollover, null, null);
  }

  Desk(LedgerService service, ChatInterpreter interpreter, boolean demo, Runnable rollover,
      AccountSession account, Runnable signOut) {
    super("Campus Lunch Budget");
    this.account = account;
    nav = new JButton[account == null ? 4 : 5];
    this.service = service;
    this.interpreter = interpreter;
    this.demo = demo;
    this.rollover = rollover;
    setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
    setLayout(new BorderLayout());
    rail.setOpaque(true);
    rail.setBackground(RAIL);
    rail.setBorder(new EmptyBorder(30, 17, 22, 17));
    rail.setPreferredSize(new Dimension(190, 500));
    JLabel brand = label("Lunch Ledger", 24, WHITE);
    brand.setFont(serif(27));
    Style.add(rail, brand);
    Style.add(rail, label("Campus lunch budget", 13, new Color(200, 213, 204)));
    gap(rail, 40);
    for (int position = 0; position < nav.length; position++) {
      final int i = account == null ? position : (position + 4) % 5;
      nav[i] = button(names[i], false, () -> showPage(i));
      nav[i].setHorizontalAlignment(SwingConstants.LEFT);
      nav[i].setMaximumSize(new Dimension(180, 42));
      nav[i].setBorder(new EmptyBorder(9, 12, 9, 12));
      Style.add(rail, nav[i]);
      gap(rail, 4);
    }
    if (account != null) {
      gap(rail, 12);
      Style.add(rail, button("Weekly plan", false, () -> {
        if (service.data() == null) showPage(0);
        else WeeklyPane.open(this);
      }));
      gap(rail, 6);
      Style.add(rail, button("My profile", false, () -> StudentAccess.profile(this)));
    }
    rail.add(Box.createVerticalGlue());
    if (account != null) {
      Style.add(rail, label(account.profile().name(), 16, WHITE));
      gap(rail, 6);
      Style.add(rail, button("Sign out", false, signOut));
      gap(rail, 18);
    }
    Style.add(rail, monthLabel);
    gap(rail, 4);
    Style.add(rail, dayLabel);
    add(rail, BorderLayout.WEST);
    add(page, BorderLayout.CENTER);
    setMinimumSize(new Dimension(940, 640));
    setSize(1160, 810);
    setLocationRelativeTo(null);
    displayedDay = service.today();
    showPage(service.data() == null ? 0 : account == null ? 1 : 4);
    Timer timer = new Timer(1000, e -> tick());
    timer.start();
    addWindowListener(
        new java.awt.event.WindowAdapter() {
          @Override
          public void windowClosed(java.awt.event.WindowEvent e) {
            timer.stop();
          }
        });
  }

  private void tick() {
    if (!isDisplayable()) return;
    LocalDate now = service.today();
    if (now.equals(displayedDay)) return;
    if (!YearMonth.from(now).equals(YearMonth.from(displayedDay))) {
      dispose();
      rollover.run();
      return;
    }
    displayedDay = now;
    updateDates();
    if (current != 2) showPage(current);
  }

  private void updateDates() {
    monthLabel.setText(month(YearMonth.from(service.today())));
    dayLabel.setText((demo ? "Demo" : "KL") + " · " + date(service.today()));
  }

  void showPage(int index) {
    current = index;
    updateDates();
    for (int i = 0; i < nav.length; i++) {
      nav[i].setEnabled(i == 0 || i == 4 || service.data() != null);
      nav[i].setBackground(i == index ? new Color(66, 91, 78) : RAIL);
      nav[i].setForeground(i == index ? WHITE : new Color(207, 219, 211));
    }
    JPanel body = column();
    body.setBackground(PAPER);
    body.setOpaque(true);
    body.setBorder(new EmptyBorder(26, 30, 28, 30));
    JLabel h = heading(names[index]);
    h.setFont(serif(36));
    Style.add(body, h);
    gap(body, 14);
    JComponent content =
        switch (index) {
          case 0 -> new PlanPane(this);
          case 1 -> new FinderPane(this);
          case 2 -> {
            if (chat == null) chat = new ChatPane(this);
            yield chat;
          }
          case 4 -> new Dashboard(this);
          default -> new LedgerPane(this);
        };
    Style.add(body, content);
    JPanel top = panel(new BorderLayout());
    top.add(body, BorderLayout.NORTH);
    page.removeAll();
    page.add(scroll(top));
    page.revalidate();
    page.repaint();
  }

  AccountSession.Preferences preferences() {
    if (account != null) return account.profile().preferences();
    Plan plan = service.data().plan;
    return new AccountSession.Preferences(plan.categories, plan.tags);
  }

  MealFinder.Result suggestions() {
    var prefs = preferences();
    return MealFinder.find(service.data(), service.budget(), departure, prefs.categories(), prefs.tags());
  }

  void details() {
    message("Budget details", Details.text(service));
  }

  void message(String title, String text) {
    JTextArea a = note(text);
    a.setColumns(49);
    a.setRows(Math.min(17, Math.max(3, text.split("\n").length + 2)));
    a.setFocusable(true);
    JOptionPane.showMessageDialog(this, scroll(a), title, JOptionPane.PLAIN_MESSAGE);
  }

  interface SaveAction {
    void run() throws ValidationException, StorageException;
  }

  interface Fields {
    JComponent find(String name);
  }

  boolean attempt(Component parent, SaveAction action, Fields fields) {
    while (true)
      try {
        action.run();
        return true;
      } catch (ValidationException ex) {
        JOptionPane.showMessageDialog(
            parent, ex.getMessage(), ex.field, JOptionPane.WARNING_MESSAGE);
        mark(fields.find(ex.field));
        return false;
      } catch (StorageException ex) {
        if (JOptionPane.showOptionDialog(
                parent,
                ex.getMessage(),
                "Storage error",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.ERROR_MESSAGE,
                null,
                new String[] {"Retry", "Cancel"},
                "Retry")
            != 0) return false;
      }
  }
}
