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

/**
 * The window. A top bar with the brand, pill tabs for the four pages, money left and the profile;
 * on phone-sized windows the tabs move to a bar along the bottom. First-run setup and the profile
 * replace the pages while they are open.
 */
public final class Desk extends JFrame {
  static final int PLAN = 0, FINDER = 1, CHAT = 2, LEDGER = 3;
  /** Page names, by page index. */
  private static final String[] NAMES = {"Monthly plan", "Dashboard", "AI assistant", "Ledger"};
  /** Order of the pages in the navigation: Dashboard first. */
  private static final int[] ORDER = {FINDER, CHAT, LEDGER, PLAN};
  private static final int[] ICONS = {Icons.PLAN, Icons.DASHBOARD, Icons.SPARK, Icons.LEDGER};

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
  private final NavItem[] nav = new NavItem[4];
  private final NavItem[] tabs = new NavItem[4];
  private final TopBar topBar = new TopBar();
  private final JPanel bottomBar = new JPanel(new GridLayout(1, 4));
  private final JLabel brandName = label("Lunch Ledger", 16, Font.BOLD, INK);
  private final JLabel topTitle = label("", 16, Font.BOLD, INK);
  private LogoView logo;
  private Mode mode = Mode.FULL;
  private final Runnable rollover;
  private ResetHandler resetHandler;
  private Profile profile;
  private boolean inSetup, editingProfile, resetting;
  private int current;
  private LocalDate displayedDay;
  private LocalDate displayedRealDay = LocalDate.now(LedgerService.KL);
  private ChatPane chat;
  private JComponent page;
  private JPopupMenu userMenu;

  /** FULL shows the brand name and the profile name; COMPACT drops both; PHONE moves the tabs down. */
  private enum Mode {
    FULL,
    COMPACT,
    PHONE
  }

  private static Mode modeFor(int w) {
    return w >= 1120 ? Mode.FULL : w >= 700 ? Mode.COMPACT : Mode.PHONE;
  }

  public Desk(LedgerService service, ChatInterpreter interpreter, boolean demo, Runnable rollover) {
    super("Lunch Ledger");
    this.service = service;
    this.interpreter = interpreter;
    this.demo = demo;
    this.rollover = rollover;
    setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
    getContentPane().setBackground(BG);
    buildNav();
    buildTopBar();
    buildBottomBar();
    // One layout places the bars and the page from the current width, so switching between phone,
    // compact and full widths never leaves a hidden bar holding space.
    getContentPane().setLayout(new Shell());
    add(topBar);
    add(bottomBar);

    host.setOpaque(false);
    setup.setOpaque(false);
    root.setOpaque(false);
    root.add(host, "main");
    root.add(setup, "setup");
    profilePage.setOpaque(false);
    root.add(profilePage, "profile");
    add(root);

    for (int i = 0; i < ORDER.length; i++) {
      final int index = ORDER[i];
      getRootPane()
          .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
          .put(KeyStroke.getKeyStroke("ctrl " + (i + 1)), "page" + index);
      getRootPane()
          .getActionMap()
          .put(
              "page" + index,
              new AbstractAction() {
                public void actionPerformed(java.awt.event.ActionEvent e) {
                  if (!inSetup && !editingProfile && !Sheet.openIn(getRootPane()) && nav[index].isEnabled())
                    showPage(index);
                }
              });
    }

    setMinimumSize(new Dimension(360, 560));
    Rectangle screen =
        GraphicsEnvironment.isHeadless()
            ? new Rectangle(0, 0, 1366, 768)
            : GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    setSize(Math.min(1320, screen.width - 60), Math.min(860, screen.height - 40));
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
    applyMode();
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

  // ---------------------------------------------------------------- navigation

  /** A navigation entry: a pill tab in the top bar (solid black when current), or a bottom tab on phones. */
  static final class NavItem extends JButton {
    private final int icon;
    private boolean current, hover;
    boolean tab;

    NavItem(String text, int icon, Runnable action) {
      super(text);
      this.icon = icon;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      getAccessibleContext().setAccessibleName(text);
      addActionListener(e -> action.run());
      addMouseListener(
          new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
              hover = true;
              repaint();
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
              hover = false;
              repaint();
            }
          });
    }

