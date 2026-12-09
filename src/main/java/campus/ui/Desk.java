package campus.ui;

import static campus.ui.Style.*;

import campus.ai.*;
import campus.io.*;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.*;

/** The window: a full-width top bar with pill tabs, then first-run setup or the four screens. */
public final class Desk extends JFrame {
  static final int PLAN = 0, FINDER = 1, CHAT = 2, LEDGER = 3;
  private static final String[] NAMES = {"Monthly plan", "Lunch finder", "Expense chat", "Month ledger"};
  private static final String[] ASKS = {
    "Review your monthly commitments, lunch dates and original food target.",
    "What can I spend, and where can I eat?",
    "Ask about your spending, find campus food and drinks, or chat.",
    "Where the allowance went, against the original plan."
  };

  LedgerService service;
  MealFinder.MealPlan ondeweiCart = new MealFinder.MealPlan();
  final ChatInterpreter interpreter;
  final boolean demo;
  Category ledgerFilter;
  String ledgerSelected;

  private final CardLayout cards = new CardLayout();
  private final JPanel root = new JPanel(cards);
  private final JPanel setup = new JPanel(new BorderLayout());
  private final JPanel host = new JPanel(new BorderLayout());
  private final JPanel profilePage = new JPanel(new BorderLayout());
  private final Btn[] nav = new Btn[4];
  private final JPanel tabs = new JPanel();
  private final JPanel right = new JPanel();
  private LogoView logo;
  private JLabel tile, title;
  private boolean compact;
  private final Runnable rollover;
  private ResetHandler resetHandler;
  private Profile profile;
  private boolean inSetup, editingProfile, resetting;
  private int current;
  private LocalDate displayedDay;
  private LocalDate displayedRealDay = LocalDate.now(LedgerService.KL);
  private ChatPane chat;
  private JPopupMenu userMenu;

  public Desk(LedgerService service, ChatInterpreter interpreter, boolean demo, Runnable rollover) {
    super("Campus Lunch Budget");
    this.service = service;
    this.interpreter = interpreter;
    this.demo = demo;
    this.rollover = rollover;
    setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
    getContentPane().setBackground(BG);
    setLayout(new BorderLayout());
    add(header(), BorderLayout.NORTH);

    host.setOpaque(false);
    setup.setOpaque(false);
    root.setOpaque(false);
    root.add(host, "main");
    root.add(setup, "setup");
    profilePage.setOpaque(false);
    root.add(profilePage, "profile");
    add(root);

    setMinimumSize(new Dimension(940, 640));
    Rectangle screen =
        GraphicsEnvironment.isHeadless()
            ? new Rectangle(0, 0, 1366, 768)
            : GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    setSize(Math.min(1180, screen.width - 60), Math.min(800, screen.height - 40));
    setLocationRelativeTo(null);
    displayedDay = service.today();
    if (service.data() != null) {
      Profile saved = service.data().profile;
      setProfile(saved != null ? saved : demo ? new Profile("Aina", "", "Universiti Malaya")
          : new Profile("Student", "", ""));
      finishSetup(FINDER);
    } else if (demo && !service.wasReset()) {
      setProfile(new Profile("Aina", "", "Universiti Malaya"));
      finishSetup(PLAN);
    } else showSetup();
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

  // ---------------------------------------------------------------- top bar

  private JComponent header() {
    JPanel bar = new JPanel(new GridBagLayout());
    bar.setOpaque(true);
    bar.setBackground(CARD);
    bar.setBorder(new CompoundBorder(new MatteBorder(0, 0, 1, 0, RULE), new EmptyBorder(0, 24, 0, 24)));
    bar.setPreferredSize(new Dimension(100, 64));

    JPanel brand = new JPanel();
    brand.setOpaque(false);
    brand.setLayout(new BoxLayout(brand, BoxLayout.X_AXIS));
    tile =
        new JLabel("LL", SwingConstants.CENTER) {
          @Override
          protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.BRAND);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g2.dispose();
            super.paintComponent(g);
          }
        };
    tile.setForeground(Color.WHITE);
    tile.setFont(sans(13, Font.BOLD));
    tile.setPreferredSize(new Dimension(36, 36));
    tile.setMaximumSize(new Dimension(36, 36));
    brand.add(tile);
    brand.add(Box.createHorizontalStrut(10));
    title = label("Lunch Ledger", 17, Font.BOLD, INK);
    brand.add(title);
    brand.add(Box.createHorizontalStrut(12));
    JComponent divider = new JComponent() {
      @Override
      protected void paintComponent(Graphics g) {
        g.setColor(RULE);
        g.fillRect(0, 0, 1, getHeight());
      }
    };
    divider.setName("top.divider");
    divider.setPreferredSize(new Dimension(1, 28));
    divider.setMinimumSize(new Dimension(1, 28));
    divider.setMaximumSize(new Dimension(1, 28));
    brand.add(divider);
    brand.add(Box.createHorizontalStrut(12));
    logo = new LogoView();
    brand.add(logo);

