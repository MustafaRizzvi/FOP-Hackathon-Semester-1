package campus.ui;

import static campus.ui.Style.*;

import campus.ai.*;
import campus.io.*;
import campus.model.*;
import campus.service.*;
import campus.ui.Style.Btn;
import campus.ui.Style.Col;
import campus.ui.Style.Kind;

import java.awt.*;
import java.time.*;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** The window: a navigation rail, a page header and the four required screens. */
public final class Desk extends JFrame {
  static final int PLAN = 0, FINDER = 1, CHAT = 2, LEDGER = 3;
  private static final String[] NAMES = {"Monthly plan", "Lunch finder", "Expense chat", "Month ledger"};
  private static final String[] ASKS = {
    "Set the month once. Your original food target then stays on record.",
    "What can I spend, and where can I eat?",
    "Describe a purchase. You review every detail before it is saved.",
    "Where the allowance went, against the original plan."
  };

  final LedgerService service;
  final ChatInterpreter interpreter;
  final boolean demo;
  LocalTime departure = LocalTime.of(11, 25);
  Category ledgerFilter;
  String ledgerSelected;

  private final JPanel host = new JPanel(new BorderLayout());
  private final Btn[] nav = new Btn[4];
  private final JLabel monthLabel = label("", 14, Font.BOLD, INK),
      dayLabel = label("", 12, MUTED);
  private final Runnable rollover;
  private int current;
  private LocalDate displayedDay;
  private ChatPane chat;

  public Desk(LedgerService service, ChatInterpreter interpreter, boolean demo, Runnable rollover) {
    super("Campus Lunch Budget");
    this.service = service;
    this.interpreter = interpreter;
    this.demo = demo;
    this.rollover = rollover;
    setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
    setLayout(new BorderLayout());
    getContentPane().setBackground(BG);

    Col rail = new Col();
    rail.put(label("Lunch Ledger", 19, Font.BOLD, INK));
    rail.gap(2);
    rail.put(label("Campus lunch budget", 12, MUTED));
    rail.gap(26);
    for (int i = 0; i < nav.length; i++) {
      final int index = i;
      nav[i] = new Btn(NAMES[i], Kind.NAV, () -> showPage(index));
      nav[i].setToolTipText(NAMES[i] + "  (Ctrl+" + (i + 1) + ")");
      nav[i].setName("nav." + i);
      rail.put(nav[i]);
      rail.gap(4);
      getRootPane()
          .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
          .put(KeyStroke.getKeyStroke("ctrl " + (i + 1)), "page" + i);
      getRootPane()
          .getActionMap()
          .put(
              "page" + i,
              new AbstractAction() {
                public void actionPerformed(java.awt.event.ActionEvent e) {
                  if (nav[index].isEnabled()) showPage(index);
                }
              });
    }
    Col footer = new Col();
    footer.put(monthLabel);
    footer.gap(2);
    footer.put(dayLabel);
    JPanel railBody = new JPanel(new BorderLayout());
    railBody.setOpaque(true);
    railBody.setBackground(RAIL);
    railBody.setBorder(
        new javax.swing.border.CompoundBorder(
            new javax.swing.border.MatteBorder(0, 0, 0, 1, RULE), new EmptyBorder(26, 14, 20, 14)));
    railBody.add(rail, BorderLayout.NORTH);
    railBody.add(footer, BorderLayout.SOUTH);
    railBody.setPreferredSize(new Dimension(190, 500));
    add(railBody, BorderLayout.WEST);

    host.setOpaque(false);
    add(host, BorderLayout.CENTER);

    setMinimumSize(new Dimension(940, 640));
    Rectangle screen = GraphicsEnvironment.isHeadless()
        ? new Rectangle(0, 0, 1366, 768)
        : GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    setSize(Math.min(1180, screen.width - 60), Math.min(800, screen.height - 40));
    setLocationRelativeTo(null);
    displayedDay = service.today();
    showPage(service.data() == null ? PLAN : FINDER);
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
    LocalDate now = service.today();
    if (now.equals(displayedDay)) return;
    if (!YearMonth.from(now).equals(YearMonth.from(displayedDay))) {
      dispose();
      rollover.run();
      return;
    }
    displayedDay = now;
    if (current != CHAT) showPage(current);
    else updateDates();
  }

  private void updateDates() {
    monthLabel.setText(month(YearMonth.from(service.today())));
    dayLabel.setText((demo ? "Demo clock · " : "Kuala Lumpur · ") + date(service.today()));
  }

  int currentPage() {
    return current;
  }

  void showPage(int index) {
    current = index;
    updateDates();
    for (int i = 0; i < nav.length; i++) {
      nav[i].setEnabled(i == PLAN || service.data() != null);
      nav[i].setCurrent(i == index);
    }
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
    Col header = new Col();
    header.setBorder(new EmptyBorder(22, 28, 12, 28));
    JLabel h = label(NAMES[index], 26, Font.BOLD, INK);
    h.getAccessibleContext().setAccessibleName(NAMES[index]);
    header.put(h);
    header.gap(3);
    header.put(label(ASKS[index], 14, MUTED));
    host.removeAll();
    host.add(header, BorderLayout.NORTH);
    host.add(pane, BorderLayout.CENTER);
    host.revalidate();
    host.repaint();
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
