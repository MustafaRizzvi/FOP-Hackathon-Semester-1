package campus.ui;

import campus.ai.ChatInterpreter;
import campus.io.StorageException;
import campus.io.Store;
import campus.model.*;
import campus.service.LedgerService;
import campus.service.MealFinder;
import campus.service.Review;
import com.sun.net.httpserver.HttpServer;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Drives the real Swing application under a virtual display. Every state in the interaction
 * checklist is reached through the same controls a student would use, asserted, and saved as a
 * PNG. Run: xvfb-run -a java -cp build/classes:build/tests campus.ui.UiChecks WIDTH HEIGHT OUTDIR
 */
public final class UiChecks {
  static int passed, failed;
  static int width, height;
  static Path out;
  static final ZoneId KL = LedgerService.KL;

  // ------------------------------------------------------------ reporting

  static void check(boolean ok, String what) {
    if (ok) passed++;
    else failed++;
    System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
  }

  // ------------------------------------------------------------ swing helpers

  static void edt(Runnable r) throws Exception {
    SwingUtilities.invokeAndWait(r);
  }

  static void later(Runnable r) {
    SwingUtilities.invokeLater(r);
  }

  static void settle() throws Exception {
    Thread.sleep(450);
    edt(() -> {});
    Thread.sleep(150);
    edt(() -> {});
  }

  static void collect(Component c, java.util.function.Consumer<Component> f) {
    f.accept(c);
    if (c instanceof Container k) for (Component x : k.getComponents()) collect(x, f);
  }

  static Component find(String name) {
    Component[] hit = new Component[1];
    for (Window w : Window.getWindows())
      if (w.isShowing()) collect(w, c -> { if (name.equals(c.getName()) && hit[0] == null) hit[0] = c; });
    return hit[0];
  }

  static Component find(Component w, String name) {
    Component[] hit = new Component[1];
    collect(w, c -> { if (name.equals(c.getName()) && hit[0] == null) hit[0] = c; });
    return hit[0];
  }

  static String texts(Component root) {
    StringBuilder s = new StringBuilder();
    collect(root, c -> {
      if (!c.isShowing() && !(c instanceof Window)) return;
      if (c instanceof JLabel l) s.append(l.getText()).append('\n');
      else if (c instanceof JTextArea a && !(c.getName() != null && c.getName().equals("chat.input"))) s.append(a.getText()).append('\n');
      else if (c instanceof AbstractButton b) s.append(b.getText()).append('\n');
      else if (c instanceof JTable t) for (int r = 0; r < t.getRowCount(); r++) for (int k = 0; k < t.getColumnCount(); k++) s.append(t.getValueAt(r, k)).append('\n');
    });
    return s.toString();
  }

  static String screenTexts() {
    StringBuilder s = new StringBuilder();
    for (Window w : Window.getWindows()) if (w.isShowing()) s.append(texts(w));
    return s.toString();
  }

  static void click(String name) throws Exception {
    Component c = find(name);
    // on phone widths the page pills move to the bottom tab bar
    if ((c == null || !c.isShowing()) && name.startsWith("nav.")) {
      Component tab = find("tab." + name.substring(4));
      if (tab != null && tab.isShowing()) c = tab;
    }
    if (c == null) throw new IllegalStateException("No component named " + name);
    later(((AbstractButton) c)::doClick);
  }

  static void clickText(Component w, String text) throws Exception {
    Component[] hit = new Component[1];
    collect(w, c -> { if (c instanceof AbstractButton b && text.equals(b.getText()) && hit[0] == null) hit[0] = c; });
    if (hit[0] == null) throw new IllegalStateException("No button '" + text + "' in " + title(w));
    later(((AbstractButton) hit[0])::doClick);
  }

  static String title(Component w) {
    if (w instanceof Sheet s) return s.title;
    if (w instanceof Toast t) { Component l = find(t, "toast.title"); return l instanceof JLabel j ? j.getText() : ""; }
    return w instanceof Dialog d ? d.getTitle() : w instanceof Frame f ? f.getTitle() : "";
  }