    tabs.setOpaque(false);
    tabs.setLayout(new BoxLayout(tabs, BoxLayout.X_AXIS));
    for (int i = 0; i < nav.length; i++) {
      final int index = i;
      nav[i] = new Btn(NAMES[i], Kind.NAV, () -> showPage(index));
      nav[i].setToolTipText(NAMES[i] + "  (Ctrl+" + (i + 1) + ")");
      nav[i].setName("nav." + i);
      if (i > 0) tabs.add(Box.createHorizontalStrut(2));
      tabs.add(nav[i]);
      getRootPane()
          .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
          .put(KeyStroke.getKeyStroke("ctrl " + (i + 1)), "page" + i);
      getRootPane()
          .getActionMap()
          .put(
              "page" + i,
              new AbstractAction() {
                public void actionPerformed(java.awt.event.ActionEvent e) {
                  if (!inSetup && nav[index].isEnabled()) showPage(index);
                }
              });
    }

    right.setOpaque(false);
    right.setLayout(new BoxLayout(right, BoxLayout.X_AXIS));

    GridBagConstraints g = new GridBagConstraints();
    g.gridy = 0;
    g.fill = GridBagConstraints.NONE;
    g.weightx = 1;
    g.anchor = GridBagConstraints.WEST;
    bar.add(brand, g);
    g.weightx = 0;
    g.anchor = GridBagConstraints.CENTER;
    bar.add(tabs, g);
    g.weightx = 1;
    g.anchor = GridBagConstraints.EAST;
    bar.add(right, g);
    bar.addComponentListener(
        new java.awt.event.ComponentAdapter() {
          @Override
          public void componentResized(java.awt.event.ComponentEvent e) {
            boolean tight = bar.getWidth() < 1100;
            if (tight == compact) return;
            compact = tight;
            for (Btn b : nav) b.putClientProperty("compact", tight);
            title.setFont(sans(tight ? 16 : 17, Font.BOLD));
            Dimension t = new Dimension(tight ? 32 : 36, tight ? 32 : 36);
            tile.setPreferredSize(t);
            tile.setMaximumSize(t);
            bar.setBorder(
                new CompoundBorder(new MatteBorder(0, 0, 1, 0, RULE), new EmptyBorder(0, tight ? 16 : 24, 0, tight ? 16 : 24)));
            for (Component c : right.getComponents()) if (c instanceof Btn b) b.putClientProperty("tight", tight);
            bar.revalidate();
          }
        });
    return bar;
  }

  /** Rebuilds the right side of the bar: the live food budget and the profile chip. */
  void refreshHeader() {
    right.removeAll();
    boolean show = !inSetup;
    tabs.setVisible(show);
    if (show && service.data() != null) {
      BudgetService.Budget b = service.budget();
      Pill status =
          b.deficit() > 0
              ? pill("Deficit " + rm(b.deficit()), Tone.BAD)
              : pill(rm(b.available()) + " left", b.available() > 0 ? Tone.OK : Tone.NEUTRAL);
      status.setName("top.status");
      status.setToolTipText("Money left for food this month");
      right.add(status);
      right.add(Box.createHorizontalStrut(10));
    }
    if (show && profile != null) {
      String first = profile.name().strip().split("\\s+")[0];
      Btn user = new Btn(first.substring(0, 1).toUpperCase() + "  ·  " + first, Kind.SECONDARY, null);
      user.setName("top.user");
      user.putClientProperty("tight", compact);
      user.setToolTipText("Profile and reset");
      user.getAccessibleContext().setAccessibleName("Profile menu for " + first);
      user.setEnabled(!editingProfile);
      user.addActionListener(e -> openUserMenu(user));
      right.add(user);
    }
    right.revalidate();
    right.repaint();
  }

  private void openUserMenu(Component anchor) {
    JPopupMenu m = new JPopupMenu();
    JMenuItem who = new JMenuItem("Profile");
    who.setName("top.profile");
    who.addActionListener(e -> showProfile());
    m.add(who);
    m.addSeparator();
    JMenuItem reset = new JMenuItem("Reset and Restart");
    reset.setName("top.reset");
    reset.addActionListener(e -> confirmReset());
    m.add(reset);
    userMenu = m;
    m.show(anchor, anchor.getWidth() - m.getPreferredSize().width, anchor.getHeight() + 6);
  }

  JPopupMenu userMenu() {
    return userMenu;
  }

  private void showProfile() {
    editingProfile = true;
    profilePage.add(new OnboardingPane(this, true));
    cards.show(root, "profile");
    for (Btn button : nav) {
      button.setEnabled(false);
      button.setCurrent(false);
    }
    refreshHeader();
  }

  void closeProfile() {
    editingProfile = false;
    profilePage.removeAll();
    finishSetup(current);
  }

  // ---------------------------------------------------------------- profile, setup and reset

  /** Supplies the callback that clears stored data for Reset and Restart. */
  public void useResetHandler(ResetHandler handler) {
    this.resetHandler = handler;
  }

  void setProfile(Profile p) {
    profile = p;
    refreshHeader();
  }

  Profile profile() {
    return profile;
  }

  /** Asks first; a confirmed reset clears the profile, plan and ledger and restarts setup. */
  void confirmReset() {
    if (resetting) return;
    if (!Dialogs.confirmDestructive(
        this,
        "Reset and restart?",
        "This permanently deletes your saved profile and preferences, every saved monthly plan, "
            + "all receipts and their revision history in this data folder, your current Ondewei cart, "
            + "and your current expense chat session. The app will return to onboarding.",
        "Reset & Restart",
        "Cancel")) return;
    runReset();
  }

  private void runReset() {
    if (resetHandler == null) {
      Dialogs.info(
          this,
          "Reset is not connected",
          "No reset handler has been supplied by the application, so nothing was cleared.");
      return;
    }
    resetting = true;
    try {
      while (true) {
        try {
          service = resetHandler.reset();
          break;
        } catch (StorageException ex) {
          if (!Dialogs.confirm(this, "Could not reset", ex.getMessage(), "Retry", "Cancel")) return;
        }
      }
      ondeweiCart = new MealFinder.MealPlan();
      if (chat != null) chat.reset();
      chat = null;
      host.removeAll();
      ledgerFilter = null;
      ledgerSelected = null;
      displayedDay = service.today();
      profile = null;
      userMenu = null;
      showSetup();
    } finally {
      resetting = false;
    }
  }

  void showSetup() {
    inSetup = true;
    setup.removeAll();
    setup.add(new OnboardingPane(this));
    cards.show(root, "setup");
    refreshHeader();
    setup.revalidate();
    setup.repaint();
  }

  /** Leaves setup for the dashboard. */
  void finishSetup() {
    finishSetup(FINDER);
  }

  private void finishSetup(int page) {
    inSetup = false;
    getRootPane().setDefaultButton(null);
    cards.show(root, "main");
    setup.removeAll();
    showPage(page);
  }

  void showMainWithPlanForm() {
    finishSetup(PLAN);
  }

  // ---------------------------------------------------------------- shell

  private void tick() {
    if (resetting) return;
    LocalDate now = service.today();
    LocalDate realDay = LocalDate.now(LedgerService.KL);
    boolean realDayChanged = !realDay.equals(displayedRealDay);
    displayedRealDay = realDay;
    if (now.equals(displayedDay)) {
      if (realDayChanged && !inSetup && !editingProfile && current == FINDER) showPage(FINDER);
      return;
    }
    if (!YearMonth.from(now).equals(YearMonth.from(displayedDay))) {
      dispose();
      rollover.run();
      return;
    }
    displayedDay = now;
    if (inSetup || editingProfile) return;
    if (current != CHAT) showPage(current);
  }

  int currentPage() {
    return current;
  }

  boolean settingUp() {
    return inSetup;
  }

  void showPage(int index) {
    current = index;
    for (int i = 0; i < nav.length; i++) {
      nav[i].setEnabled(i == PLAN || service.data() != null);
      nav[i].setCurrent(i == index);
    }
    refreshHeader();
    JComponent pane =
        switch (index) {
          case PLAN -> new PlanPane(this);
          case FINDER -> new FinderPane(this);
          case CHAT -> {
            if (chat == null) chat = new ChatPane(this);
            yield chat;
          }
          default -> new LedgerPane(this);
        };
    Col hero = new Col();
    hero.setBorder(new EmptyBorder(26, 32, 16, 32));
    JLabel h = label(NAMES[index], 28, Font.BOLD, INK);
    h.getAccessibleContext().setAccessibleName(NAMES[index]);
    hero.put(h);
    hero.gap(4);
    hero.put(label(ASKS[index], 15, MUTED));
    host.removeAll();
    host.add(hero, BorderLayout.NORTH);
    host.add(pane, BorderLayout.CENTER);
    host.revalidate();
    host.repaint();
  }

  void refreshAfterChatWrite() {
    if (!inSetup && !editingProfile && (current == LEDGER || current == FINDER)) showPage(current);
    else refreshHeader();
  }

  void budgetDetails() {
    Details.show(this);
  }

  // ---------------------------------------------------------------- saving

  interface SaveAction {
    void run() throws ValidationException, StorageException;
  }

  /** What the screen does as a save progresses. All methods run on the Swing thread. */
  interface Outcome {
    void busy(boolean on);

    void saved();

    void invalid(ValidationException e);

    void failed(String message);
  }

  /**
   * Runs a write off the Swing thread. A storage failure offers Retry or Cancel; a validation
   * failure is handed back so the screen can mark the field.
   */
  void save(Component parent, SaveAction action, Outcome out) {
    out.busy(true);
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() throws Exception {
        action.run();
        return null;
      }

      @Override
      protected void done() {
        try {
          get();
          out.busy(false);
          out.saved();
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          out.busy(false);
          out.failed("Saving was interrupted. Nothing was changed.");
        } catch (ExecutionException ex) {
          Throwable cause = ex.getCause();
          if (cause instanceof ValidationException v) {
            out.busy(false);
            out.invalid(v);
          } else if (cause instanceof StorageException s) {
            if (Dialogs.confirm(
                parent,
                "Could not save",
                s.getMessage() + "\n\nNothing was changed. Retry the save, or cancel and keep editing.",
                "Retry",
                "Cancel")) save(parent, action, out);
            else {
              out.busy(false);
              out.failed("Not saved. " + s.getMessage() + " Your entry is unchanged.");
            }
          } else {
            out.busy(false);
            out.failed("Unexpected problem: " + cause + ". Nothing was changed.");
          }
        }
      }
    }.execute();
  }
}
