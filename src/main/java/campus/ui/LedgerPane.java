package campus.ui;

import static campus.ui.Style.*;

import campus.ai.Draft;
import campus.ai.StatementSummary;
import campus.model.*;
import campus.report.StatementPdfRenderer;
import campus.service.*;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Screen 4: where the allowance went. Every total opens the receipts behind it. */
final class LedgerPane extends JPanel {
  private final Desk desk;
  private final Page page = new Page();
  private final Col receipts = card();
  private final Col receiptRows = new Col();
  private final JLabel receiptCount = label("", 13, MUTED);
  private final Input search = new Input("");
  private final Chip[] chips = new Chip[5];
  private Category filter;

  LedgerPane(Desk desk) {
    this.desk = desk;
    MonthData d = desk.service.data();
    BudgetService.Budget b = desk.service.budget();
    Plan p = d.plan;
    filter = desk.ledgerFilter;
    setOpaque(false);
    setLayout(new BorderLayout());
    page.setBorder(new EmptyBorder(4, 32, 28, 32));

    // Header with the statement downloads.
    long variance = b.target() - b.food();
    int receiptsTotal = latest(d).size();
    Btn monthToDate = primary("Month to date PDF", null);
    monthToDate.setName("ledger.pdf.partial");
    monthToDate.setToolTipText("A printable statement up to " + date(desk.service.today()) + ", saved to your Downloads folder.");
    Btn fullMonth = secondary("Whole month PDF", null);
    fullMonth.setName("ledger.pdf.full");
    fullMonth.setToolTipText("A printable statement for all of " + month(p.month) + ", saved to your Downloads folder. Best once the month has ended.");
    monthToDate.addActionListener(e -> export(false, monthToDate, fullMonth));
    fullMonth.addActionListener(e -> export(true, monthToDate, fullMonth));
    page.put(
        Kit.pageHead(
            month(p.month) + " · " + receiptsTotal + (receiptsTotal == 1 ? " receipt" : " receipts"),
            "Ledger",
            monthToDate,
            fullMonth));
    page.gap(20);

    // Headline figures.
    Grid top = adaptiveGrid(4, 210, 16);
    top.add(
        Kit.stat(
            Icons.WALLET,
            "Total spent",
            null,
            null,
            Charts.Figure.money(rm(b.actual()), 30, INK),
            new Kit.Stat(Charts.pct(b.actual(), p.allowance), "of allowance"),
            new Kit.Stat(rm(p.allowance), "allowance"),
            new Charts.Ticks(p.allowance == 0 ? 0 : (double) b.actual() / p.allowance, b.actual() > p.allowance)));
    top.add(
        Kit.stat(
            Icons.CART,
            "Food spent",
            null,
            null,
            Charts.Figure.money(rm(b.food()), 30, INK),
            new Kit.Stat(Charts.pct(b.food(), b.target()), "of food budget"),
            new Kit.Stat(rm(b.target()), "food budget"),
            new Charts.Ticks(b.target() == 0 ? (b.food() > 0 ? 1 : 0) : (double) b.food() / b.target(), b.food() > b.target())));
    top.add(
        Kit.stat(
            variance < 0 ? Icons.ALERT : Icons.CHECK,
            "Food vs budget",
            null,
            null,
            Charts.Figure.money(rm(Math.abs(variance)), 30, variance < 0 ? BAD : INK),
            new Kit.Stat(variance == 0 ? "On budget" : variance > 0 ? "Under budget" : "Over budget", "so far"),
            null,
            null));
    long average = receiptsTotal == 0 ? 0 : b.actual() / receiptsTotal;
    top.add(
        Kit.stat(
            Icons.LEDGER,
            "Receipts",
            null,
            null,
            new Charts.Figure("", "" + receiptsTotal, 30, INK),
            new Kit.Stat(rm(average), "average"),
            new Kit.Stat(rm(b.actual()), "in total"),
            null));
    page.put(top);
    page.gap(16);

    // Charts.
    Grid charts = adaptiveGrid(2, 360, 16);
    charts.add(breakdown(b, p));
    charts.add(pace(d, b));
    page.put(charts);
    page.gap(16);
    Grid second = adaptiveGrid(2, 360, 16);
    second.add(lunches(d, b));
    second.add(plannedVsActual(b, p));
    page.put(second);
    page.gap(16);

    receipts.setName("ledger.receipts");
    buildReceipts(d);
    page.put(receipts);

    add(scroll(page));
    show(filter);
  }

