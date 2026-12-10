package campus.ui;

import static campus.ui.Style.*;

import campus.io.StorageException;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** The dashboard: what can I spend today, what is coming up, and where can I eat. */
final class FinderPane extends JPanel {
  private final Desk desk;
  private MealItem.Catalogue catalogue;
  private final JPanel cartSlot = new JPanel(new BorderLayout());

  FinderPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BorderLayout());
    MonthData d = desk.service.data();
    BudgetService.Budget b = desk.service.budget();
    LocalDate today = desk.service.today();
    Plan plan = d.plan;
    Page page = new Page();
    page.setBorder(new EmptyBorder(4, 32, 28, 32));

    // Greeting and the two things students do most.
    String first = desk.profile() == null ? "" : desk.profile().name().strip().split("\\s+")[0];
    Btn log = primary("+  Log expense", () -> desk.showPage(Desk.CHAT));
    log.setName("finder.log");
    log.setToolTipText("Record a purchase in the AI assistant");
    Btn browse = secondary("Browse menu", this::showOndewei);
    browse.setName("finder.ondewei.menu");
    browse.setToolTipText("Search every dish from campus outlets");
    Kit.PageHead head = Kit.pageHead(longDate(today), greeting() + (first.isEmpty() ? "" : ", " + first), log, browse);
    head.caption().setName("finder.today");
    page.put(head);
    page.gap(20);

    // Messages that change what the numbers mean.
    if (!plan.acknowledged) {
      Btn acknowledge = secondary("Got it", null);
      acknowledge.setName("finder.acknowledge");
      Banner earlier =
          new Banner(
              false,
              "Started mid-month? Log any earlier rent, fares or meals in the AI assistant with their"
                  + " real dates so your budget is accurate.",
              secondary("Log earlier expense", () -> desk.showPage(Desk.CHAT)),
              acknowledge);
      acknowledge.addActionListener(
          e ->
              desk.save(
                  this,
                  desk.service::acknowledge,
                  new Desk.Outcome() {
                    public void busy(boolean on) {
                      acknowledge.setEnabled(!on);
                    }

                    public void saved() {
                      desk.showPage(Desk.FINDER);
                    }

                    public void invalid(ValidationException ex) {
                      earlier.show(ex.getMessage());
                    }

                    public void failed(String message) {
                      earlier.show(message);
                    }
                  }));
      page.put(earlier);
      page.gap(12);
    }
    if (b.deficit() > 0) {
      page.put(
          new Banner(
              true,
              "You are " + rm(b.deficit()) + " over your allowance. Spending and commitments have"
                  + " used it all, so nothing is left for food."));
      page.gap(12);
    }
    int expired = 0;
    for (int i = 0; i < plan.slotCount; i++)
      if (plan.slot(i).isBefore(today) && BudgetService.vacant(d, plan.slot(i), null)) expired++;
    if (expired > 0) {
      page.put(
          new Banner(
              false,
              expired
                  + " planned lunch date"
                  + (expired == 1 ? " has" : "s have")
                  + " passed with nothing logged, so "
                  + (expired == 1 ? "it no longer counts" : "they no longer count")
                  + " towards your cap. Log it in the AI assistant if you did buy lunch."));
      page.gap(12);
    }

    // Headline figures: the cap in a featured card, three stat cards, and the assistant beside them.
    Col main = new Col();
    main.put(capCard(b, today, expired, plan));
    main.gap(16);
    Grid kpis = adaptiveGrid(3, 200, 16);
    double used = b.target() == 0 ? (b.food() > 0 ? 1 : 0) : (double) b.food() / b.target();
    Style.Card left =
        Kit.stat(
            Icons.WALLET,
            "Left for food",
            () -> desk.showPage(Desk.LEDGER),
            "Open the ledger",
            Charts.Figure.money(rm(b.available()), 32, b.available() == 0 ? MUTED : INK),
            new Kit.Stat(rm(b.food()), "spent on food"),
            new Kit.Stat(rm(b.target()), "food budget"),
            new Charts.Ticks(used, b.food() > b.target()));
    left.setName("finder.left");
    kpis.add(left);
    int logged = 0;
    int[] states = new int[plan.slotCount];
    for (int i = 0; i < plan.slotCount; i++) {
      LocalDate day = plan.slot(i);
      boolean vacant = BudgetService.vacant(d, day, null);
      if (!vacant) logged++;
      states[i] = !vacant ? 1 : day.equals(today) ? 2 : day.isBefore(today) ? 3 : 0;
    }
    Style.Card lunches =
        Kit.stat(
            Icons.CALENDAR,
            "Lunches left",
            () -> desk.showPage(Desk.PLAN),
            "Open your monthly plan",
            new Charts.Figure("", "" + b.remaining(), 32, INK),
            new Kit.Stat(logged + " logged", "so far"),
            new Kit.Stat(plan.slotCount + " planned", "this month"),
            plan.slotCount == 0 ? null : Charts.Ticks.blocks(states));
    lunches.setName("finder.lunches");
    kpis.add(lunches);
    boolean over = b.deficit() > 0;
    double share = plan.allowance == 0 ? 0 : (double) b.actual() / plan.allowance;
    Style.Card spent =
        Kit.stat(
            Icons.LEDGER,
            over ? "Over allowance" : "Spent this month",
            () -> desk.showPage(Desk.LEDGER),
            "Open the ledger",
            null,
            new Kit.Stat(rm(b.actual()), "spent"),
            new Kit.Stat(over ? "−" + rm(b.deficit()) : rm(plan.allowance), over ? "over allowance" : "allowance"),
            new Charts.Gauge(share, over, "of your allowance spent"));
    spent.setName("finder.spent");
    kpis.add(spent);
    main.put(kpis);
    page.put(Kit.split(main, assistant(first), 340, 560, 16));
    page.gap(16);

    // What is coming up and what was spent recently.
    Grid lists = adaptiveGrid(2, 330, 16);
    lists.add(upcoming(d, b, today, expired));
    lists.add(recent(d));
    page.put(lists);
    page.gap(16);

    cartSlot.setOpaque(false);
    cartSlot.setAlignmentX(Component.LEFT_ALIGNMENT);
    page.put(cartSlot);
    refreshCart();

    Col recs = card();
    recs.setName("finder.recs");
    recommendations(recs, d, b);
    page.put(recs);
    add(scroll(page));
  }

  /** The featured card: what the next lunch may cost, on a soft mint glow. */
  private JComponent capCard(BudgetService.Budget b, LocalDate today, int expired, Plan plan) {
    Card cap = new HeroCard(20, 24);
    cap.setName("finder.hero");
    JPanel head = new JPanel(new BorderLayout(8, 0));
    head.setOpaque(false);
    JLabel t = label(b.next() == null ? "Residual balance" : "Next lunch cap", 14, MEDIUM, INK);
    t.setIcon(Icons.icon(Icons.SPARK, 16, INK));
    t.setIconTextGap(8);
    head.add(t, BorderLayout.CENTER);
    head.setAlignmentX(Component.LEFT_ALIGNMENT);
    head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
    cap.put(head);
    Btn details = link("How is this worked out?", desk::budgetDetails);
    details.setName("finder.details");
    cap.gap(12);
    if (b.next() != null) {
      Charts.Figure f = Charts.Figure.money(rm(b.cap()), 46, b.available() == 0 ? MUTED : INK);
      f.setName("finder.cap");
      cap.put(f);
      cap.gap(8);
      cap.put(
          new Wrap(
              (b.available() == 0
                      ? "Nothing is left for food this month."
                      : "The most you can spend on " + (b.next().equals(today) ? "today's lunch" : "lunch on " + date(b.next()))
                          + " and stay on budget.")
                  + (b.remainder() == 0 || b.available() == 0 ? "" : " " + b.remainder() + " sen rolls over to the next lunch."),
              14,
              Font.PLAIN,
              Theme.TAB_TEXT));
      cap.gap(10);
      cap.put(details);
    } else {
      Charts.Figure f = Charts.Figure.money(rm(b.balance()), 46, b.balance() <= 0 ? MUTED : INK);
      f.setName("finder.cap");
      cap.put(f);
      cap.gap(8);
      cap.put(
          new Wrap(
              "No lunch cap this month. " + (plan.slotCount == 0 ? "No lunches planned." : noSlotReason(plan, expired))
                  + " Add lunch dates from your plan.",
              14,
              Font.PLAIN,
              Theme.TAB_TEXT));
      cap.gap(10);
      cap.put(details);
    }
    return cap;
  }

  /** A launcher for the AI assistant: a greeting, example prompts and a message box that opens the chat. */
  private JComponent assistant(String first) {
    Card c = new Card(CARD, RULE, 16, 18, true);
    c.setName("finder.ai");
    JPanel head = new JPanel(new BorderLayout(10, 0));
    head.setOpaque(false);
    JLabel t = label("AI assistant", 14, MEDIUM, Theme.TAB_TEXT);
    t.setIcon(Icons.icon(Icons.SPARK, 16, MUTED));
    t.setIconTextGap(8);
    head.add(t, BorderLayout.CENTER);
    head.add(new Icons.IconButton(Icons.OPEN, "Open the AI assistant", () -> desk.showPage(Desk.CHAT)).sized(28, 16), BorderLayout.EAST);
    head.setAlignmentX(Component.LEFT_ALIGNMENT);
    head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
    c.put(head);
    c.gap(14);
    JPanel who = new JPanel(new BorderLayout(10, 0));
    who.setOpaque(false);
    who.add(avatar(), BorderLayout.WEST);
    Col said = new Col();
    said.put(label("Lunch Ledger", 13, Font.BOLD, INK));
    said.gap(2);
    said.put(
        new Wrap(
            "Hi" + (first.isEmpty() ? "" : " " + first) + ". Tell me what you bought and I will add it to your"
                + " ledger, or ask what you can afford.",
            13,
            Font.PLAIN,
            Theme.TAB_TEXT));
    who.add(said, BorderLayout.CENTER);
    who.setAlignmentX(Component.LEFT_ALIGNMENT);
    c.put(who);
    c.gap(14);
    String[] examples = ChatPane.examples(desk.interpreter.rehearsal());
    java.util.List<Component> chips = new java.util.ArrayList<>();
    for (int i = 0; i < Math.min(3, examples.length); i++) {
      String ex = examples[i];
      Btn b = secondary(ex, () -> desk.askAssistant(ex));
      b.putClientProperty("pill36", Boolean.TRUE);
      b.setFont(sans(13, MEDIUM));
      b.setName("finder.ai.example");
      chips.add(b);
    }
    c.put(wrap(chips.toArray(new Component[0])));
    c.add(Box.createVerticalGlue());
    c.gap(14);
    Input box = new Input("");
    box.setName("finder.ai.input");
    box.putClientProperty("placeholder", "Ask or log an expense");
    box.getAccessibleContext().setAccessibleName("Message for the AI assistant");
    Runnable go = () -> {
      String text = box.getText().strip();
      if (text.isEmpty()) desk.showPage(Desk.CHAT);
      else desk.askAssistant(text);
    };
    box.addActionListener(e -> go.run());
    JPanel row = new JPanel(new BorderLayout(8, 0));
    row.setOpaque(false);
    row.add(box, BorderLayout.CENTER);
    Icons.IconButton send = new Icons.IconButton(Icons.SEND, "Send to the assistant", go).sized(40, 18).tint(Color.WHITE);
    send.putClientProperty("solid", Boolean.TRUE);
    send.setName("finder.ai.send");
    row.add(send, BorderLayout.EAST);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    c.put(row);
    return c;
  }

  /** The assistant's mark: a mint rounded square with a spark. */
  static JComponent avatar() {
    JComponent a =
        new JComponent() {
          @Override
          protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            g2.setColor(Theme.MINT);
            g2.fillRoundRect(0, 0, 34, 34, 12, 12);
            g2.translate(8, 8);
            Icons.paint(g2, Icons.SPARK, 18, INK);
            g2.dispose();
          }
        };
    Dimension d = new Dimension(34, 34);
    a.setPreferredSize(d);
    a.setMinimumSize(d);
    a.setMaximumSize(d);
    return a;
  }

  private static String greeting() {
    int h = LocalTime.now(LedgerService.KL).getHour();
    return h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
  }

  /** The next few planned lunches with their cap. */
  private JComponent upcoming(MonthData d, BudgetService.Budget b, LocalDate today, int expired) {
    Col c = card();
    c.setName("finder.upcoming");
    c.put(headRow("Upcoming lunches", link("See plan", () -> desk.showPage(Desk.PLAN))));
    c.gap(2);
    c.put(note("Each with the most you can spend and stay on budget."));
    c.gap(8);
    int shown = 0, more = 0;
    for (int i = 0; i < d.plan.slotCount; i++) {
      LocalDate day = d.plan.slot(i);
      if (day.isBefore(today) || !BudgetService.vacant(d, day, null)) continue;
      if (shown == 5) {
        more++;
        continue;
      }
      JPanel row = new JPanel(new BorderLayout(10, 0));
      row.setOpaque(false);
      row.setBorder(new EmptyBorder(8, 0, 8, 0));
      JLabel when = label(date(day), 14, MEDIUM, INK);
      when.setIcon(Icons.icon(Icons.CALENDAR, 18, day.equals(today) ? Theme.PRIMARY : MUTED));
      when.setIconTextGap(10);
      row.add(when, BorderLayout.CENTER);
      JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
      east.setOpaque(false);
      if (day.equals(today)) east.add(pill("Today", Tone.INFO));
      JLabel capLabel = label(rm(b.cap()), 14, MEDIUM, Theme.TAB_TEXT);
      capLabel.setToolTipText("Spend up to " + rm(b.cap()) + " on this lunch");
      east.add(capLabel);
      row.add(east, BorderLayout.EAST);
      row.setAlignmentX(Component.LEFT_ALIGNMENT);
      row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
      if (shown > 0) c.put(Dialogs.rule());
      c.put(row);
      shown++;
    }
    if (shown == 0) c.put(note(noSlotReason(d.plan, expired) + " Edit your lunch dates from your profile."));
    if (more > 0) {
      c.gap(4);
      c.put(note("+ " + more + " more planned"));
    }
    return c;
  }

  /** The latest receipts. */
  private JComponent recent(MonthData d) {
    Col c = card();
    c.setName("finder.recent");
    c.put(headRow("Recent spending", link("Open ledger", () -> desk.showPage(Desk.LEDGER))));
    c.gap(10);
    int shown = 0;
    for (int i = d.revisionCount() - 1; i >= 0 && shown < 5; i--) {
      Expense e = d.row(i);
      if (e != d.latest(e.id)) continue;
      boolean dup = false;
      for (int j = d.revisionCount() - 1; j > i; j--) if (d.row(j).id.equals(e.id)) dup = true;
      if (dup) continue;
      if (shown > 0) c.put(Dialogs.rule());
      c.put(LedgerPane.receiptLine(e, null));
      shown++;
    }
    if (shown == 0) {
      c.put(note("Nothing logged yet. Tell the AI assistant what you bought, for example \"lunch RM 8.50\"."));
    }
    return c;
  }

  static JComponent headRow(String title, JComponent action) {
    JPanel row = new JPanel(new BorderLayout(8, 0));
    row.setOpaque(false);
    row.add(title(title), BorderLayout.WEST);
    if (action != null) row.add(action, BorderLayout.EAST);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    return row;
  }

  /** Shows or hides the cart summary strip to match the shared cart. */
  void refreshCart() {
    cartSlot.removeAll();
    MealFinder.MealPlan cart = desk.ondeweiCart;
    if (cart.count() > 0) {
      Card strip = new Card(Theme.ICE, Theme.ICE_LINE, 12, 16);
      strip.setName("finder.cart");
      JPanel row = new JPanel(new BorderLayout(12, 0));
      row.setOpaque(false);
      JLabel text =
          label(
              cart.count() + " dish" + (cart.count() == 1 ? "" : "es") + " in your cart · " + rm(cart.totalSen()),
              14,
              Font.BOLD,
              Theme.ICE_TEXT);
      text.setIcon(Icons.icon(Icons.CART, 20, Theme.ICE_TEXT));
      text.setIconTextGap(10);
      text.setMinimumSize(new Dimension(20, text.getPreferredSize().height));
      row.add(text, BorderLayout.CENTER);
      Btn view = primary("View cart", () -> OndeweiCartPane.show(desk, catalogue(), cart, desk));
      view.setName("finder.cart.view");
      view.putClientProperty("pill36", Boolean.TRUE);
      row.add(view, BorderLayout.EAST);
      row.setAlignmentX(Component.LEFT_ALIGNMENT);
      strip.put(row);
      cartSlot.add(strip);
      cartSlot.setBorder(new EmptyBorder(0, 0, 16, 0));
    } else cartSlot.setBorder(null);
    invalidateTree(cartSlot);
    cartSlot.revalidate();
    cartSlot.repaint();
  }

  private MealItem.Catalogue catalogue() {
    if (catalogue == null)
      try {
        catalogue = MealFinder.loadOndewei();
      } catch (IOException ex) {
        return null;
      }
    return catalogue;
  }

  private void recommendations(Col into, MonthData current, BudgetService.Budget budget) {
    try {
      if (catalogue == null) catalogue = MealFinder.loadOndewei();
      java.util.List<MonthData> history;
      try {
        history = desk.service.purchaseHistory(current);
      } catch (StorageException ex) {
        history = java.util.List.of(current);
        into.put(note("Only this month's purchases are available."));
      }
      var purchases = MealFinder.previouslyBought(catalogue, history);
      OndeweiPane pane = OndeweiPane.recommendations(
          catalogue, current.plan, budget, desk.ondeweiCart, purchases);
      pane.connectCart(desk);
      pane.afterCart(this::refreshCart);
      pane.setAlignmentX(Component.LEFT_ALIGNMENT);
      pane.setMaximumSize(new Dimension(Integer.MAX_VALUE, 10000));
      into.put(pane);
    } catch (IOException ex) {
      into.put(new Banner(true, "Food recommendations are unavailable: the Ondewei menu could not be read."));
    }
  }

  private void showOndewei() {
    try {
      if (catalogue == null) catalogue = MealFinder.loadOndewei();
      OndeweiPane.show(desk, this, "Campus food menu", OndeweiPane.browse(catalogue, desk.ondeweiCart));
      refreshCart();
    } catch (IOException ex) {
      Dialogs.info(this, "Menu unavailable", ex.getMessage());
    }
  }

  private static String noSlotReason(Plan plan, int expired) {
    if (plan.slotCount == 0) return "You did not choose any lunch dates.";
    if (expired > 0) return "Your remaining lunch dates have passed.";
    return "Every planned lunch has been logged.";
  }
}
