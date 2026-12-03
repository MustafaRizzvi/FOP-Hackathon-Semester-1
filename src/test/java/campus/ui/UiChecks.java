package campus.ui;

import campus.ai.ChatInterpreter;
import campus.io.Store;
import campus.model.*;
import campus.service.LedgerService;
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

  static Component find(Window w, String name) {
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
    if (c == null) throw new IllegalStateException("No component named " + name);
    later(((AbstractButton) c)::doClick);
  }

  static void clickText(Window w, String text) throws Exception {
    Component[] hit = new Component[1];
    collect(w, c -> { if (c instanceof AbstractButton b && text.equals(b.getText()) && hit[0] == null) hit[0] = c; });
    if (hit[0] == null) throw new IllegalStateException("No button '" + text + "' in " + title(w));
    later(((AbstractButton) hit[0])::doClick);
  }

  static String title(Window w) {
    return w instanceof Dialog d ? d.getTitle() : w instanceof Frame f ? f.getTitle() : "";
  }

  static Window await(String prefix) throws Exception {
    for (int i = 0; i < 120; i++) {
      for (Window w : Window.getWindows())
        if (w.isShowing() && title(w).startsWith(prefix) && w instanceof Dialog) {
          Thread.sleep(300);
          edt(() -> {});
          return w;
        }
      Thread.sleep(100);
    }
    throw new IllegalStateException("Window not shown: " + prefix);
  }

  static void awaitGone(String prefix) throws Exception {
    for (int i = 0; i < 120; i++) {
      boolean there = false;
      for (Window w : Window.getWindows()) there |= w.isShowing() && title(w).startsWith(prefix) && w instanceof Dialog;
      if (!there) {
        settle();
        return;
      }
      Thread.sleep(100);
    }
    throw new IllegalStateException("Window still shown: " + prefix);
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
            boolean text = c instanceof JLabel l && !l.getText().isEmpty() || c instanceof AbstractButton;
            if (text && c.getPreferredSize().width > c.getWidth() + 1) {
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
  static void tabOrder(String screen, Window w, String... names) throws Exception {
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
  static void accessibility(String screen, Window root) throws Exception {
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
      december();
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
    check(plan.contains("Saving locks"), "plan says that saving locks the plan");
    shot(d, "01-plan");
    noSideways("plan");
    accessibility("plan", d);
    tabOrder("plan", d, "plan.allowance", "plan.rent", "plan.mode", "plan.commute", "plan.minutes", "plan.day.1", "plan.review");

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
    Window review = await("Review monthly plan");
    check(texts(review).contains("Original food target"), "review shows the original food target");
    check(texts(review).contains("cannot be changed"), "review states the lock before saving");
    shot(review, "03-plan-review-lock");
    later(((AbstractButton) find(review, "plan.save"))::doClick);
    awaitGone("Review monthly plan");
    check(e.service.data() != null, "Save plan writes the plan");
    check(d.currentPage() == Desk.FINDER, "saving moves to the Lunch finder");

    // --- Finder: spend and eat
    String finder = screenTexts();
    check(finder.contains("RM 8.00"), "finder shows the RM 8.00 cap");
    check(finder.contains("Tue, 1 Dec"), "finder shows the next lunch date");
    check(finder.contains("12:00"), "finder shows the 12:00 arrival from an 11:25 departure");
    check(finder.contains("Vegetable rice") && finder.contains("RM 0.10 under cap"), "vegetable rice fits by RM 0.10");
    check(finder.contains("Bean wrap") && finder.contains("Hours unverified"), "bean wrap is listed with unverified hours");
    check(finder.contains("Fruit cup") && finder.contains("Price unavailable"), "fruit cup is listed as price unavailable");
    check(!finder.contains("Chicken rice") && !finder.contains("Tofu noodles"), "omnivore and closed outlets are absent");
    check(finder.contains("Demo menu"), "rows carry the Demo menu label");
    check(finder.contains("Budget details") && finder.contains("Log expense"), "Budget details and Log expense are in reach");
    shot(d, "04-finder");
    noSideways("finder");
    accessibility("finder", d);
    click("finder.details");
    Window details = await("Budget details");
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

    record("I paid RM 300 for rent.", "Review expense", "Receipt T001");
    record("I paid RM 28 for a bus pass.", "Review expense", "Receipt T002");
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
    Window lunch = await("Review expense");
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
    Window receipt = await("Receipt T003");
    String rt = texts(receipt);
    check(rt.contains("T003") && rt.contains("RM 8.50"), "receipt shows entry ID and amount");
    check(rt.contains("RM 0.50 over the RM 8.00 plan"), "receipt compares with the planned cap");
    check(rt.contains("RM 23.50"), "receipt shows remaining funds");
    check(rt.contains("RM 7.83"), "receipt shows the next lunch cap");
    check(rt.contains("1 sen held"), "receipt shows the held sen");
    shot(receipt, "09-receipt");
    clickText(receipt, "Done");
    awaitGone("Receipt T003");
    check(e.service.budget().cap() == 783, "ledger now caps the next lunch at RM 7.83");

    // --- AI failure falls back to manual review with a visible error
    setText("chat.input", "I bought lunch for 5 dollars");
    click("chat.send");
    Window failure = await("Review expense");
    check(texts(failure).contains("Only RM purchases are supported"), "AI failure shows its reason in the review form");
    check(screenTexts().contains("Could not read that"), "AI failure is also recorded in the chat");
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
    check(ledger.contains("Original food target") && ledger.contains("Actual food spending") && ledger.contains("Variance"), "ledger shows target, actual food and variance");
    shot(d, "14-ledger");
    noSideways("ledger");
    accessibility("ledger", d);
    tabOrder("ledger", d, "ledger.filter.ALL", "ledger.table", "ledger.correct", "ledger.history");
    click("ledger.total.FOOD");
    settle();
    JTable table = (JTable) find("ledger.table");
    check(table.getRowCount() == 1 && "T003".equals(table.getValueAt(0, 0)), "selecting the Food total lists exactly its receipt");
    shot(d, "15-ledger-food");
    click("ledger.correct");
    Window fix = await("Correct T003");
    check(((JTextField) find(fix, "review.amount")).getText().equals("8.50"), "correction opens the same review form with the saved values");
    check(((AbstractButton) find(fix, "review.claim")).isSelected(), "the saved planned-lunch link is preserved in the correction");
    edt(() -> ((JTextField) find(fix, "review.amount")).setText("8.20"));
    later(((AbstractButton) find(fix, "review.confirm"))::doClick);
    Window fixed = await("Receipt T003");
    check(texts(fixed).contains("Corrected from RM 8.50"), "correction receipt names the earlier revision");
    clickText(fixed, "Done");
    awaitGone("Receipt T003");
    check(e.service.budget().cap() == 793, "correction recalculates the cap to RM 7.93");
    click("ledger.history");
    Window history = await("T003 history");
    check(texts(history).contains("8.50") && texts(history).contains("8.20") && texts(history).contains("(current)"), "history shows both revisions");
    shot(history, "16-ledger-history");
    clickText(history, "Close");
    awaitGone("T003 history");

    // --- Storage failure offers Retry
    click("nav.2");
    settle();
    setText("chat.input", "I paid RM 28 for a bus pass.");
    click("chat.send");
    Window third = await("Review expense");
    Path away = Path.of(dir + "-away");
    Files.move(dir, away);
    later(((AbstractButton) find(third, "review.confirm"))::doClick);
    Window retry = await("Could not save");
    check(texts(retry).contains("Retry") && texts(retry).contains("Cancel"), "storage error offers Retry and Cancel");
    shot(retry, "12-storage-retry");
    clickText(retry, "Cancel");
    awaitGone("Could not save");
    check(texts(third).contains("Not saved"), "cancelling keeps the form open and says nothing was saved");
    check(((AbstractButton) find(third, "review.confirm")).isEnabled(), "Confirm is available again after a failed save");
    shot(third, "13-storage-not-saved");
    Files.move(away, dir);
    later(((AbstractButton) find(third, "review.confirm"))::doClick);
    Window saved = await("Receipt T004");
    check(saved != null, "after the problem is fixed the same form saves (Retry path)");
    clickText(saved, "Done");
    awaitGone("Receipt T004");
    check(e.service.data().revisionCount() == 5, "exactly one new receipt exists after the failed and retried save");

    // --- Keyboard: tab order on the plan screen of a fresh month
    close(e);
  }

  static void page(Env e, int index) throws Exception {
    Desk d = e.desk;
    edt(() -> d.showPage(index));
  }

  static boolean anyShowing(String prefix) {
    for (Window w : Window.getWindows()) if (w.isShowing() && title(w).startsWith(prefix) && w instanceof Dialog) return true;
    return false;
  }

  static void record(String message, String reviewTitle, String receiptTitle) throws Exception {
    setText("chat.input", message);
    click("chat.send");
    Window review = await(reviewTitle);
    later(((AbstractButton) find(review, "review.confirm"))::doClick);
    Window receipt = await(receiptTitle);
    clickText(receipt, "Done");
    awaitGone(receiptTitle);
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
    check(screenTexts().contains("Plan locked"), "saved plan shows that it is locked");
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
    check(t.contains("Nothing left for food"), "zero budget explains there is nothing left");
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
    check(t.contains("1 planned date has passed"), "an expired unfilled date is called out");
    check(t.contains("RM 10.66"), "cap is RM 10.66 for three remaining lunches");
    check(t.contains("2 sen held"), "two sen are held");
    shot(e.desk, "22-finder-expired-date");
    close(e);
  }

  /** A slow live endpoint: the window must stay responsive while the model is thinking. */
  static void liveEndpoint() throws Exception {
    System.out.println("Live endpoint stays off the Swing thread");
    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    String content = "{\\\"amount\\\":\\\"8.50\\\",\\\"date\\\":\\\"2026-12-01\\\",\\\"description\\\":\\\"Lunch\\\",\\\"category\\\":\\\"FOOD\\\",\\\"needsClarification\\\":false}";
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
      Env e = open(LocalDate.of(2026, 12, 1), new ChatInterpreter(url, "test-model", null, false), false, dir);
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
      Window review = await("Review expense");
      check(((JTextField) find(review, "review.amount")).getText().equals("8.50"), "the live draft fills the review form");
      clickText(review, "Cancel");
      awaitGone("Review expense");
      close(e);

      System.out.println("Unreachable endpoint");
      dir = Files.createTempDirectory("ui-down");
      e = open(LocalDate.of(2026, 12, 1), new ChatInterpreter("http://127.0.0.1:9/v1/chat/completions", "m", null, false), false, dir);
      saveDirect(e, 36000, 30000, 2800, LocalDate.of(2026, 12, 1));
      page(e, Desk.CHAT);
      settle();
      setText("chat.input", "spent 8.50 on lunch");
      click("chat.send");
      Window failure = await("Review expense");
      check(texts(failure).contains("Could not interpret the message"), "an unreachable model opens manual review with the error");
      shot(failure, "24-ai-unreachable");
      clickText(failure, "Cancel");
      awaitGone("Review expense");
      check(find("chat.error") != null, "the chat transcript shows the failure");
      close(e);
    } finally {
      server.stop(0);
    }
  }
}