  // ---------------------------------------------------------------- charts

  private static Color color(Category c) {
    return switch (c) {
      case FOOD -> Theme.SERIES_FOOD;
      case RENT -> Theme.SERIES_RENT;
      case TRANSPORT -> Theme.SERIES_TRANSPORT;
      case OTHER -> Theme.SERIES_OTHER;
    };
  }

  private JComponent breakdown(BudgetService.Budget b, Plan p) {
    Col c = card();
    c.setName("ledger.chart.breakdown");
    c.put(title("Where your allowance went"));
    c.gap(4);
    c.put(note("Spending so far by category, out of your " + rm(p.allowance) + " allowance."));
    c.gap(14);
    long unspent = Math.max(0, p.allowance - b.actual());
    long whole = Math.max(p.allowance, b.actual());
    c.put(
        new Charts.StackBar(
            whole,
            new Charts.Segment("Food", b.food(), Theme.SERIES_FOOD),
            new Charts.Segment("Rent", b.rent(), Theme.SERIES_RENT),
            new Charts.Segment("Transport", b.transit(), Theme.SERIES_TRANSPORT),
            new Charts.Segment("Other", b.other(), Theme.SERIES_OTHER)));
    c.gap(12);
    c.put(Charts.legendRow("Food", b.food(), whole, Theme.SERIES_FOOD));
    c.put(Charts.legendRow("Rent", b.rent(), whole, Theme.SERIES_RENT));
    c.put(Charts.legendRow("Transport", b.transit(), whole, Theme.SERIES_TRANSPORT));
    c.put(Charts.legendRow("Other", b.other(), whole, Theme.SERIES_OTHER));
    c.put(Charts.legendRow(b.actual() > p.allowance ? "Over allowance" : "Not spent yet", b.actual() > p.allowance ? b.actual() - p.allowance : unspent, whole, Theme.TRACK));
    return c;
  }

  private JComponent pace(MonthData d, BudgetService.Budget b) {
    Col c = card();
    c.setName("ledger.chart.pace");
    YearMonth m = d.plan.month;
    LocalDate today = desk.service.today();
    int lastDay = YearMonth.from(today).equals(m) ? today.getDayOfMonth() : m.lengthOfMonth();
    long[] daily = new long[m.lengthOfMonth() + 1];
    for (Expense e : latest(d))
      if (e.category == Category.FOOD && YearMonth.from(e.date).equals(m)) daily[e.date.getDayOfMonth()] += e.amount;
    long pace = Math.round((double) b.target() * lastDay / m.lengthOfMonth());
    c.put(title("Food spending pace"));
    c.gap(4);
    c.put(
        note(
            "By " + date(m.atDay(lastDay)) + " you have spent " + rm(b.food()) + " on food. Spending evenly, you would be at "
                + rm(pace) + "."));
    c.gap(10);
    JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
    legend.setOpaque(false);
    legend.setBorder(new EmptyBorder(0, -14, 0, 0));
    JLabel a = label("Food spent so far", 12, MEDIUM, INK);
    a.setIcon(Charts.swatch(Theme.SERIES_FOOD));
    JLabel bl = label("Even pace to " + rm(b.target()), 12, MEDIUM, INK);
    bl.setIcon(dash());
    legend.add(a);
    legend.add(bl);
    legend.setAlignmentX(Component.LEFT_ALIGNMENT);
    legend.setMaximumSize(new Dimension(Integer.MAX_VALUE, legend.getPreferredSize().height));
    c.put(legend);
    c.gap(8);
    c.put(new Charts.PaceChart(m, daily, lastDay, b.target()));
    return c;
  }

