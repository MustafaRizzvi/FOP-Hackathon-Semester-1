package campus.ui;

import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Screen 2: what can I spend, and where can I eat. */
final class FinderPane extends JPanel {
  private final Desk desk;

  FinderPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BorderLayout());
    MonthData d = desk.service.data();
    BudgetService.Budget b = desk.service.budget();
    LocalDate today = desk.service.today();
    Plan plan = d.plan;
    Page page = new Page();
    page.setBorder(new EmptyBorder(4, 28, 24, 28));

    // Actions come first so they are reachable at any window size.
    Btn log = primary("Log expense", () -> desk.showPage(Desk.CHAT));
    log.setName("finder.log");
    Btn details = secondary("Budget details", desk::budgetDetails);
    details.setName("finder.details");
    page.put(buttons(log, details));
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

    // What can I spend?
    Grid metrics = grid(3, 12);
    metrics.add(
        metric(
            "Available for food",
            rm(b.available()),
            b.remaining() == 0 ? null : "across " + b.remaining() + " unfilled lunch" + (b.remaining() == 1 ? "" : "es"),
            b.available() == 0 ? MUTED : INK));
    if (b.remaining() > 0)
      metrics.add(
          metric(
              "Next lunch cap",
              rm(b.cap()),
              b.available() == 0
                  ? "Nothing left for food."
                  : b.remainder() == 0 ? "Rounded down to a whole sen." : b.remainder() + " sen held for later.",
              ACCENT));
    else if (b.deficit() > 0)
      metrics.add(metric("Deficit", rm(b.deficit()), "No cap while lunches are unplanned.", BAD));
    else metrics.add(metric("Residual balance", rm(b.balance()), "No cap: no lunches left to plan.", INK));
    metrics.add(
        b.next() == null
            ? metric("Next lunch", "None", noSlotReason(plan, expired), INK)
            : metric("Next lunch", date(b.next()), longDate(b.next()), INK));
    page.put(metrics);
    page.gap(14);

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

    MealFinder.Result result = MealFinder.find(d, b, desk.departure);

    // Departure, arrival and preferences stay in view.
    Col trip = card();
    trip.put(title("Your trip on " + date(b.next())));
    trip.gap(12);
    Grid cols = grid(3, 14);
    JComboBox<String> time = new JComboBox<>(timeChoices());
    time.setEditable(true);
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
    JLabel head = label(title + "  ·  " + items.length, 14, Font.BOLD, ACCENT);
    head.setName("finder.section." + title);
    page.put(head);
    page.gap(6);
    for (MealItem m : items) {
      JPanel line = new JPanel(new BorderLayout(16, 0)) {
        @Override
        public Dimension getMaximumSize() {
          return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
      };
      line.setOpaque(true);
      line.setBackground(CARD);
      line.setBorder(
          BorderFactory.createCompoundBorder(
              BorderFactory.createLineBorder(RULE),
              BorderFactory.createEmptyBorder(11, 14, 11, 14)));
      Col names = new Col();
      names.put(label(m.name(), 16, Font.BOLD, INK));
      String source = m.source().equals("DEMO") ? "Demo menu" : m.source().isBlank() ? "Source unknown" : m.source();
      names.gap(2);
      names.put(note(m.outlet() + "  ·  " + pretty(m.category()) + "  ·  " + pretty(m.tags()) + "  ·  " + source));
      line.add(names);
      Col price = new Col();
      JLabel amount = label(m.price() < 0 ? "Price unavailable" : rm(m.price()), 16, Font.BOLD, INK);
      amount.setHorizontalAlignment(SwingConstants.RIGHT);
      price.put(amount);
      if (m.price() >= 0) {
        long gap = b.cap() - m.price();
        JLabel vs = label(gap == 0 ? "At cap" : rm(gap) + " under cap", 13, MUTED);
        price.gap(2);
        price.put(vs);
      }
      price.gap(2);
      price.put(label(m.verified() ? "Open " + m.intervalAt(r.arrival()) : "Hours unverified", 13, MUTED));
      for (Component c : price.getComponents())
        if (c instanceof JLabel l) l.setAlignmentX(Component.RIGHT_ALIGNMENT);
      line.add(price, BorderLayout.EAST);
      page.put(line);
      page.gap(6);
    }
    page.gap(10);
  }
}