    void setCurrent(boolean on) {
      current = on;
      getAccessibleContext().setAccessibleDescription(on ? "Current page" : null);
      repaint();
    }

    boolean isCurrent() {
      return current;
    }

    @Override
    public Dimension getPreferredSize() {
      if (tab) return new Dimension(60, 58);
      FontMetrics fm = getFontMetrics(sans(14, MEDIUM));
      return new Dimension(fm.stringWidth(getText()) + 32, 38);
    }

    @Override
    public Dimension getMaximumSize() {
      Dimension d = getPreferredSize();
      return tab ? new Dimension(Integer.MAX_VALUE, d.height) : d;
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      smooth(g);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
      int w = getWidth(), h = getHeight();
      boolean on = isEnabled();
      if (tab) {
        Color fg = current ? INK : on ? MUTED : Theme.DISABLED;
        if (current) {
          g.setColor(Theme.MINT);
          g.fillRoundRect((w - 52) / 2, 6, 52, 28, 28, 28);
        }
        Icons.paint(translated(g, (w - 20) / 2, 10), icon, 20, fg);
        g.setFont(sans(11, current ? Font.BOLD : MEDIUM));
        FontMetrics fm = g.getFontMetrics();
        String t = getText();
        g.setColor(fg);
        g.drawString(t, (w - fm.stringWidth(t)) / 2, 50);
      } else {
        if (current) {
          g.setColor(Theme.PRIMARY);
          g.fillRoundRect(0, 0, w - 1, h - 1, h, h);
        } else if (hover && on) {
          g.setColor(Color.WHITE);
          g.fillRoundRect(0, 0, w - 1, h - 1, h, h);
          g.setColor(Theme.BORDER);
          g.drawRoundRect(0, 0, w - 1, h - 1, h, h);
        }
        g.setFont(sans(14, current ? Font.BOLD : MEDIUM));
        FontMetrics fm = g.getFontMetrics();
        g.setColor(current ? Color.WHITE : on ? Theme.TAB_TEXT : Theme.DISABLED);
        g.drawString(getText(), (w - fm.stringWidth(getText())) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
      }
      if (isFocusOwner()) {
        g.setColor(Theme.RING);
        g.setStroke(new BasicStroke(1.5f));
        g.drawRoundRect(1, 1, w - 3, h - 3, tab ? 12 : h - 2, tab ? 12 : h - 2);
      }
      g.dispose();
    }

    private static Graphics2D translated(Graphics2D g, int x, int y) {
      Graphics2D c = (Graphics2D) g.create();
      c.translate(x, y);
      return c;
    }
  }

  private void buildNav() {
    for (int i = 0; i < ORDER.length; i++) {
      final int index = ORDER[i];
      nav[index] = new NavItem(NAMES[index], ICONS[index], () -> showPage(index));
      nav[index].setName("nav." + index);
      nav[index].setToolTipText(NAMES[index] + "  (Ctrl+" + (i + 1) + ")");
      tabs[index] = new NavItem(NAMES[index].equals("AI assistant") ? "Assistant" : NAMES[index].equals("Monthly plan") ? "Plan" : NAMES[index], ICONS[index], () -> showPage(index));
      tabs[index].tab = true;
      tabs[index].setName("tab." + index);
      tabs[index].setToolTipText(NAMES[index]);
    }
    logo = new LogoView();
    logo.setName("top.logo");
  }