  /** The in-window sheet, toast or (legacy) dialog whose title starts with {@code prefix}. */
  static Component showing(String prefix) {
    Component[] hit = new Component[1];
    try {
      edt(() -> {
        for (Sheet s : Sheet.all()) if (!s.isClosed() && s.isShowing() && s.title.startsWith(prefix)) hit[0] = s;
        Toast t = Toast.current();
        if (hit[0] == null && t != null && t != seenToast && t.isShowing() && title(t).startsWith(prefix)) hit[0] = t;
        if (hit[0] == null)
          for (Window w : Window.getWindows())
            if (w.isShowing() && w instanceof Dialog && title(w).startsWith(prefix)) hit[0] = w;
      });
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
    return hit[0];
  }

  static Toast seenToast;

  static Component await(String prefix) throws Exception {
    for (int i = 0; i < 120; i++) {
      Component c = showing(prefix);
      if (c != null) {
        if (c instanceof Toast t) seenToast = t;
        Thread.sleep(300);
        edt(() -> {});
        return c;
      }
      Thread.sleep(100);
    }
    throw new IllegalStateException("Panel not shown: " + prefix);
  }

  static void awaitGone(String prefix) throws Exception {
    for (int i = 0; i < 120; i++) {
      boolean there = showing(prefix) != null;
      if (!there) {
        settle();
        return;
      }
      Thread.sleep(100);
    }
    throw new IllegalStateException("Panel still shown: " + prefix);
  }

  static void setText(String name, String value) throws Exception {
    Component c = find(name);
    edt(() -> ((javax.swing.text.JTextComponent) c).setText(value));
  }

  static void shot(Component c, String name) throws Exception {
    Thread.sleep(250);
    BufferedImage[] img = new BufferedImage[1];
    edt(() -> {
      Container root = c instanceof RootPaneContainer r ? r.getContentPane() : (Container) c;
      img[0] = new BufferedImage(Math.max(1, root.getWidth()), Math.max(1, root.getHeight()), BufferedImage.TYPE_INT_RGB);
      Graphics2D g = img[0].createGraphics();
      root.paint(g);
      g.dispose();
    });
    Files.createDirectories(out);
    ImageIO.write(img[0], "png", out.resolve(width + "x" + height + "-" + name + ".png").toFile());
  }

  /** Nothing is cut off: no text is wider than its box and no box spills out of its parent. */
  static void noSideways(String screen) throws Exception {
    String[] bad = {""};
    int[] n = {0};
    edt(() -> {
      for (Window w : Window.getWindows())
        if (w.isShowing())
          collect(w, c -> {
            if (!c.isShowing() || c.getWidth() == 0) return;
            boolean text = c instanceof JLabel l && l.getText() != null && !l.getText().isEmpty() || c instanceof AbstractButton;
            // example prompts shorten with an ellipsis on purpose and show the full text as a tooltip
            boolean example = c.getName() != null && c.getName().endsWith(".example");
            if (text && !example && c.getPreferredSize().width > c.getWidth() + 1) {
              n[0]++;
              bad[0] += " [clipped " + c.getClass().getSimpleName() + " " + (c instanceof JLabel l ? l.getText() : ((AbstractButton) c).getText()) + " " + c.getPreferredSize().width + ">" + c.getWidth() + "]";
            }
            Container p = c.getParent();
            if (p != null && !(p instanceof JViewport) && !(p instanceof JLayeredPane) && !(p instanceof JRootPane) && c.getX() + c.getWidth() > p.getWidth() + 1) {
              n[0]++;
              bad[0] += " [overflow " + c.getClass().getSimpleName() + "]";
            }
            if (c instanceof JScrollPane sp && sp.getHorizontalScrollBar().isVisible()) { n[0]++; bad[0] += " [horizontal scrollbar]"; }
          });
    });
    check(n[0] == 0, screen + ": nothing is clipped at " + width + "x" + height + (n[0] == 0 ? "" : bad[0]));
  }

  /** The focus traversal policy visits the named controls in this order, so Tab reaches them all. */
  static void tabOrder(String screen, Component w0, String... names) throws Exception {
    Container w = (Container) w0;
    int[] at = new int[names.length];
    edt(() -> {
      FocusTraversalPolicy pol = w.getFocusTraversalPolicy();
      Component c = find(w, names[0]);
      int seen = 0;
      java.util.Arrays.fill(at, -1);
      at[0] = 0;
      for (int step = 1; step < 400 && c != null; step++) {
        c = pol.getComponentAfter(w, c);
        if (c == null) break;
        for (int i = 1; i < names.length; i++) if (at[i] < 0 && names[i].equals(c.getName())) at[i] = step;
      }
    });
    boolean ok = true;
    for (int i = 1; i < at.length; i++) ok &= at[i] > at[i - 1];
    check(ok, screen + ": Tab visits " + String.join(" > ", names) + " in order" + (ok ? "" : " " + java.util.Arrays.toString(at)));
  }

  /** Every control a student can reach has an accessible name, and Tab can reach all of them. */
  static void accessibility(String screen, Component root) throws Exception {
    int[] unnamed = {0};
    String[] which = {""};
    edt(() ->
      collect(root, c -> {
        if (!c.isShowing() || !c.isFocusable()) return;
        boolean control = c instanceof AbstractButton || c instanceof javax.swing.text.JTextComponent || c instanceof JComboBox || c instanceof JTable;
        if (!control || c.getParent() instanceof JComboBox || c.getParent() instanceof JViewport && !(c instanceof JTable)) return;
        if (c.getParent() != null && c.getParent().getParent() instanceof JComboBox) return;
        String n = c.getAccessibleContext().getAccessibleName();
        if (n == null || n.isBlank()) { unnamed[0]++; which[0] += " " + c.getClass().getSimpleName() + ":" + c.getName(); }
      }));
    check(unnamed[0] == 0, screen + ": every focusable control has an accessible name" + (unnamed[0] == 0 ? "" : " (" + which[0] + ")"));
  }

  // ------------------------------------------------------------ environments

  static final class Env {
    Desk desk;
    LedgerService service;
    Store store;
    Path dir;
  }

  static Clock clock(LocalDate date) {
    return Clock.fixed(date.atTime(12, 0).atZone(KL).toInstant(), KL);
  }

  static Env open(LocalDate date, ChatInterpreter ai, boolean demo, Path dir) throws Exception {
    Env e = new Env();
    e.dir = dir;
    edt(() -> {
      try {
        e.store = new Store(dir);
        e.service = new LedgerService(clock(date), e.store);
        e.desk = new Desk(e.service, ai, demo, () -> {});
        e.desk.setSize(width, height);
        e.desk.setLocation(0, 0);
        e.desk.setVisible(true);
      } catch (Exception ex) {
        throw new RuntimeException(ex);
      }
    });
    settle();
    return e;
  }

  static void close(Env e) throws Exception {
    edt(() -> {
      for (Window w : Window.getWindows()) if (w != e.desk && w.isShowing()) w.dispose();
      e.desk.dispose();
    });
    e.store.close();
  }

  static ChatInterpreter rehearsal() {
    return new ChatInterpreter(null, null, null, true);
  }

  static void saveDirect(Env e, long allowance, long rent, long commute, LocalDate... dates) throws Exception {
    YearMonth m = YearMonth.from(e.service.today());
    LocalDate[] slots = new LocalDate[Math.max(1, dates.length)];
    System.arraycopy(dates, 0, slots, 0, dates.length);
    Plan p = new Plan(m, allowance, rent, Plan.Mode.BUS, commute, 35, "ANY", "VEGETARIAN", slots, dates.length, true);
    e.service.savePlan(p);
  }

  // ------------------------------------------------------------ scenarios

  public static void main(String[] args) throws Exception {
    width = Integer.parseInt(args[0]);
    height = Integer.parseInt(args[1]);
    out = Path.of(args[2]);
    System.out.println("UI checks at " + width + "x" + height);
    SwingUtilities.invokeAndWait(Theme::install);
    try {
      if (args.length > 3 && args[3].equals("profile-reset")) {
        onboarding();
        if (failed > 0) throw new AssertionError(failed + " profile or reset UI checks failed");
        return;
      }
      december();
      onboarding();
      logo();
      looks();
      stateEmptySchedule();
      stateZeroBudget();
      stateExpiredDate();
      liveEndpoint();
    } catch (Throwable t) {
      t.printStackTrace();
      failed++;
    }
    System.out.println("UI checks: " + passed + " passed, " + failed + " failed");
    System.exit(failed == 0 ? 0 : 1);
  }

  /** Aina's December from the specification, through the real screens. */
  static void december() throws Exception {
    System.out.println("December walkthrough");
    Path dir = Files.createTempDirectory("ui-dec");
    Env e = open(LocalDate.of(2026, 12, 1), rehearsal(), true, dir);
    Desk d = e.desk;

    // --- Plan: calculation before save, inline validation, lock
    check(d.currentPage() == Desk.PLAN, "opens on the Monthly plan when no plan exists");
    String plan = screenTexts();
    check(plan.contains("RM 360.00 − RM 300.00 − RM 28.00 = RM 32.00 for food"), "plan shows the calculation before Save");
    check(plan.contains("4 lunches at RM 8.00 each"), "plan shows lunches and per-lunch cap before Save");
    shot(d, "01-plan");
    noSideways("plan");
    accessibility("plan", d);
    tabOrder("plan", d, "plan.allowance", "plan.rent", "plan.mode", "plan.commute", "plan.day.1", "plan.review");

    setText("plan.rent", "-1.00");
    setText("plan.commute", "");
    click("plan.review");
    settle();
    check(find("plan.rent").getAccessibleContext().getAccessibleDescription() != null, "negative rent gets a field error");
    check(find("plan.commute").getAccessibleContext().getAccessibleDescription() != null, "blank commute gets a field error");
    check(find("plan.allowance").getAccessibleContext().getAccessibleDescription() == null, "valid allowance is not flagged");
    check(!anyShowing("Review monthly plan"), "validation errors keep the student on the form (no dialog)");
    check(screenTexts().contains("Some fields need attention"), "a summary says fields need attention");
    check(e.service.data() == null, "nothing is saved while the form is invalid");
    shot(d, "02-plan-validation-errors");
    setText("plan.rent", "300.001");
    click("plan.review");
    settle();
    check(find("plan.rent").getAccessibleContext().getAccessibleDescription() != null, "a third decimal place gets a field error");
    setText("plan.rent", "300.00");
    setText("plan.commute", "28.00");
    settle();
    check(find("plan.rent").getAccessibleContext().getAccessibleDescription() == null, "editing a field clears its error");

    click("plan.review");
    Component review = await("Plan saved");
    check(texts(review).contains("RM 32.00"), "a notice confirms the saved food budget");
    shot(d, "03-plan-saved");
    check(e.service.data() != null, "Save plan writes the plan");
    check(d.currentPage() == Desk.FINDER, "saving moves to the Lunch finder");

    // --- Finder: spend and eat
    String finder = screenTexts();
    check(finder.contains("RM 8.00"), "finder shows the RM 8.00 cap");
    check(finder.contains("Tue, 1 Dec"), "finder shows the next lunch date");
    check(finder.contains(Style.longDate(LocalDate.of(2026, 12, 1))), "Dashboard shows today's Kuala Lumpur date");
    for (int i = 0; i < 60 && !screenTexts().contains("Recommended for you"); i++) Thread.sleep(100);
    finder = screenTexts();
    check(finder.contains("Recommended for you") && find("ondewei.limit") != null
        && !finder.contains("Demo menu"), "Dashboard embeds live recommendations and filters");
    check(finder.contains("How is this worked out?") && finder.contains("Log expense"), "Budget details and Log expense are in reach");
    check(((JLabel) find("top.status")).getText().equals("RM 32.00 left"), "the top bar shows RM 32.00 left");
    check(find("finder.hero") != null, "the Finder still shows the next planned lunch and cap");
    check(find("finder.lunchTime") == null && find("finder.update") == null
        && find("finder.trip") == null, "Finder has no lunch time controls");
    shot(d, "04-finder");
    noSideways("finder");
    accessibility("finder", d);
    click("finder.details");
    Component details = await("Budget details");
    String dt = texts(details);
    check(dt.contains("Rent, reserved") && dt.contains("Rent, paid") && dt.contains("RM 32.00 ÷ 4 lunches = RM 8.00"), "details list commitments, dates and the cap arithmetic");
    check(dt.contains("rounded down"), "details explain rounding");
    shot(details, "05-budget-details");
    clickText(details, "Close");
    awaitGone("Budget details");

    // --- Chat: rent, bus, clarification, lunch
    click("nav.2");
    settle();
    check(d.currentPage() == Desk.CHAT, "Log expense / nav opens Expense chat");
    shot(d, "06-chat");
    noSideways("chat");
    accessibility("chat", d);
    tabOrder("chat", d, "chat.input", "chat.send", "chat.manual");

    record("I paid RM 300 for rent.", "Review expense", "Saved T001");
    record("I paid RM 28 for a bus pass.", "Review expense", "Saved T002");
    check(e.service.data().revisionCount() == 2, "rent and bus pass are saved");
    check(e.service.budget().cap() == 800, "cap stays RM 8.00 after the commitments are paid");

    setText("chat.input", "Lunch and bus fare came to RM 12.");
    click("chat.send");
    settle();
    check(screenTexts().contains("How much was lunch and how much was the bus fare?"), "chat asks the clarifying question");
    check(!((AbstractButton) find("chat.confirm")).isEnabled(), "Confirm is disabled while the split is unresolved");
    shot(d, "07-chat-clarification");
    click("chat.cancel");
    settle();
    check(e.service.data().revisionCount() == 2, "cancelling after clarification records nothing");

    setText("chat.input", "I spent RM 8.50 on lunch at the canteen.");
    click("chat.send");
    Component lunch = await("Review expense");
    AbstractButton claim = (AbstractButton) find(lunch, "review.claim");
    check(claim.isEnabled() && !claim.isSelected(), "planned-lunch choice is available and starts unchecked");
    check(claim.getText().contains("Tue, 1 Dec"), "planned-lunch choice names the 1 Dec lunch");
    shot(lunch, "08-review-form");
    edt(() -> claim.doClick());
    check(claim.isSelected(), "student can tick the planned lunch");
    edt(() -> ((JTextField) find(lunch, "review.date")).setText("2026-11-30"));
    edt(() -> ((JTextField) find(lunch, "review.date")).setText("2026-12-01"));
    check(!claim.isSelected(), "changing the date clears the planned-lunch choice");
    edt(() -> claim.doClick());
    later(((AbstractButton) find(lunch, "review.confirm"))::doClick);
    Component receipt = await("Saved T003");
    String rt = texts(receipt);
    check(rt.contains("T003") && rt.contains("RM 8.50"), "receipt shows entry ID and amount");
    check(rt.contains("RM 0.50 over the RM 8.00 plan"), "receipt compares with the planned cap");
    check(rt.contains("RM 23.50"), "receipt shows remaining funds");
    check(rt.contains("RM 7.83"), "receipt shows the next lunch cap");
    check(rt.contains("1 sen held"), "receipt shows the held sen");
    shot(receipt, "09-receipt");
    settle();
    check(e.service.budget().cap() == 783, "ledger now caps the next lunch at RM 7.83");
    check(((JLabel) find("top.status")).getText().equals("RM 23.50 left"), "the top bar updates to RM 23.50 left after the receipt");

    // --- AI failure falls back to manual review with a visible error
    setText("chat.input", "I bought lunch for 5 dollars");
    click("chat.send");
    for (int i = 0; i < 40 && !screenTexts().contains("Enter manually."); i++) Thread.sleep(100);
    settle();
    check(screenTexts().contains("Choose Enter manually"), "an unreadable message points the student to Enter manually");
    click("chat.manual");
    Component failure = await("Review expense");
    check(((JTextField) find(failure, "review.amount")).getText().isEmpty(), "manual form starts blank for the student to complete");
    shot(failure, "10-ai-failure-manual-review");
    // validation inside the form
    later(((AbstractButton) find(failure, "review.confirm"))::doClick);
    settle();
    check(find(failure, "review.amount").getAccessibleContext().getAccessibleDescription() != null, "empty amount is marked in the form");
    shot(failure, "11-review-validation-errors");
    edt(() -> { ((JTextField) find(failure, "review.amount")).setText("5.00"); ((JTextField) find(failure, "review.description")).setText("Snack"); });
    later(((AbstractButton) find(failure, "review.confirm"))::doClick);
    settle();
    check(find(failure, "review.category").getAccessibleContext().getAccessibleDescription() != null && texts(failure).contains("Choose an expense category"), "missing category is explained inline");
    clickText(failure, "Cancel");
    awaitGone("Review expense");
    check(e.service.data().revisionCount() == 3, "cancelling the manual form saves nothing");
    check(e.service.budget().cap() == 783, "the failed AI draft changed nothing");

    // --- Ledger
    click("nav.3");
    settle();
    check(d.currentPage() == Desk.LEDGER, "Month ledger opens");
    String ledger = screenTexts();
    check(ledger.contains("Total spent") && ledger.contains("Food spent") && ledger.contains("Food vs budget") && ledger.contains("Receipts"), "ledger shows four summary cards: total, food, food vs budget, receipts");
    check(find("ledger.chart.breakdown") != null && find("ledger.chart.pace") != null, "ledger shows the allowance breakdown and food pace charts");
    shot(d, "14-ledger");
    noSideways("ledger");
    accessibility("ledger", d);
    tabOrder("ledger", d, "ledger.search", "ledger.filter.ALL", "ledger.correct.T003", "ledger.history.T003");
    click("ledger.filter.FOOD");
    settle();
    check(find("ledger.row.T003") != null && find("ledger.row.T001") == null, "the Food filter lists exactly its receipt");
    check(((JLabel) find("ledger.count")).getText().contains("1 receipt"), "the filter count says 1 receipt");
    shot(d, "15-ledger-food");
    click("ledger.correct.T003");
    Component fix = await("Correct T003");
    check(((JTextField) find(fix, "review.amount")).getText().equals("8.50"), "correction opens the same review form with the saved values");
    check(((AbstractButton) find(fix, "review.claim")).isSelected(), "the saved planned-lunch link is preserved in the correction");
    edt(() -> ((JTextField) find(fix, "review.amount")).setText("8.20"));
    later(((AbstractButton) find(fix, "review.confirm"))::doClick);
    Component fixed = await("Saved T003");
    check(texts(fixed).contains("Corrected from RM 8.50"), "correction receipt names the earlier revision");
    settle();
    check(e.service.budget().cap() == 793, "correction recalculates the cap to RM 7.93");
    click("ledger.history.T003");
    Component history = await("T003 history");
    check(texts(history).contains("8.50") && texts(history).contains("8.20") && texts(history).contains("Current"), "history shows both revisions");
    shot(history, "16-ledger-history");
    clickText(history, "Close");
    awaitGone("T003 history");

    // --- Storage failure offers Retry
    click("nav.2");
    settle();
    setText("chat.input", "I paid RM 28 for a bus pass.");
    click("chat.send");
    Component third = await("Review expense");
    Path away = Path.of(dir + "-away");
    Files.move(dir, away);
    later(((AbstractButton) find(third, "review.confirm"))::doClick);
    Component retry = await("Could not save");
    check(texts(retry).contains("Retry") && texts(retry).contains("Cancel"), "storage error offers Retry and Cancel");
    shot(retry, "12-storage-retry");
    clickText(retry, "Cancel");
    awaitGone("Could not save");
    check(texts(third).contains("Not saved"), "cancelling keeps the form open and says nothing was saved");
    check(((AbstractButton) find(third, "review.confirm")).isEnabled(), "Confirm is available again after a failed save");
    shot(third, "13-storage-not-saved");
    Files.move(away, dir);
    later(((AbstractButton) find(third, "review.confirm"))::doClick);
    Component saved = await("Saved T004");
    check(saved != null, "after the problem is fixed the same form saves (Retry path)");
    settle();
    check(e.service.data().revisionCount() == 5, "exactly one new receipt exists after the failed and retried save");

    // --- Keyboard: tab order on the plan screen of a fresh month
    close(e);
  }

  static void page(Env e, int index) throws Exception {
    Desk d = e.desk;
    edt(() -> { if (d.settingUp()) d.finishSetup(); d.showPage(index); });
  }


  // ------------------------------------------------------------ onboarding

  static String stepText() {
    Component c = find("onb.step");
    return c == null ? "" : ((JLabel) c).getText();
  }

  static String fieldFlag(String name) {
    Component c = find(name);
    return c == null ? "missing" : c.getAccessibleContext().getAccessibleDescription();
  }

  static int snapshots(Path dir) throws Exception {
    try (var files = Files.list(dir)) {
      return (int) files.filter(f -> f.toString().endsWith(".txt")).count();
    }
  }

  /** Injects a reset failure before calling the same backend used by Main. */
  static ResetHandler resetFor(Env e, int[] calls, int[] failures) {
    return () -> {
      calls[0]++;
      if (failures[0] > 0) {
        failures[0]--;
        throw new StorageException("The data folder is locked.", null);
      }
      return e.service.reset();
    };
  }

  static void onboarding() throws Exception {
    System.out.println("Profile setup");
    Path dir = Files.createTempDirectory("ui-onb");
    Env e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, dir);
    Desk d = e.desk;
    check(d.settingUp(), "a first run without a plan opens the setup flow");
    check(find("nav.0") == null || !find("nav.0").isShowing(), "the top navigation is hidden during setup");
    check(find("top.user") == null, "no profile chip is shown before a profile exists");
    check(stepText().equals("Step 1 of 3"), "setup has three steps");
    check(find("onb.name") != null && find("onb.age") != null && find("onb.campus") != null, "Step 1 asks for display name, age and campus");
    check(find("onb.email") == null && find("onb.password") == null && find("onb.confirm") == null && find("onb.mode.signin") == null, "no email, password or sign-in controls exist");
    String first = screenTexts().replace("No account or sign-in is needed.", "");
    check(!first.toLowerCase().contains("password") && !first.toLowerCase().contains("email") && !first.toLowerCase().contains("sign in") && !first.toLowerCase().contains("account"), "no account wording appears on Step 1 apart from saying there is none");
    check(((AbstractButton) find("onb.demo")).getText().equals("Try it with a demo student (Aina)"), "a demo student (Aina) button is offered");
    shot(d, "30-onboarding-profile");
    noSideways("onboarding profile");
    accessibility("onboarding profile", d);
    tabOrder("onboarding profile", d, "onb.name", "onb.age", "onb.campus", "onb.demo");

    // validation
    click("onb.next");
    settle();
    check(fieldFlag("onb.name") != null && fieldFlag("onb.age") == null, "a blank name is marked on Display name only");
    check(stepText().equals("Step 1 of 3"), "Step 1 will not advance without a name");
    setText("onb.name", "Aina");
    setText("onb.age", "twenty");
    click("onb.next");
    settle();
    check(fieldFlag("onb.age") != null && fieldFlag("onb.name") == null, "a non-numeric age is marked on Age");
    shot(d, "31-onboarding-validation-error");
    setText("onb.age", "20");
    setText("onb.campus", "Universiti Malaya");
    click("onb.next");
    settle();
    check(stepText().equals("Step 2 of 3"), "a valid profile advances to Step 2");
    check(d.profile() != null && d.profile().name().equals("Aina") && d.profile().age().equals("20") && d.profile().campus().equals("Universiti Malaya"), "the profile is kept for the session");

    // step 2: commitments
    shot(d, "33-onboarding-commitments");
    noSideways("onboarding commitments");
    accessibility("onboarding commitments", d);
    click("onb.next");
    settle();
    check(find("plan.allowance").getAccessibleContext().getAccessibleDescription() != null, "blank allowance is marked on Step 2");
    check(stepText().equals("Step 2 of 3"), "Step 2 will not advance while fields are invalid");
    shot(d, "34-onboarding-commitments-errors");
    setText("plan.allowance", "360.00");
    setText("plan.rent", "300.00");
    setText("plan.commute", "28.00");
    check(find("plan.minutes") == null, "onboarding does not ask for commute minutes");
    click("onb.next");
    settle();
    check(stepText().equals("Step 3 of 3"), "valid commitments advance to Step 3");
    check(((AbstractButton) find("onb.next")).getText().strip().startsWith("Save and start"), "the last step's action reads Save and start");
    String sum = screenTexts();
    check(sum.contains("Aina") && sum.contains("Universiti Malaya"), "summary shows the student's name and campus");
    check(sum.contains("RM 360.00 − RM 300.00 − RM 28.00 = RM 32.00 for food"), "summary shows the food budget");
    for (int day : new int[] {1, 8, 15, 22}) click("plan.day." + day);
    settle();
    check(screenTexts().contains("4 lunches at RM 8.00 each"), "summary updates when lunch dates are chosen");
    check(screenTexts().contains("Any category"), "summary lists the meal preferences");
    shot(d, "35-onboarding-meals-summary");
    noSideways("onboarding meals");
    accessibility("onboarding meals", d);
    click("onb.back");
    settle();
    check(stepText().equals("Step 2 of 3") && ((JTextField) find("plan.allowance")).getText().equals("360.00"), "Back keeps what was entered");
    click("onb.back");
    settle();
    check(((JTextField) find("onb.name")).getText().equals("Aina"), "Back to Step 1 keeps the name");
    click("onb.next");
    settle();
    click("onb.next");
    settle();

    // finish: explicit lock, then the dashboard
    click("onb.next");
    for (int i = 0; i < 50 && d.settingUp(); i++) Thread.sleep(100);
    settle();
    check(e.service.data() != null && !d.settingUp(), "Save and start saves the plan and opens the dashboard");
    check(d.currentPage() == Desk.FINDER, "the dashboard opens on the Lunch finder");
    check(((AbstractButton) find("top.user")).getText().equals("Aina"), "the top bar shows the profile chip with the student's name");
    check(((JLabel) find("top.status")).getText().equals("RM 32.00 left"), "the top bar shows the live food budget after setup");
    shot(d, "36-dashboard-with-profile");
    noSideways("finder with profile");

    // profile menu
    click("top.user");
    settle();
    int items = 0;
    for (Component c : d.userMenu().getComponents()) if (c instanceof JMenuItem) items++;
    check(items == 2 && find("top.profile") != null && find("top.reset") != null, "the chip menu has exactly Profile and Reset and Restart");
    check(find("top.signout") == null && find("top.signin") == null, "there is no sign-out or sign-in");
    check(((AbstractButton) find("top.reset")).getText().equals("Reset and start over"), "the reset action is labelled Reset and start over");
    shot(d.userMenu(), "36b-profile-menu");
    click("top.profile");
    settle();
    check(screenTexts().contains("Profile") && find("profile.cancel").isShowing(),
        "Profile opens as an in-app page");
    check(((JTextField) find("onb.name")).getText().equals("Aina")
        && ((JTextField) find("onb.age")).getText().equals("20")
        && ((JTextField) find("onb.campus")).getText().equals("Universiti Malaya"),
        "Profile prefills saved student details");
    setText("onb.name", "Discard me");
    check(((JTextField) find("plan.allowance")).getText().equals("360.00"),
        "Profile prefills the current allowance");
    check(find("plan.minutes") == null, "Profile does not ask for commute minutes");
    setText("plan.allowance", "400.00");
    click("profile.cancel");
    settle();
    check(d.profile().name().equals("Aina") && e.service.data().plan.allowance == 36000,
        "Profile Cancel discards both name and allowance edits");

    e.service.confirm(e.service.review(null), "5.00", "2026-12-01", Category.FOOD, "Lunch", true);
    var catalogue = MealFinder.loadOndewei();
    for (int i = 0; i < catalogue.itemCount(); i++) {
      var item = catalogue.items()[i];
      if (item.priceSen() >= 0) {
        d.ondeweiCart.add(item, 1);
        break;
      }
    }
    var cart = d.ondeweiCart;
    long cartTotal = cart.totalSen();
    click("top.user");
    settle();
    click("top.profile");
    settle();
    setText("onb.name", "Aina Updated");
    setText("plan.allowance", "400.00");
    settle();
    check(!find("plan.day.1").isEnabled() && ((AbstractButton) find("plan.day.1")).isSelected(),
        "The planned date linked to a receipt stays selected");
    click("plan.tag.VEGETARIAN");
    click("onb.next");
    settle();
    check(d.profile().name().equals("Aina Updated") && e.service.data().plan.allowance == 40000,
        "Saving Profile updates the displayed name and allowance");
    check(((JLabel) find("top.status")).getText().equals("RM 67.00 left"),
        "Saving Profile updates the header budget immediately");
    check(d.ondeweiCart == cart && cart.totalSen() == cartTotal && e.service.data().revisionCount() == 1,
        "Saving Profile preserves the cart and linked receipt");
    check(texts(find("finder.recommendations")).contains("RM 22.33")
        && texts(find("finder.recommendations")).contains("Vegetarian"),
        "Recommendations use the revised allowance and dietary tags");

    // reset: cancel, storage failure, retry, success
    int[] calls = {0}, fails = {0};
    final Env env1 = e;
    edt(() -> d.useResetHandler(resetFor(env1, calls, fails)));
    click("top.user");
    settle();
    click("top.reset");
    Component ask = await("Reset and start over?");
    check(texts(ask).contains("profile") && texts(ask).contains("monthly plan")
        && texts(ask).contains("receipts") && texts(ask).contains("cart"),
        "the confirmation explains what will be cleared");
    check(texts(ask).contains("Cancel") && texts(ask).contains("Delete everything"), "the confirmation offers Cancel and Reset & Restart");
    check(SwingUtilities.getRootPane(ask).getDefaultButton().getText().equals("Cancel"), "Enter chooses Cancel, not the destructive button");
    shot(ask, "38-reset-confirm");
    clickText(ask, "Cancel");
    awaitGone("Reset and start over?");
    check(calls[0] == 0 && !d.settingUp() && e.service.data().revisionCount() == 1
        && d.ondeweiCart == cart && snapshots(dir) > 0, "Reset Cancel preserves the receipts and cart");

    fails[0] = 1;
    click("top.user");
    settle();
    click("top.reset");
    ask = await("Reset and start over?");
    clickText(ask, "Delete everything");
    Component bad = await("Could not reset");
    check(texts(bad).contains("The data folder is locked."), "a failed reset shows the storage error");
    shot(bad, "39-reset-failed");
    clickText(bad, "Cancel");
    awaitGone("Could not reset");
    check(calls[0] == 1 && !d.settingUp() && snapshots(dir) > 0 && e.service.data() != null, "after a failed reset the data is intact and the dashboard stays");

    fails[0] = 1;
    click("top.user");
    settle();
    click("top.reset");
    ask = await("Reset and start over?");
    clickText(ask, "Delete everything");
    bad = await("Could not reset");
    clickText(bad, "Retry");
    awaitGone("Could not reset");
    settle();
    check(calls[0] == 3, "Retry runs the handler again");
    check(d.settingUp() && stepText().equals("Step 1 of 3"), "a successful reset returns to Step 1 of the setup");
    check(((JTextField) find("onb.name")).getText().isEmpty() && ((JTextField) find("onb.campus")).getText().isEmpty(), "the setup form is empty after a reset");
    check(snapshots(dir) == 0 && d.service == e.service && d.service.data() == null, "the plan and ledger are gone and the new ledger is in use");
    check(d.profile() == null && find("top.user") == null && find("top.status") == null, "the profile chip and budget pill are gone");
    check(d.ondeweiCart != cart && d.ondeweiCart.totalSen() == 0, "Reset replaces the current cart");
    shot(d, "40-after-reset");
    close(e);
    e = open(LocalDate.of(2026, 12, 1), rehearsal(), true, dir);
    check(e.desk.settingUp() && e.service.data() == null && e.desk.profile() == null,
        "Relaunch after reset opens onboarding even in demo mode");
    close(e);

    System.out.println("Demo profile button");
    dir = Files.createTempDirectory("ui-onb3");
    e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, dir);
    click("onb.demo");
    settle();
    check(stepText().equals("Step 2 of 3") && ((JTextField) find("plan.allowance")).getText().equals("360.00"), "the demo button prefills Aina's December and moves to Step 2");
    check(e.desk.profile() != null && e.desk.profile().name().equals("Aina") && e.desk.profile().campus().equals("Universiti Malaya"), "the demo button sets Aina's profile");
    close(e);

