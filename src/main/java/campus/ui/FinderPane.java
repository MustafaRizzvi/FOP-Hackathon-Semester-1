package campus.ui;

import static campus.model.Money.rm;
import static campus.ui.Style.*;

import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.time.*;
import javax.swing.*;

final class FinderPane extends JPanel {
  private final Desk desk;

  FinderPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
    MonthData d = desk.service.data();
    var b = desk.service.budget();
    JPanel metrics = grid(3, 10);
    metrics.add(metric("Available for food", rm(b.available())));
    metrics.add(metric("Unfilled lunches", "" + b.remaining()));
    metrics.add(
        b.remaining() > 0
            ? metric("Next lunch cap", rm(b.cap()))
            : metric("Residual balance", rm(b.balance())));
    Style.add(this, metrics);
    gap(this, 12);
    if (b.deficit() > 0) {
      Style.add(this, label("Deficit   " + rm(b.deficit()), 16, BAD));
      gap(this, 8);
    }
    if (!d.plan.acknowledged) {
      Style.add(
          this,
          row(
              label("Earlier expenses entered?", 14, INK),
              button("Log earlier expense", false, () -> desk.showPage(2)),
              button(
                  "Acknowledge",
                  false,
                  () -> {
                    if (desk.attempt(this, desk.service::acknowledge, s -> null)) desk.showPage(1);
                  })));
      gap(this, 8);
    }
    JPanel actions =
        row(
            button("Log expense", true, () -> desk.showPage(2)),
            button("Budget details", false, desk::details));
    Style.add(this, actions);
    gap(this, 12);
    var result = MealFinder.find(d, b, desk.departure);
    JPanel slot = card();
    Style.add(slot, heading(b.next() == null ? "No lunches planned." : date(b.next())));
    gap(slot, 6);
    String[] raw = new String[24 * 12];
    for (int i = 0; i < raw.length; i++) raw[i] = LocalTime.of(i / 12, (i % 12) * 5).toString();
    JComboBox<String> time = new JComboBox<>(raw);
    time.setEditable(true);
    time.setSelectedItem(desk.departure.toString());
    time.getAccessibleContext().setAccessibleName("Planned lunch departure time");
    JButton apply =
        button(
            "Apply",
            false,
            () -> {
              try {
                String t = time.getEditor().getItem().toString();
                if (!t.matches("[0-9]{2}:[0-9]{2}")) throw new DateTimeException("HH:mm");
                desk.departure = LocalTime.parse(t);
                desk.showPage(1);
              } catch (DateTimeException e) {
                desk.message("Departure time", "Enter a 24-hour time, such as 11:25.");
                mark(time);
              }
            });
    JLabel dep = label("Depart", 14, MUTED);
    dep.setLabelFor(time);
    String arrivalText =
        result.arrival() == null
            ? "Arrival unavailable without a planned lunch date."
            : "Arrive  "
                + date(result.arrival().toLocalDate())
                + "  "
                + result.arrival().toLocalTime();
    apply.setEnabled(b.next() != null);
    Style.add(
        slot,
        row(dep, time, apply, label(arrivalText, 14, INK)));
    Style.add(
        slot,
        label(
            d.plan.minutes
                + " min journey    ·    "
                + pretty(d.plan.categories.replace(", ", ",").replace(",", ", "))
                + " category    ·    "
                + pretty(d.plan.tags.replace(",", ", "))
                + " diet",
            14,
            MUTED));
    Style.add(this, slot);
    gap(this, 15);
    Style.add(this, heading("Demo menu"));
    gap(this, 5);
    if (!result.explanation().isEmpty()) {
      Style.add(this, note(result.explanation()));
      gap(this, 7);
    }
    section("Open at arrival", result.open(), result, b);
    section("Check hours before going", result.uncertain(), result, b);
    section("Price unavailable", result.unpriced(), result, b);
  }

  private void section(
      String title, MealItem[] items, MealFinder.Result r, BudgetService.Budget b) {
    if (items.length == 0) return;
    Style.add(this, label(title, 15, PINE));
    gap(this, 4);
    for (MealItem m : items) {
      JPanel line = panel(new BorderLayout(14, 0));
      line.setOpaque(true);
      line.setBackground(WHITE);
      line.setBorder(
          BorderFactory.createCompoundBorder(
              BorderFactory.createMatteBorder(0, 0, 1, 0, RULE),
              BorderFactory.createEmptyBorder(9, 13, 9, 13)));
      JPanel names = column();
      Style.add(names, label(m.name(), 17, INK));
      String source =
          m.source().equals("DEMO")
              ? "Demo menu"
              : m.source().isBlank() ? "Source unknown" : m.source();
      Style.add(
          names,
          label(
              m.outlet()
                  + "   ·   "
                  + source
                  + "   ·   "
                  + pretty(m.category())
                  + "   ·   "
                  + pretty(m.tags()),
              13,
              MUTED));
      line.add(names);
      JPanel price = column();
      Style.add(
          price,
          label(
              m.price() < 0
                  ? "Price unavailable"
                  : rm(m.price())
                      + (b.cap() == m.price()
                          ? "   ·   At cap"
                          : "   ·   " + rm(b.cap() - m.price()) + " under cap"),
              14,
              INK));
      Style.add(
          price,
          label(
              m.verified() ? "Open   " + m.intervalAt(r.arrival()) : "Hours unverified",
              13,
              MUTED));
      line.add(price, BorderLayout.EAST);
      Style.add(this, line);
    }
    gap(this, 10);
  }
}