  private static JComponent tile(int size) {
    JComponent tile =
        new JComponent() {
          @Override
          protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            int s = Math.min(getWidth(), getHeight());
            g2.setColor(Theme.PRIMARY);
            g2.fillRoundRect(0, 0, s, s, s / 2, s / 2);
            // A mint coin with a ledger line: the brand mark.
            g2.setColor(Theme.MINT);
            double d = s * 0.5;
            g2.fill(new java.awt.geom.Ellipse2D.Double((s - d) / 2, (s - d) / 2, d, d));
            g2.setColor(Theme.PRIMARY);
            g2.setStroke(new BasicStroke(Math.max(1.6f, s / 18f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new java.awt.geom.Line2D.Double(s * 0.4, s * 0.5, s * 0.6, s * 0.5));
            g2.dispose();
          }
        };
    Dimension d = new Dimension(size, size);
    tile.setPreferredSize(d);
    tile.setMaximumSize(d);
    tile.setMinimumSize(d);
    tile.setName("top.tile");
    tile.setToolTipText("Lunch Ledger");
    return tile;
  }

  /**
   * The top bar: brand on the left, the page pills in the middle, money left and the profile on the
   * right. When space runs short it drops the money pill first, then centring.
   */
  final class TopBar extends JPanel {
    final JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
    final JPanel pills = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
    final JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
    JComponent status;

    TopBar() {
      super(null);
      setOpaque(true);
      setBackground(BG);
      setName("topbar");
      for (JPanel p : new JPanel[] {left, pills, right}) {
        p.setOpaque(false);
        add(p);
      }
      pills.setName("top.pills");
    }

    private int pad() {
      return getWidth() < 700 ? 16 : 28;
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(10, mode == Mode.PHONE ? 60 : 76);
    }

    @Override
    public void doLayout() {
      int w = getWidth(), h = getHeight(), pad = pad();
      if (status != null) status.setVisible(true);
      Dimension l = left.getPreferredSize(), p = pills.getPreferredSize();
      Dimension r = right.getPreferredSize();
      boolean showPills = pills.getComponentCount() > 0;
      int needed = l.width + (showPills ? p.width + 32 : 0) + r.width + 2 * pad;
      if (needed > w && status != null && mode != Mode.PHONE) {
        status.setVisible(false);
        r = right.getPreferredSize();
      }
      left.setBounds(pad, (h - l.height) / 2, l.width, l.height);
      right.setBounds(w - pad - r.width, (h - r.height) / 2, r.width, r.height);
      if (showPills) {
        int x = (w - p.width) / 2;
        int minX = pad + l.width + 16, maxX = w - pad - r.width - 16 - p.width;
        if (x < minX) x = minX;
        if (x > maxX) x = Math.max(minX, maxX);
        pills.setBounds(x, (h - p.height) / 2, p.width, p.height);
      } else pills.setBounds(0, 0, 0, 0);
    }
  }

  private void buildTopBar() {
    topTitle.setName("top.title");
    brandName.setName("top.brand");
  }

  private void buildBottomBar() {
    bottomBar.setOpaque(true);
    bottomBar.setBackground(CARD);
    bottomBar.setName("bottombar");
    bottomBar.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, RULE), new EmptyBorder(2, 6, 4, 6)));
    for (int index : ORDER) bottomBar.add(tabs[index]);
  }

  /** Places the top bar, the page and (on phones) the bottom tabs from the current width. */
  private final class Shell implements LayoutManager {
    public void addLayoutComponent(String name, Component comp) {}

    public void removeLayoutComponent(Component comp) {}

    public Dimension preferredLayoutSize(Container parent) {
      return parent.getSize();
    }

    public Dimension minimumLayoutSize(Container parent) {
      return new Dimension(320, 480);
    }

    public void layoutContainer(Container parent) {
      int w = parent.getWidth(), h = parent.getHeight();
      Mode next = modeFor(w);
      if (next != mode) {
        mode = next;
        refreshHeader();
      }
      boolean tabsShown = mode == Mode.PHONE && !inSetup && !editingProfile;
      if (bottomBar.isVisible() != tabsShown) bottomBar.setVisible(tabsShown);
      int th = topBar.getPreferredSize().height;
      int bh = tabsShown ? bottomBar.getPreferredSize().height : 0;
      topBar.setBounds(0, 0, w, th);
      bottomBar.setBounds(0, h - bh, w, bh);
      root.setBounds(0, th, w, Math.max(0, h - th - bh));
    }
  }

  /** Re-reads the width and lays the shell out again. */
  private void applyMode() {
    int w = getContentPane().getWidth();
    if (w <= 0) w = getWidth();
    Mode next = modeFor(w);
    if (next != mode) mode = next;
    refreshHeader();
    getContentPane().revalidate();
    getContentPane().repaint();
  }

  boolean phone() {
    return mode == Mode.PHONE;
  }

  /** Rebuilds the top bar for the current width: brand, page pills, money left and the profile chip. */
  void refreshHeader() {
    boolean pagesShown = !inSetup && !editingProfile;
    topBar.left.removeAll();
    topBar.pills.removeAll();
    topBar.right.removeAll();
    topBar.status = null;
    topBar.left.add(tile(mode == Mode.PHONE ? 34 : 38));
    if (mode == Mode.PHONE && pagesShown) {
      topTitle.setText(NAMES[current]);
      topBar.left.add(topTitle);
    } else if (mode == Mode.FULL || !pagesShown) {
      Col words = new Col();
      words.put(brandName);
      JLabel sub = label(editingProfile ? "Profile and plan" : "Student budget planner", 12, MUTED);
      words.put(sub);
      topBar.left.add(words);
      if (mode == Mode.FULL && logo != null && pagesShown) {
        JComponent bar = new JComponent() {
          @Override
          protected void paintComponent(Graphics g) {
            g.setColor(RULE);
            g.fillRect(0, 4, 1, getHeight() - 8);
          }
        };
        bar.setPreferredSize(new Dimension(1, 30));
        bar.setName("top.divider");
        topBar.left.add(bar);
        topBar.left.add(logo);
      }
    }
    if (pagesShown && mode != Mode.PHONE) for (int index : ORDER) topBar.pills.add(nav[index]);
    if (pagesShown && service.data() != null) {
      BudgetService.Budget b = service.budget();
      String text = b.deficit() > 0 ? "Deficit " + rm(b.deficit()) : rm(b.available()) + " left";
      Tone tone = b.deficit() > 0 ? Tone.BAD : b.available() > 0 ? Tone.OK : Tone.NEUTRAL;
      Pill status = pill(text, tone);
      status.setName("top.status");
      status.setToolTipText("Money left for food this month");
      topBar.right.add(status);
      topBar.status = status;
    }
    if (!inSetup && profile != null) {
      String first = profile.name().strip().split("\\s+")[0];
      UserChip user = new UserChip(profile, mode == Mode.FULL);
      user.setName("top.user");
      user.setToolTipText("Profile and reset");
      user.getAccessibleContext().setAccessibleName("Profile menu for " + first);
      user.setEnabled(!editingProfile);
      user.addActionListener(e -> openUserMenu(user));
      topBar.right.add(user);
    }
    invalidateTree(topBar);
    topBar.revalidate();
    topBar.repaint();
  }

  /** The avatar with initials, and on wide layouts the name and campus beside it. */
  static final class UserChip extends JButton {
    private final Profile who;
    private final boolean full;
    private boolean hover;

    UserChip(Profile who, boolean full) {
      super(who.name());
      this.who = who;
      this.full = full;
      setContentAreaFilled(false);
      setBorderPainted(false);
      setFocusPainted(false);
      setOpaque(false);
      setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
      addMouseListener(
          new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
              hover = true;
              repaint();
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
              hover = false;
              repaint();
            }
          });
    }

    static String initials(String name) {
      String[] parts = name.strip().split("\\s+");
      String a = parts[0].isEmpty() ? "?" : parts[0].substring(0, 1);
      String b = parts.length > 1 && !parts[parts.length - 1].isEmpty() ? parts[parts.length - 1].substring(0, 1) : "";
      return (a + b).toUpperCase(java.util.Locale.ENGLISH);
    }

    @Override
    public Dimension getPreferredSize() {
      return full ? new Dimension(Math.min(240, 84 + Math.max(getFontMetrics(sans(14, Font.BOLD)).stringWidth(who.name()), getFontMetrics(sans(12, Font.PLAIN)).stringWidth(who.campus()))), 48) : new Dimension(44, 44);
    }

    @Override
    public Dimension getMaximumSize() {
      return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics gr) {
      Graphics2D g = (Graphics2D) gr.create();
      smooth(g);
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      int w = getWidth(), h = getHeight();
      if (full && hover && isEnabled()) {
        g.setColor(Color.WHITE);
        g.fillRoundRect(0, 0, w - 1, h - 1, h, h);
      }
      int d = 38, x = full ? 5 : (w - d) / 2, y = (h - d) / 2;
      g.setColor(isEnabled() ? Theme.MINT : Theme.SUBTLE);
      g.fillOval(x, y, d, d);
      g.setColor(isEnabled() ? INK : Theme.DISABLED);
      g.setFont(sans(13, Font.BOLD));
      FontMetrics fm = g.getFontMetrics();
      String in = initials(who.name());
      g.drawString(in, x + (d - fm.stringWidth(in)) / 2, y + (d - fm.getHeight()) / 2 + fm.getAscent());
      if (!full && hover && isEnabled()) {
        g.setColor(Theme.OUTLINE);
        g.drawOval(x, y, d - 1, d - 1);
      }
      if (full) {
        int tx = x + d + 10;
        g.setFont(sans(14, Font.BOLD));
        g.setColor(isEnabled() ? INK : Theme.DISABLED);
        FontMetrics f1 = g.getFontMetrics();
        String name = fit(who.name(), f1, w - tx - 28);
        String sub = who.campus().isBlank() ? "View profile" : who.campus();
        g.drawString(name, tx, h / 2 - 2);
        g.setFont(sans(12, Font.PLAIN));
        FontMetrics f2 = g.getFontMetrics();
        g.setColor(MUTED);
        g.drawString(fit(sub, f2, w - tx - 28), tx, h / 2 + f2.getAscent());
        Graphics2D c = (Graphics2D) g.create();
        c.translate(w - 24, (h - 16) / 2);
        Icons.paint(c, Icons.CHEVRON, 16, MUTED);
        c.dispose();
      }
      if (isFocusOwner()) {
        g.setColor(Theme.RING);
        g.setStroke(new BasicStroke(1.5f));
        if (full) g.drawRoundRect(1, 1, w - 3, h - 3, h - 2, h - 2);
        else g.drawOval(x - 2, y - 2, d + 3, d + 3);
      }
      g.dispose();
    }

    private static String fit(String s, FontMetrics fm, int max) {
      if (fm.stringWidth(s) <= max) return s;
      while (s.length() > 1 && fm.stringWidth(s + "…") > max) s = s.substring(0, s.length() - 1);
      return s + "…";
    }
  }

  private void openUserMenu(Component anchor) {
    JPopupMenu m = new JPopupMenu();
    JMenuItem who = new JMenuItem("Edit profile and plan", Icons.icon(Icons.USER, 18, MUTED));
    who.setName("top.profile");
    who.addActionListener(e -> showProfile());
    m.add(who);
    m.addSeparator();
    JMenuItem reset = new JMenuItem("Reset and start over", Icons.icon(Icons.RESET, 18, BAD));
    reset.setForeground(BAD);
    reset.setName("top.reset");
    reset.addActionListener(e -> confirmReset());
    m.add(reset);
    userMenu = m;
    m.show(anchor, anchor.getWidth() - m.getPreferredSize().width, anchor.getHeight() + 6);
  }

  JPopupMenu userMenu() {
    return userMenu;
  }

  void openProfile() {
    showProfile();
  }

  private void showProfile() {
    editingProfile = true;
    profilePage.add(new OnboardingPane(this, true));
    cards.show(root, "profile");
    for (NavItem button : nav) {
      button.setEnabled(false);
      button.setCurrent(false);
    }
    applyMode();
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
        "Reset and start over?",
        "This permanently deletes your profile, every saved monthly plan, all receipts and their"
            + " history, your cart and this chat. You will go back to the welcome steps. This cannot"
            + " be undone.",
        "Delete everything",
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
    applyMode();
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
    applyMode();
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
      boolean enabled = i == PLAN || service.data() != null;
      nav[i].setEnabled(enabled);
      nav[i].setCurrent(i == index);
      tabs[i].setEnabled(enabled);
      tabs[i].setCurrent(i == index);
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
    page = pane;
    host.removeAll();
    host.add(pane, BorderLayout.CENTER);
    topTitle.setText(NAMES[index]);
    refreshHeader();
    host.revalidate();
    host.repaint();
  }

  /** Opens the AI assistant and sends {@code text} there. */
  void askAssistant(String text) {
    showPage(CHAT);
    if (chat != null) SwingUtilities.invokeLater(() -> chat.ask(text));
  }

  /** The page name, for page headers. */
  static String pageName(int index) {
    return NAMES[index];
  }

  /** Refreshes the cart summary on the dashboard after the cart changes elsewhere. */
  void refreshCart() {
    if (page instanceof FinderPane f) f.refreshCart();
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