  private static Icon dash() {
    return new Icon() {
      public int getIconWidth() {
        return 16;
      }

      public int getIconHeight() {
        return 12;
      }

      public void paintIcon(Component comp, Graphics gr, int x, int y) {
        Graphics2D g = (Graphics2D) gr.create();
        g.setColor(new Color(0x98, 0xA2, 0xB3));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[] {4f, 3f}, 0f));
        g.drawLine(x + 1, y + 6, x + 15, y + 6);
        g.dispose();
      }
    };
  }

  private JComponent lunches(MonthData d, BudgetService.Budget b) {
    Col c = card();
    c.setName("ledger.chart.lunches");
    List<Charts.Lunch> list = new ArrayList<>();
    for (Expense e : latest(d))
      if (e.category == Category.FOOD && e.plannedLunchDate().isPresent())
        list.add(new Charts.Lunch(e.date, e.amount, e.description));
    list.sort(Comparator.comparing(Charts.Lunch::date));
    long planned = d.plan.slotCount == 0 ? 0 : b.target() / d.plan.slotCount;
    c.put(title("Spending per lunch"));
    c.gap(4);
    if (list.isEmpty()) {
      c.put(note("Lunches you log against a planned date appear here, compared with your plan of " + rm(planned) + " per lunch."));
      c.gap(12);
      Card empty = new Card(Theme.SUBTLE, RULE, 28, 20);
      JLabel t = label("No planned lunches logged yet", 14, MEDIUM, MUTED);
      t.setHorizontalAlignment(SwingConstants.CENTER);
      empty.put(t);
      c.put(empty);
      return c;
    }
    long sum = 0;
    for (Charts.Lunch l : list) sum += l.amount();
    c.put(
        note(
            "Average " + rm(sum / list.size()) + " across " + list.size() + " lunch" + (list.size() == 1 ? "" : "es")
                + ", against an original plan of " + rm(planned) + " per lunch."));
    c.gap(12);
    c.put(new Charts.LunchBars(list.toArray(Charts.Lunch[]::new), planned));
    return c;
  }

  private JComponent plannedVsActual(BudgetService.Budget b, Plan p) {
    Col sum = card();
    sum.setName("ledger.planned");
    sum.put(title("Planned vs actual"));
    sum.gap(4);
    sum.put(note("Select an amount to see the receipts behind it."));
    sum.gap(12);
    line(sum, "Food", Category.FOOD, b.target(), b.food(), false);
    line(sum, "Rent", Category.RENT, p.rent, b.rent(), b.rent() == 0 && p.rent > 0);
    line(sum, "Transport", Category.TRANSPORT, p.commute, b.transit(), b.transit() == 0 && p.commute > 0);
    line(sum, "Other", Category.OTHER, -1, b.other(), false);
    sum.put(Dialogs.rule());
    sum.gap(10);
    JPanel total = new JPanel(new BorderLayout(8, 0));
    total.setOpaque(false);
    total.add(label("Total spent", 14, Font.BOLD, INK), BorderLayout.WEST);
    JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    east.setOpaque(false);
    Btn all = link(rm(b.actual()), () -> select(null));
    all.setName("ledger.total.all");
    all.getAccessibleContext().setAccessibleName("All receipts, total " + rm(b.actual()));
    all.setToolTipText("Show all receipts");
    east.add(all);
    long diff = p.allowance - b.actual();
    east.add(diff == 0 ? pill("On plan", Tone.OK) : pill(rm(Math.abs(diff)) + (diff > 0 ? " left" : " over"), diff > 0 ? Tone.OK : Tone.BAD));
    total.add(east, BorderLayout.EAST);
    total.setAlignmentX(Component.LEFT_ALIGNMENT);
    total.setMaximumSize(new Dimension(Integer.MAX_VALUE, total.getPreferredSize().height));
    sum.put(total);
    sum.gap(10);
    sum.put(
        note(
            "Rent and transport you have not paid yet are set aside from your allowance, but only count as spending once you log the payment."));
    return sum;
  }

  private void line(Col into, String name, Category c, long planned, long actual, boolean unpaid) {
    JPanel row = new JPanel(new BorderLayout(8, 0));
    row.setOpaque(false);
    JLabel n = label(name, 14, MEDIUM, INK);
    n.setIcon(Charts.swatch(color(c)));
    n.setIconTextGap(10);
    row.add(n, BorderLayout.WEST);
    JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    east.setOpaque(false);
    Btn open = link(rm(actual), () -> select(c));
    open.setName("ledger.total." + c.name());
    open.getAccessibleContext().setAccessibleName(name + " receipts, total " + rm(actual));
    open.setToolTipText("Show " + name.toLowerCase(Locale.ENGLISH) + " receipts");
    east.add(open);
    if (planned >= 0) east.add(label("of " + rm(planned), 13, MUTED));
    row.add(east, BorderLayout.EAST);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
    into.put(row);
    into.gap(6);
    long diff = planned - actual;
    if (planned >= 0) {
      into.put(new Charts.Meter(planned == 0 ? (actual > 0 ? 1 : 0) : (double) actual / planned, actual > planned ? BAD : color(c)));
      into.gap(6);
    }
    String status =
        unpaid
            ? "Not paid yet"
            : planned < 0
                ? (actual == 0 ? "Nothing logged" : "Not part of the plan")
                : diff == 0 ? "On plan" : rm(Math.abs(diff)) + (diff > 0 ? " under plan" : " over plan");
    JLabel s = label(status, 12, unpaid || planned < 0 ? MUTED : diff < 0 ? BAD : Theme.OK_FG);
    into.put(s);
    into.gap(14);
  }

  // ---------------------------------------------------------------- receipts

  /** Latest revision of each receipt, newest first. */
  static List<Expense> latest(MonthData d) {
    List<Expense> out = new ArrayList<>();
    for (int i = d.revisionCount() - 1; i >= 0; i--) {
      Expense e = d.row(i);
      if (e == d.latest(e.id) && !out.contains(e)) out.add(e);
    }
    out.sort(Comparator.comparing((Expense e) -> e.date).reversed().thenComparing(e -> e.id, Comparator.reverseOrder()));
    return out;
  }

  private static int icon(Category c) {
    return switch (c) {
      case FOOD -> Icons.DASHBOARD;
      case RENT -> Icons.PLAN;
      case TRANSPORT -> Icons.ARROW;
      case OTHER -> Icons.WALLET;
    };
  }

  /** One receipt as a row: category mark, description, date and amount, with optional actions. */
  static JComponent receiptLine(Expense e, JComponent actions) {
    JPanel row = new JPanel(new ReceiptRow());
    row.setOpaque(false);
    row.setBorder(new EmptyBorder(10, 0, 10, 0));
    JComponent mark =
        new JComponent() {
          @Override
          protected void paintComponent(Graphics gr) {
            Graphics2D g = (Graphics2D) gr.create();
            smooth(g);
            Color c = color(e.category);
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 30));
            g.fillRoundRect(0, 0, 36, 36, 10, 10);
            g.translate(8, 8);
            Icons.paint(g, LedgerPane.icon(e.category), 20, c.darker());
            g.dispose();
          }

          @Override
          public Dimension getPreferredSize() {
            return new Dimension(36, 36);
          }
        };
    JPanel markWrap = new JPanel(new BorderLayout());
    markWrap.setOpaque(false);
    markWrap.add(mark, BorderLayout.NORTH);
    row.add(markWrap, BorderLayout.WEST);
    Col words = new Col();
    JLabel what = label(e.description, 14, MEDIUM, INK);
    what.setMinimumSize(new Dimension(20, what.getPreferredSize().height));
    what.setToolTipText(e.description);
    words.put(what);
    words.gap(2);
    String meta =
        date(e.date) + "  ·  " + pretty(e.category.name())
            + e.plannedLunchDate().map(x -> "  ·  planned lunch").orElse("")
            + "  ·  " + e.id;
    JLabel m = label(meta, 12, MUTED);
    m.setMinimumSize(new Dimension(20, m.getPreferredSize().height));
    words.put(m);
    row.add(words, BorderLayout.CENTER);
    JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    east.setOpaque(false);
    Col amount = new Col();
    JLabel a = label(rm(e.amount), 14, Font.BOLD, INK);
    a.setAlignmentX(Component.RIGHT_ALIGNMENT);
    amount.add(a);
    if (e.revision > 1) {
      JLabel r = label("Edited", 12, MUTED);
      r.setToolTipText("Corrected " + (e.revision - 1) + " time" + (e.revision == 2 ? "" : "s") + ". See History.");
      r.setAlignmentX(Component.RIGHT_ALIGNMENT);
      amount.add(r);
    }
    east.add(amount);
    if (actions != null) east.add(actions);
    row.add(east, BorderLayout.EAST);
    row.setAlignmentX(Component.LEFT_ALIGNMENT);
    return row;
  }

  /**
   * Mark, words and amount side by side; when the row is too narrow for the words to fit beside the
   * amount, the amount and its actions drop below the words so nothing is cut off.
   */
  static final class ReceiptRow extends BorderLayout {
    private static final int NARROW = 440;

    ReceiptRow() {
      super(12, 0);
    }

    private boolean narrow(Container c) {
      int w = c.getWidth();
      if (w <= 0 && c.getParent() != null) w = c.getParent().getWidth();
      return w > 0 && w < NARROW;
    }

    @Override
    public Dimension preferredLayoutSize(Container c) {
      if (!narrow(c)) return super.preferredLayoutSize(c);
      Component mark = getLayoutComponent(WEST), words = getLayoutComponent(CENTER), east = getLayoutComponent(EAST);
      Insets in = c.getInsets();
      int w = c.getWidth() - in.left - in.right;
      int left = mark == null ? 0 : mark.getPreferredSize().width + getHgap();
      int textH = words == null ? 0 : words.getPreferredSize().height;
      int h = Math.max(mark == null ? 0 : mark.getPreferredSize().height, textH + (east == null ? 0 : 6 + east.getPreferredSize().height));
      return new Dimension(Math.max(w, left + 40), h + in.top + in.bottom);
    }

    @Override
    public Dimension maximumLayoutSize(Container c) {
      return new Dimension(Integer.MAX_VALUE, preferredLayoutSize(c).height);
    }

    @Override
    public void layoutContainer(Container c) {
      boolean now = narrow(c);
      if (c instanceof JComponent j && !Boolean.valueOf(now).equals(j.getClientProperty("receipt.narrow"))) {
        // the preferred height changes with the mode, so let the parents measure again
        j.putClientProperty("receipt.narrow", now);
        SwingUtilities.invokeLater(() -> {
          invalidateTree(j);
          j.revalidate();
        });
      }
      if (!now) {
        super.layoutContainer(c);
        return;
      }
      Component mark = getLayoutComponent(WEST), words = getLayoutComponent(CENTER), east = getLayoutComponent(EAST);
      Insets in = c.getInsets();
      int x = in.left, y = in.top, w = c.getWidth() - in.left - in.right;
      if (mark != null) {
        Dimension m = mark.getPreferredSize();
        mark.setBounds(x, y, m.width, m.height);
        x += m.width + getHgap();
        w -= m.width + getHgap();
      }
      int textH = 0;
      if (words != null) {
        textH = words.getPreferredSize().height;
        words.setBounds(x, y, Math.max(0, w), textH);
      }
      if (east != null) {
        Dimension e = east.getPreferredSize();
        int ew = Math.min(e.width, Math.max(0, w));
        east.setBounds(x + Math.max(0, w) - ew, y + textH + 6, ew, e.height);
      }
    }
  }

  private void buildReceipts(MonthData d) {
    receipts.removeAll();
    receipts.put(title("Receipts"));
    receipts.gap(2);
    receiptCount.setName("ledger.count");
    receipts.put(receiptCount);
    receipts.gap(12);
    search.setName("ledger.search");
    search.getAccessibleContext().setAccessibleName("Search receipts");
    search.setToolTipText("Search by description, date, amount or ID");
    search.putClientProperty("placeholder", "Search by description, date, amount or ID");
    receipts.put(search);
    receipts.gap(12);
    for (int i = 0; i < chips.length; i++) {
      final Category c = i == 0 ? null : Category.values()[i - 1];
      int n = 0;
      for (Expense e : latest(d)) if (c == null || e.category == c) n++;
      chips[i] = new Chip((c == null ? "All" : pretty(c.name())) + "  " + n);
      chips[i].setName("ledger.filter." + (c == null ? "ALL" : c.name()));
      chips[i].addActionListener(ev -> select(c));
    }
    receipts.put(wrap(chips));
    receipts.gap(8);
    receiptRows.setName("ledger.list");
    receipts.put(receiptRows);
    search.getDocument()
        .addDocumentListener(
            new DocumentListener() {
              public void insertUpdate(DocumentEvent e) {
                show(filter);
              }

              public void removeUpdate(DocumentEvent e) {
                show(filter);
              }

              public void changedUpdate(DocumentEvent e) {
                show(filter);
              }
            });
  }

  private void select(Category c) {
    desk.ledgerFilter = c;
    desk.ledgerSelected = null;
    show(c);
    SwingUtilities.invokeLater(
        () -> receipts.scrollRectToVisible(new Rectangle(0, 0, receipts.getWidth(), Math.min(receipts.getHeight(), 300))));
  }

  private boolean matches(Expense e, String q) {
    if (q.isEmpty()) return true;
    String hay =
        (e.description + " " + e.id + " " + date(e.date) + " " + longDate(e.date) + " " + pretty(e.category.name()) + " "
                + Money.digits(e.amount) + " " + rm(e.amount))
            .toLowerCase(Locale.ENGLISH);
    for (String w : q.toLowerCase(Locale.ENGLISH).split("\\s+")) if (!hay.contains(w)) return false;
    return true;
  }

  private void show(Category only) {
    filter = only;
    for (int i = 0; i < chips.length; i++) chips[i].setSelected((i == 0 ? null : Category.values()[i - 1]) == only);
    receiptRows.removeAll();
    MonthData d = desk.service.data();
    String q = search.getText().strip();
    long sum = 0;
    int count = 0;
    for (Expense e : latest(d)) {
      if (only != null && only != e.category) continue;
      if (!matches(e, q)) continue;
      count++;
      sum += e.amount;
      JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
      actions.setOpaque(false);
      Icons.IconButton fix = new Icons.IconButton(Icons.EDIT, "Correct " + e.id, () -> correct(e));
      fix.setName("ledger.correct." + e.id);
      Icons.IconButton history = new Icons.IconButton(Icons.HISTORY, e.id + " history", () -> Dialogs.history(desk, e.id));
      history.setName("ledger.history." + e.id);
      actions.add(fix);
      actions.add(history);
      JComponent row = receiptLine(e, actions);
      if (e.id.equals(desk.ledgerSelected)) {
        Card mark = new Card(Theme.ICE, Theme.ICE_LINE, 0, 10);
        mark.put(row);
        row = mark;
      }
      row.setName("ledger.row." + e.id);
      if (count > 1) receiptRows.put(Dialogs.rule());
      receiptRows.put(row);
    }
    receiptCount.setText(
        (only == null ? "All categories" : pretty(only.name()))
            + "  ·  " + count + (count == 1 ? " receipt" : " receipts") + "  ·  " + rm(sum));
    if (count == 0) {
      Col empty = new Col();
      empty.setBorder(new EmptyBorder(18, 0, 8, 0));
      empty.put(
          body(
              d.revisionCount() == 0
                  ? "No receipts yet. Tell the AI assistant about rent, fares and meals and they appear here."
                  : q.isEmpty() ? "No receipts in this category yet." : "No receipts match \"" + q + "\"."));
      if (d.revisionCount() == 0) {
        empty.gap(10);
        empty.put(buttons(primary("Log expense", () -> desk.showPage(Desk.CHAT))));
      }
      receiptRows.put(empty);
    }
    invalidateTree(page);
    page.revalidate();
    page.repaint();
  }

  private void correct(Expense e) {
    boolean ok =
        new ReviewDialog(
                desk,
                new Draft(Money.digits(e.amount), e.date.toString(), e.description, e.category),
                e,
                desk.service.review(e),
                "Correct " + e.id,
                null)
            .open();
    if (ok) {
      desk.ledgerFilter = filter;
      desk.ledgerSelected = e.id;
      desk.showPage(Desk.LEDGER);
    }
  }

  // ---------------------------------------------------------------- PDF

  /** Where statements are saved: the Downloads folder, or the home folder if there is none. */
  static Path downloads() {
    Path home = Path.of(System.getProperty("user.home"));
    Path dl = home.resolve("Downloads");
    return Files.isDirectory(dl) ? dl : home;
  }

  static Path freeName(Path dir, String base) {
    Path p = dir.resolve(base + ".pdf");
    for (int i = 2; Files.exists(p); i++) p = dir.resolve(base + " (" + i + ").pdf");
    return p;
  }

  /**
   * A month-to-date report cuts off at today; a completed-month report covers the whole month and
   * is clearly labelled as such.
   */
  private void export(boolean completedMonth, Btn... buttons) {
    MonthData data = desk.service.data();
    if (data == null || data.plan == null) {
      Dialogs.info(this, "Download PDF", "Save the monthly plan first; there is nothing to report.");
      return;
    }
    YearMonth month = data.plan.month;
    LocalDate cutoff = completedMonth ? month.atEndOfMonth() : desk.service.today();
    if (!completedMonth && cutoff.isAfter(month.atEndOfMonth())) cutoff = month.atEndOfMonth();
    MonthlyStatement report;
    try {
      report = MonthlyStatement.forLedger(desk.service, cutoff);
    } catch (IllegalArgumentException ex) {
      Dialogs.info(this, "Download PDF", ex.getMessage());
      return;
    }
    String kind = completedMonth ? "whole-month" : "month-to-date";
    Path path = freeName(downloads(), "Lunch-Ledger-" + month + "-" + kind);
    renderPdf(report, data, path, completedMonth, month, cutoff, buttons);
  }

  private void renderPdf(
      MonthlyStatement statement, MonthData reportMonth, Path path, boolean completedMonth,
      YearMonth month, LocalDate cutoff, Btn... buttons) {
    StatementPdfRenderer renderer = new StatementPdfRenderer();
    String[] labels = new String[buttons.length];
    for (int i = 0; i < buttons.length; i++) {
      labels[i] = buttons[i].getText();
      buttons[i].setEnabled(false);
    }
    buttons[completedMonth ? 1 : 0].setText("Preparing PDF…");
    new SwingWorker<Void, Void>() {
      @Override
      protected Void doInBackground() throws Exception {
        SpendingSummary spending = SpendingSummary.forStatement(statement, desk.service, reportMonth);
        String summary = StatementSummary.generate(desk.interpreter, statement, spending);
        renderer.render(statement, summary, spending.flags(), path);
        return null;
      }

      @Override
      protected void done() {
        for (int i = 0; i < buttons.length; i++) {
          buttons[i].setText(labels[i]);
          buttons[i].setEnabled(true);
        }
        try {
          get();
          Toast.show(
              desk,
              "PDF saved to " + path.getParent().getFileName(),
              path.getFileName() + " · " + (completedMonth ? "whole of " + month(month) : "up to " + date(cutoff)) + ".",
              false,
              "Open",
              () -> open(path));
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
        } catch (ExecutionException ex) {
          Throwable cause = ex.getCause();
          Dialogs.info(
              LedgerPane.this,
              "Could not save the PDF",
              cause instanceof java.io.IOException io && io.getMessage() != null ? io.getMessage() : String.valueOf(cause));
        }
      }
    }.execute();
  }

  private void open(Path path) {
    try {
      if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
        Desktop.getDesktop().open(path.toFile());
      else Toast.show(desk, "Saved here", path.toString());
    } catch (Exception ex) {
      Toast.show(desk, "Saved here", path.toString());
    }
  }
}
