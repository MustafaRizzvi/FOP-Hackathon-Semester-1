package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.io.IOException;
import java.time.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Screen 2: what can I spend, and where can I eat. */
final class FinderPane extends JPanel {
  private final Desk desk;
  private MealItem.Catalogue catalogue;

  FinderPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BorderLayout());
    MonthData d = desk.service.data();
    BudgetService.Budget b = desk.service.budget();
    LocalDate today = desk.service.today();
    Plan plan = d.plan;
    Page page = new Page();
    page.setBorder(new EmptyBorder(0, 32, 24, 32));

    // Actions come first so they are reachable at any window size.
    Btn log = primary("Log expense", () -> desk.showPage(Desk.CHAT));
    log.setName("finder.log");
    Btn details = secondary("Budget details", desk::budgetDetails);
    details.setName("finder.details");
    Btn browse = secondary("Browse Ondewei menu", () -> showOndewei(false));
    browse.setName("finder.ondewei.menu");
    Btn picks = secondary("Recommended for you", () -> showOndewei(true));
    picks.setName("finder.ondewei.picks");
    page.put(buttons(log, details));
    page.gap(8);
    page.put(buttons(browse, picks));
    page.gap(14);

    // Messages that change what the numbers mean.
    if (!plan.acknowledged) {
      Btn acknowledge = secondary("Acknowledge", null);
      acknowledge.setName("finder.acknowledge");
      Banner earlier =
          new Banner(
              false,
              "Earlier expenses entered? If you started mid-month, record earlier payments and"
                  + " purchases in Expense chat using their real dates.",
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
      page.gap(10);
    }
    if (b.deficit() > 0) {
      page.put(
          new Banner(
              true,
              "Deficit "
                  + rm(b.deficit())
                  + ". Spending and commitments have passed the allowance, so nothing is available"
                  + " for food."));
      page.gap(10);
    }
    int expired = 0;
    for (int i = 0; i < plan.slotCount; i++)
      if (plan.slot(i).isBefore(today) && BudgetService.vacant(d, plan.slot(i), null)) expired++;
    if (expired > 0) {
      page.put(
          new Banner(
              false,
              expired
                  + " planned date"
                  + (expired == 1 ? " has" : "s have")
                  + " passed with no lunch logged. "
                  + (expired == 1 ? "It no longer counts" : "They no longer count")
                  + " towards your cap."));
      page.gap(10);
    }

    MealFinder.Result result = b.next() == null ? null : MealFinder.find(d, b, desk.departure);
    if (b.next() != null) {
      page.put(hero(b, plan, result));
      page.gap(16);
      Grid metrics = grid(2, 16);
      metrics.add(
          metric(
              "Available for food",
              rm(b.available()),
              "across " + b.remaining() + " unfilled lunch" + (b.remaining() == 1 ? "" : "es"),
              b.available() == 0 ? MUTED : INK));
      metrics.add(
          metric(
              "Lunches left",
              "" + b.remaining(),
              b.remainder() == 0 ? "Caps are rounded down to a whole sen." : b.remainder() + " sen held for later.",
              INK));
      page.put(metrics);
    } else {
      Grid metrics = grid(3, 16);
      metrics.add(metric("Available for food", rm(b.available()), null, b.available() == 0 ? MUTED : INK));
      if (b.deficit() > 0)
        metrics.add(metric("Deficit", rm(b.deficit()), "No cap while lunches are unplanned.", BAD));
      else metrics.add(metric("Residual balance", rm(b.balance()), "No cap: no lunches left to plan.", INK));
      metrics.add(metric("Next lunch", "None", noSlotReason(plan, expired), INK));
      page.put(metrics);
    }
    page.gap(16);

    if (b.next() == null) {
      Col empty = card();
      empty.put(title("No lunches planned."));
      empty.gap(6);
      empty.put(note(noSlotReason(plan, expired)));
      empty.gap(8);
      empty.put(note("Your plan is locked, so no dates can be added. Log any remaining purchases in Expense chat."));
      page.put(empty);
      add(scroll(page));
      return;
    }

    // Departure, arrival and preferences stay in view.
    Col trip = card();
    trip.put(title("Your trip on " + date(b.next())));
    trip.gap(12);
    Grid cols = grid(3, 14);
    JComboBox<String> time = new JComboBox<>(timeChoices());
    time.setEditable(true);
    combo(time);
    time.setRenderer(new ComboRenderer(v -> String.valueOf(v)));
    time.setSelectedItem(desk.departure.toString());
    time.setName("finder.depart");
    Field departF = new Field("Planned departure (24-hour)", time);
    Runnable apply =
        () -> {
          String t = String.valueOf(time.getEditor().getItem()).strip();
          try {
            if (!t.matches("[0-9]{1,2}:[0-9]{2}")) throw new DateTimeException("format");
            desk.departure = LocalTime.parse(t.length() == 4 ? "0" + t : t);
            desk.showPage(Desk.FINDER);
          } catch (DateTimeException ex) {
            departF.fail("Enter a 24-hour time such as 11:25.");
            time.requestFocusInWindow();
          }
        };
    Btn update = secondary("Update", apply);
    update.setName("finder.update");
    time.addActionListener(e -> {
      if ("comboBoxChanged".equals(e.getActionCommand()) || "comboBoxEdited".equals(e.getActionCommand())) departF.clear();
    });
    time.getEditor().getEditorComponent().addKeyListener(
        new java.awt.event.KeyAdapter() {
          @Override
          public void keyPressed(java.awt.event.KeyEvent e) {
            if (e.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
              apply.run();
              e.consume();
            } else departF.clear();
          }
        });
    Col dep = new Col();
    dep.put(departF);
    dep.gap(8);
    dep.put(update);
    cols.add(dep);
    LocalDateTime arrival = result.arrival();
    Col journey = new Col();
    journey.put(caption("Journey"));
    journey.gap(6);
    journey.put(label(plan.minutes + " min", 20, Font.BOLD, INK));
    journey.gap(2);
    journey.put(note("one way, saved in your plan"));
    cols.add(journey);
    Col arrive = new Col();
    arrive.put(caption("Arrival at the outlet"));
    arrive.gap(6);
    boolean sameDay = arrival.toLocalDate().equals(b.next());
    arrive.put(label(arrival.toLocalTime().toString(), 20, Font.BOLD, sameDay ? INK : BAD));
    arrive.gap(2);
    arrive.put(note(date(arrival.toLocalDate())));
    cols.add(arrive);
    trip.put(cols);
    trip.gap(12);
    trip.put(
        note(
            "Looking for:  "
                + names(plan.tags)
                + " diet  ·  "
                + (plan.categories.equals("ANY") ? "any food category" : names(plan.categories))
                + "  ·  at or under "
                + rm(b.cap())));
    page.put(trip);
    page.gap(18);

    // Where can I eat?
    page.put(label("Where to eat", 18, Font.BOLD, INK));
    page.gap(8);
    if (!result.explanation().isEmpty()) {
      Banner reason = new Banner(false, result.explanation());
      reason.setName("finder.reason");
      page.put(reason);
      page.gap(10);
    }
    section(page, "Open at your arrival", result.open(), result, b);
    section(page, "Check hours before going", result.uncertain(), result, b);
    section(page, "Price unavailable", result.unpriced(), result, b);
    add(scroll(page));
  }

  private void showOndewei(boolean recommended) {
    try {
      if (catalogue == null) catalogue = MealFinder.loadOndewei();
    } catch (IOException ex) {
      Dialogs.info(this, "Ondewei menu unavailable", ex.getMessage());
      return;
    }

    if (recommended) {
      OndeweiPane.show(this, "Recommended for you",
          OndeweiPane.recommendations(catalogue, desk.service.data().plan, desk.service.budget(),
              desk.ondeweiCart));
    } else {
      OndeweiPane.show(this, "Browse Ondewei menu", OndeweiPane.browse(catalogue, desk.ondeweiCart));
    }
  }

  /** Banner: the next lunch, the trip, and the cap, on the light gradient hero card. */
  private static final class HeroBanner extends HeroCard {
    HeroBanner() {
      super(20, 24);
      setLayout(new BorderLayout(20, 0));
    }
  }

  private JComponent hero(BudgetService.Budget b, Plan plan, MealFinder.Result result) {
    HeroBanner h = new HeroBanner();
    h.setName("finder.hero");
    Col left = new Col();
    left.put(caption("Next planned lunch"));
    left.gap(6);
    left.put(label(date(b.next()), 32, Font.BOLD, INK));
    left.gap(2);
    left.put(label(longDate(b.next()), 14, MUTED));
    left.gap(14);
    LocalDateTime arrival = result.arrival();
    boolean sameDay = arrival.toLocalDate().equals(b.next());
    Pill trip =
        pill(
            "Depart " + desk.departure + "  →  Arrive " + arrival.toLocalTime() + (sameDay ? "" : "  (" + date(arrival.toLocalDate()) + ")"),
            sameDay ? Tone.INFO : Tone.BAD);
    trip.setName("finder.trip");
    left.put(trip);
    h.add(left);
    Card cap = new Card(CARD, RULE, 16, 18, true);
    cap.put(caption("Next lunch cap"));
    cap.gap(6);
    cap.put(label(rm(b.cap()), 30, Font.BOLD, b.available() == 0 ? MUTED : INK));
    cap.gap(4);
    cap.put(
        new Wrap(
            b.available() == 0
                ? "Nothing left for food."
                : b.remainder() == 0 ? "Rounded down to a whole sen." : b.remainder() + " sen held for later.",
            13,
            Font.PLAIN,
            MUTED));
    cap.setPreferredSize(new Dimension(240, cap.getPreferredSize().height));
    h.add(cap, BorderLayout.EAST);
    return h;
  }

  private static String noSlotReason(Plan plan, int expired) {
    if (plan.slotCount == 0) return "You did not select any campus dates.";
    if (expired > 0) return "The remaining planned dates have passed.";
    return "Every planned date has a lunch logged.";
  }

  private static String[] timeChoices() {
    String[] raw = new String[24 * 4];
    for (int i = 0; i < raw.length; i++) raw[i] = LocalTime.of(i / 4, (i % 4) * 15).toString();
    return raw;
  }

  private void section(Page page, String title, MealItem[] items, MealFinder.Result r, BudgetService.Budget b) {
    if (items.length == 0) return;
    JLabel head = label(title + "  ·  " + items.length, 14, Font.BOLD, MUTED);
    head.setName("finder.section." + title);
    page.put(head);
    page.gap(6);
    for (MealItem m : items) {
      Card line = new Card(CARD, RULE, 14, 18);
      line.setLayout(new BorderLayout(16, 0));
      Col names = new Col();
      names.put(label(m.name(), 15, Font.BOLD, INK));
      String source = m.source().equals("DEMO") ? "Demo menu" : m.source().isBlank() ? "Source unknown" : m.source();
      names.gap(3);
      names.put(note(m.outlet() + "  ·  " + pretty(m.category()) + "  ·  " + pretty(m.tags()) + "  ·  " + source));
      line.add(names);
      Col price = new Col();
      JLabel amount = label(m.price() < 0 ? "Price unavailable" : rm(m.price()), 15, Font.BOLD, INK);
      amount.setHorizontalAlignment(SwingConstants.RIGHT);
      amount.setAlignmentX(Component.RIGHT_ALIGNMENT);
      price.add(amount);
      if (m.price() >= 0) {
        long gap = b.cap() - m.price();
        price.add(Box.createVerticalStrut(4));
        Pill vs = pill(gap == 0 ? "At cap" : rm(gap) + " under cap", Tone.OK);
        vs.setAlignmentX(Component.RIGHT_ALIGNMENT);
        price.add(vs);
      }
      price.add(Box.createVerticalStrut(4));
      Pill hours =
          m.verified()
              ? pill("Open " + m.intervalAt(r.arrival()), Tone.OK)
              : pill("Hours unverified", Tone.WARN);
      hours.setAlignmentX(Component.RIGHT_ALIGNMENT);
      price.add(hours);
      line.add(price, BorderLayout.EAST);
      page.put(line);
      page.gap(6);
    }
    page.gap(10);
  }
}