    System.out.println("Reset without a handler");
    dir = Files.createTempDirectory("ui-onb4");
    e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, dir);
    saveDirect(e, 36000, 30000, 2800, LocalDate.of(2026, 12, 1));
    final Desk d4 = e.desk;
    edt(() -> d4.setProfile(new Profile("Aina", "", "")));
    page(e, Desk.FINDER);
    settle();
    click("top.user");
    settle();
    click("top.reset");
    ask = await("Reset and start over?");
    clickText(ask, "Delete everything");
    Component none = await("Reset is not connected");
    check(texts(none).contains("nothing was cleared"), "without a handler the app says nothing was cleared");
    clickText(none, "Close");
    awaitGone("Reset is not connected");
    check(!d4.settingUp() && e.service.data() != null, "without a handler nothing changes");
    close(e);

    System.out.println("Restart with a saved plan");
    Path again = Files.createTempDirectory("ui-onb5");
    e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, again);
    saveDirect(e, 36000, 30000, 2800, LocalDate.of(2026, 12, 1));
    close(e);
    e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, again);
    check(!e.desk.settingUp() && e.desk.currentPage() == Desk.FINDER, "an existing plan skips setup");
    check(((AbstractButton) find("top.user")).getText().equals("Student"), "without a stored name the chip reads Student");
    close(e);
  }

  static BufferedImage paint(JComponent c, int w, int h) {
    c.setSize(w, h);
    c.doLayout();
    BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = img.createGraphics();
    c.paint(g);
    g.dispose();
    return img;
  }

  static boolean near(int rgb, int r, int g, int b, int tol) {
    return Math.abs(((rgb >> 16) & 255) - r) <= tol && Math.abs(((rgb >> 8) & 255) - g) <= tol && Math.abs((rgb & 255) - b) <= tol;
  }

  static int inked(BufferedImage img) {
    int n = 0;
    for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) if ((img.getRGB(x, y) >>> 24) > 40) n++;
    return n;
  }

  static void logo() throws Exception {
    System.out.println("Logo and header");
    LogoView real = new LogoView();
    check(real.usingImage(), "the real img-logo-UM.png is found in src/main/resources/campus/ui");
    Dimension size = real.getPreferredSize();
    check(size.height == 28 && Math.abs(size.width - Math.round(1193 * 28.0 / 375)) <= 1, "the logo is 28px tall and keeps its aspect ratio (" + size.width + "x" + size.height + ")");
    check(inked(paint(real, size.width, size.height)) > 400, "the logo paints visible pixels");
    LogoView crest = new LogoView(null);
    check(!crest.usingImage() && inked(paint(crest, crest.getPreferredSize().width, crest.getPreferredSize().height)) > 300, "a painted UM crest stands in when the file is missing");
    check(crest.getPreferredSize().height == 28, "the fallback crest is also 28px tall");

    Path dir = Files.createTempDirectory("ui-logo");
    int keepW = width, keepH = height;
    width = Math.max(width, 1280);
    height = Math.max(height, 800);
    Env e = open(LocalDate.of(2026, 12, 1), rehearsal(), true, dir);
    width = keepW;
    height = keepH;
    Desk d = e.desk;
    Component logo = find("top.logo"), divider = find("top.divider");
    check(logo != null && divider != null, "the header shows the logo and a divider");
    Component[] brand = new Component[1];
    collect(d.getRootPane(), c -> { if (c instanceof JLabel l && "Lunch Ledger".equals(l.getText())) brand[0] = c; });
    Point pl = SwingUtilities.convertPoint(logo, 0, 0, d.getRootPane()), pd = SwingUtilities.convertPoint(divider, 0, 0, d.getRootPane()), pb = SwingUtilities.convertPoint(brand[0], 0, 0, d.getRootPane());
    check(pb.x + brand[0].getWidth() <= pd.x && pd.x + 1 <= pl.x, "the logo sits to the right of Lunch Ledger, after the divider");
    check(divider.getWidth() == 1, "the divider is 1px wide");
    check(pl.y >= 0 && pl.y + logo.getHeight() <= 76, "the logo fits inside the 76px bar");
    check(logo.getAccessibleContext().getAccessibleName().equals("Universiti Malaya"), "the logo has an accessible name");
    shot(d, "41-header-logo");
    close(e);
  }

  static void looks() throws Exception {
    System.out.println("Black and mint painting");
    Style.Card card = new Style.Card(Style.CARD, Style.RULE, 20, 22, true);
    BufferedImage c = paint(card, 200, 100);
    int shade = 0;
    for (int y = c.getHeight() - 4; y < c.getHeight(); y++) {
      int a = c.getRGB(100, y) >>> 24;
      if (a > 0 && a < 60) shade = a;
    }
    check(shade > 0, "a floating card paints a soft shadow under its body");
    check(near(c.getRGB(100, 50), 255, 255, 255, 2), "the card body is pure white");
    Style.HeroCard hero = new Style.HeroCard(20, 24);
    BufferedImage h = paint(hero, 400, 160);
    int tl = (h.getRGB(30, 30) >> 16) & 255, br = (h.getRGB(360, 130) >> 16) & 255;
    check(tl > br + 15, "the hero card fades diagonally from white to sky blue");
    Style.DayBtn today = new Style.DayBtn(7, true), sel = new Style.DayBtn(8, false);
    sel.setSelected(true);
    BufferedImage t = paint(today, 32, 38);
    boolean ring = false;
    for (int y = 0; y < 38; y++) ring |= near(t.getRGB(16, y), 0x14, 0x16, 0x13, 40) && (t.getRGB(16, y) >>> 24) > 200;
    check(ring, "today is drawn with an ink circle");
    BufferedImage s = paint(sel, 32, 38);
    check(near(s.getRGB(16, 4), 0xEA, 0xFA, 0xED, 6), "a selected lunch date has a soft mint fill");
    Style.Chip chip = new Style.Chip("Rice");
    chip.setSelected(true);
    BufferedImage ch = paint(chip, 80, 34);
    check(near(ch.getRGB(8, 17), 0xEA, 0xFA, 0xED, 8), "a selected chip has a soft mint fill");
    // outlines sit inside the bounds, so no clip can shave the top or bottom arc
    Style.Btn outline = new Style.Btn("Enter manually", Style.Kind.SECONDARY, null);
    BufferedImage ob = paint(outline, 150, 36);
    int mid = 75;
    check((ob.getRGB(mid, 1) >>> 24) > 100 && (ob.getRGB(mid, 34) >>> 24) > 100, "a pill outline is drawn one pixel inside its top and bottom edges");
    int edge = ob.getRGB(mid, 0) >>> 24;
    check(edge > 20 && edge < 200, "the stroke straddles rows 0 and 1 (partial coverage on the outer row), so the full arc is inside the bounds");
    Style.Pill badge = new Style.Pill("On plan", Style.Tone.OK);
    BufferedImage pb = paint(badge, 80, 26);
    check((pb.getRGB(40, 1) >>> 24) > 100 && (pb.getRGB(40, 24) >>> 24) > 100, "a status badge keeps its full top and bottom arcs");
    check("on".equals(System.getProperty("awt.useSystemAAFontSettings")), "greyscale text anti-aliasing is requested");
    Style.Btn primary = new Style.Btn("Go", Style.Kind.PRIMARY, null);
    check(near(paint(primary, 90, 40).getRGB(20, 20), 0x14, 0x16, 0x13, 6), "the primary pill button is ink black");
  }

  static boolean anyShowing(String prefix) {
    return showing(prefix) != null;
  }

  static void record(String message, String reviewTitle, String receiptTitle) throws Exception {
    setText("chat.input", message);
    click("chat.send");
    Component review = await(reviewTitle);
    later(((AbstractButton) find(review, "review.confirm"))::doClick);
    Component receipt = await(receiptTitle);
    settle();
  }

  static void stateEmptySchedule() throws Exception {
    System.out.println("Empty schedule");
    Path dir = Files.createTempDirectory("ui-empty");
    Env e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, dir);
    saveDirect(e, 36000, 30000, 2800);
    page(e, Desk.FINDER);
    settle();
    String t = screenTexts();
    check(t.contains("No lunches planned."), "empty schedule says No lunches planned.");
    check(!t.contains("Next lunch cap"), "no cap is shown without a lunch");
    check(t.contains("Residual balance"), "residual balance is shown instead of a cap");
    shot(e.desk, "17-finder-empty-schedule");
    noSideways("finder (empty)");
    page(e, Desk.PLAN);
    settle();
    check(find("plan.edit") != null && ((AbstractButton) find("plan.edit")).getText().equals("Edit plan"), "saved plan offers Edit plan (Profile)");
    shot(e.desk, "18-plan-locked");
    page(e, Desk.LEDGER);
    settle();
    check(screenTexts().contains("No receipts yet"), "empty ledger explains what to do");
    shot(e.desk, "19-ledger-empty");
    close(e);
  }

  static void stateZeroBudget() throws Exception {
    System.out.println("Zero budget");
    Path dir = Files.createTempDirectory("ui-zero");
    Env e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, dir);
    saveDirect(e, 0, 0, 0, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8));
    page(e, Desk.FINDER);
    settle();
    String t = screenTexts();
    check(t.contains("RM 0.00"), "zero budget shows RM 0.00 available");
    check(t.contains("Nothing is left for food"), "zero budget explains there is nothing left");
    shot(e.desk, "20-finder-zero-budget");
    close(e);

    System.out.println("Deficit");
    dir = Files.createTempDirectory("ui-deficit");
    e = open(LocalDate.of(2026, 12, 1), rehearsal(), false, dir);
    saveDirect(e, 3200, 0, 0, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 22));
    // a 33.00 food purchase, linked, as in the specification's boundary case
    Review r = e.service.review(null);
    e.service.confirm(r, "33.00", "2026-12-01", Category.FOOD, "Big lunch", true);
    page(e, Desk.FINDER);
    settle();
    t = screenTexts();
    check(t.contains("Deficit") && t.contains("RM 1.00"), "deficit of RM 1.00 is stated");
    check(t.contains("RM 0.00"), "cap is RM 0.00 with a deficit");
    shot(e.desk, "21-finder-deficit");
    close(e);
  }

  static void stateExpiredDate() throws Exception {
    System.out.println("Expired date");
    Path dir = Files.createTempDirectory("ui-expired");
    Env e = open(LocalDate.of(2026, 12, 1), rehearsal(), true, dir);
    saveDirect(e, 36000, 30000, 2800, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 22));
    close(e);
    Store later = new Store(dir);
    LedgerService svc = new LedgerService(clock(LocalDate.of(2026, 12, 2)), later);
    later.close();
    e = open(LocalDate.of(2026, 12, 2), rehearsal(), true, dir);
    page(e, Desk.FINDER);
    settle();
    String t = screenTexts();
    check(t.contains("1 planned lunch date has passed"), "an expired unfilled date is called out");
    check(t.contains("RM 10.66"), "cap is RM 10.66 for three remaining lunches");
    check(t.contains("2 sen rolls over"), "two sen are held for the next lunch");
    shot(e.desk, "22-finder-expired-date");
    close(e);
  }

  /** A slow live endpoint: the window must stay responsive while the model is thinking. */
  static void liveEndpoint() throws Exception {
    System.out.println("Live endpoint stays off the Swing thread");
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    String content = "{\\\"intent\\\":\\\"review_expense\\\",\\\"amount\\\":\\\"8.50\\\",\\\"date\\\":\\\"2026-12-01\\\",\\\"description\\\":\\\"Lunch\\\",\\\"category\\\":\\\"FOOD\\\"}";
    byte[] reply = ("{\"choices\":[{\"message\":{\"content\":\"" + content + "\"}}]}").getBytes(StandardCharsets.UTF_8);
    server.createContext("/v1/chat/completions", ex -> {
      try { Thread.sleep(1800); } catch (InterruptedException ignored) {}
      ex.getResponseHeaders().add("Content-Type", "application/json");
      ex.sendResponseHeaders(200, reply.length);
      try (OutputStream os = ex.getResponseBody()) { os.write(reply); }
    });
    server.start();
    try {
      String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/chat/completions";
      Path dir = Files.createTempDirectory("ui-live");
      Env e = open(LocalDate.of(2026, 12, 1), new ChatInterpreter(url, "test-model", "test-key", false), false, dir);
      saveDirect(e, 36000, 30000, 2800, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 22));
      page(e, Desk.CHAT);
      settle();
      setText("chat.input", "spent 8.50 on lunch");
      click("chat.send");
      long worst = 0;
      long end = System.currentTimeMillis() + 1500;
      while (System.currentTimeMillis() < end) {
        long t0 = System.nanoTime();
        edt(() -> {});
        worst = Math.max(worst, (System.nanoTime() - t0) / 1_000_000);
        Thread.sleep(50);
      }
      check(worst < 400, "Swing thread answered within " + worst + " ms while the model was busy");
      check(find("chat.busy") != null, "a busy message is visible while waiting");
      check(!((AbstractButton) find("chat.send")).isEnabled(), "Interpret is disabled while waiting");
      shot(e.desk, "23-chat-waiting-for-model");
      Component review = await("Review expense");
      check(((JTextField) find(review, "review.amount")).getText().equals("8.50"), "the live draft fills the review form");
      clickText(review, "Cancel");
      awaitGone("Review expense");
      close(e);

      System.out.println("Unreachable endpoint");
      dir = Files.createTempDirectory("ui-down");
      e = open(LocalDate.of(2026, 12, 1), new ChatInterpreter("http://127.0.0.1:9/v1/chat/completions", "m", "test-key", false), false, dir);
      saveDirect(e, 36000, 30000, 2800, LocalDate.of(2026, 12, 1));
      page(e, Desk.CHAT);
      settle();
      setText("chat.input", "spent 8.50 on lunch");
      click("chat.send");
      for (int i = 0; i < 100 && find("chat.error") == null; i++) Thread.sleep(100);
      settle();
      check(find("chat.error") != null && find("chat.retry") != null, "an unreachable model shows the failure in the chat with Retry");
      shot(e.desk, "24-ai-unreachable");
      click("chat.manual");
      Component failure = await("Review expense");
      check(failure != null, "Enter manually still opens the review form after the failure");
      clickText(failure, "Cancel");
      awaitGone("Review expense");
      close(e);
    } finally {
      server.stop(0);
    }
  }
}
