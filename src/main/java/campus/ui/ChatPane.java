package campus.ui;

import static campus.ui.Style.*;

import campus.ai.*;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.awt.event.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.*;
import javax.swing.border.*;

/** Screen 3: describe a purchase; the AI drafts it, you review it, Java commits it. */
final class ChatPane extends JPanel {
  private final Desk desk;
  private final Page transcript = new Page();
  private final JScrollPane scroller;
  private final JTextArea input = new JTextArea(3, 40);
  private final Wrap status = new Wrap("", 13, Font.PLAIN, MUTED);
  private final Btn send, manual, cancel;
  private ChatInterpreter.Split pending;
  private SwingWorker<ChatInterpreter.Reply, Void> worker;
  private JComponent busyBubble;
  private long generation;

  ChatPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BorderLayout());
    transcript.setBorder(new EmptyBorder(0, 32, 16, 32));
    transcript.startAtTop = false;
    scroller = scroll(transcript);
    add(scroller);

    input.setLineWrap(true);
    input.setWrapStyleWord(true);
    input.setFont(sans(15, Font.PLAIN));
    input.setForeground(INK);
    input.setName("chat.input");
    input.getAccessibleContext().setAccessibleName("Expense message");
    input.setBorder(inputBorder(false));
    input.addFocusListener(
        new FocusAdapter() {
          @Override
          public void focusGained(FocusEvent e) {
            input.setBorder(inputBorder(true));
          }

          @Override
          public void focusLost(FocusEvent e) {
            input.setBorder(inputBorder(false));
          }
        });
    input.getInputMap().put(KeyStroke.getKeyStroke("ENTER"), "send");
    input.getInputMap().put(KeyStroke.getKeyStroke("shift ENTER"), "insert-break");
    input.getActionMap()
        .put(
            "send",
            new AbstractAction() {
              public void actionPerformed(ActionEvent e) {
                if (send.isEnabled()) send();
              }
            });

    send = primary("Interpret message", this::send);
    send.setName("chat.send");
    manual = secondary("Enter manually", () -> manual(null));
    manual.setName("chat.manual");
    cancel = secondary("Cancel draft", this::cancel);
    cancel.setName("chat.cancel");

    Col composer = new Col();
    composer.setOpaque(true);
    composer.setBackground(CARD);
    composer.setBorder(
        new CompoundBorder(new MatteBorder(1, 0, 0, 0, RULE), new EmptyBorder(12, 32, 14, 32)));
    JPanel head = new JPanel(new BorderLayout());
    head.setOpaque(false);
    head.add(caption("YOUR MESSAGE"), BorderLayout.WEST);
    JLabel mode = label(desk.interpreter.mode(), 12, Font.BOLD, ACCENT);
    mode.setName("chat.mode");
    head.add(mode, BorderLayout.EAST);
    head.setAlignmentX(Component.LEFT_ALIGNMENT);
    head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
    composer.put(head);
    composer.gap(6);
    composer.put(wrapInput());
    composer.gap(10);
    JPanel actions = buttons(send, manual, cancel);
    actions.setBorder(new EmptyBorder(4, 0, 4, 0));
    composer.put(actions);
    composer.gap(6);
    composer.put(status);
    add(composer, BorderLayout.SOUTH);
    welcome();
    reset();
  }

  private static Border inputBorder(boolean focus) {
    int t = focus ? 2 : 1;
    return new RoundBorder(focus ? ACCENT : RULE, 8, t, new Insets(10 - t, 13 - t, 10 - t, 13 - t));
  }

  private JComponent wrapInput() {
    JPanel p =
        new JPanel(new BorderLayout()) {
          @Override
          public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
          }
        };
    p.setOpaque(false);
    p.add(input);
    p.setAlignmentX(Component.LEFT_ALIGNMENT);
    return p;
  }

  // ---------------------------------------------------------------- transcript

  private Col bubble(String who, Color accent) {
    boolean bad = accent == BAD;
    Col c = new Card(bad ? Theme.BAD_BG : CARD, bad ? Theme.BAD_LINE : RULE, 14, 18);
    c.put(label(who, 12, Font.BOLD, bad ? BAD : MUTED));
    c.gap(4);
    return c;
  }

  private void post(JComponent c) {
    transcript.put(c);
    transcript.gap(10);
    invalidateTree(transcript);
    transcript.revalidate();
    Timer t =
        new Timer(
            90,
            e -> {
              JScrollBar bar = scroller.getVerticalScrollBar();
              bar.setValue(bar.getMaximum());
            });
    t.setRepeats(false);
    t.start();
  }

  private void welcome() {
    Col c = bubble("Lunch Ledger", ACCENT);
    c.put(
        body(
            "Tell me what you spent, in your own words. I turn it into a draft for you to check;"
                + " nothing is saved until you confirm it. Try one of these:"));
    c.gap(10);
    String[] examples = {
      "I spent RM 8.50 on lunch at the canteen.",
      "Lunch and bus fare came to RM 12.",
      "I paid RM 300 for rent.",
      "I paid RM 28 for a bus pass."
    };
    Btn[] prompts = new Btn[examples.length];
    for (int i = 0; i < examples.length; i++) {
      final String example = examples[i];
      prompts[i] =
          secondary(
              example,
              () -> {
                if (pending == null && worker == null) {
                  input.setText(example);
                  input.requestFocusInWindow();
                }
              });
      prompts[i].setName("chat.example");
    }
    c.put(wrap(prompts));
    post(c);
  }

  private void addUser(String text) {
    Col c = bubble("You", MUTED);
    c.put(body(text));
    post(c);
  }

  private void addAssistant(String text) {
    Col c = bubble("Lunch Ledger", ACCENT);
    c.put(body(text));
    post(c);
  }

  private void addError(String text) {
    Col c = bubble("Could not read that", BAD);
    c.put(new Wrap(text, 14, Font.PLAIN, INK));
    c.setName("chat.error");
    post(c);
  }

  private void addQuestion(ChatInterpreter.Split s) {
    Col c = bubble("Lunch Ledger", ACCENT);
    c.setName("chat.question");
    c.put(body(s.question()));
    c.gap(4);
    c.put(
        note(
            "Total "
                + rm(s.total())
                + ". Reply with both amounts, for example RM 8 and RM 4. They must add up to the"
                + " total."));
    c.gap(10);
    Btn confirm = primary("Confirm", null);
    confirm.setEnabled(false);
    confirm.setName("chat.confirm");
    confirm.setToolTipText("Answer the question first. Confirm unlocks in the review form.");
    c.put(
        buttons(
            confirm, secondary("Enter amounts manually", () -> manual(null))));
    post(c);
  }

  private void addSaved(Expense e) {
    Col c = bubble("Saved to the month ledger", ACCENT);
    c.put(body(e.id + "  ·  " + e.description + "  ·  " + rm(e.amount)));
    c.gap(2);
    c.put(link(
        "Open " + e.id + " in the ledger",
        () -> {
          desk.ledgerFilter = e.category;
          desk.ledgerSelected = e.id;
          desk.showPage(Desk.LEDGER);
        }));
    post(c);
  }

  // ---------------------------------------------------------------- state

  private void idle() {
    input.setEnabled(true);
    send.setEnabled(true);
    manual.setEnabled(true);
    cancel.setEnabled(pending != null);
    status.setText(
        pending == null
            ? "Enter sends. Shift+Enter adds a line."
            : "Answer the question above with both amounts, or cancel the draft.");
  }

  private void reset() {
    generation++;
    if (worker != null) worker.cancel(true);
    worker = null;
    pending = null;
    idle();
  }

  private void cancel() {
    boolean wasBusy = worker != null;
    reset();
    removeBusy();
    if (wasBusy)
      addAssistant("Draft cancelled. No expense was recorded.");
    idle();
    input.requestFocusInWindow();
  }

  private void removeBusy() {
    if (busyBubble == null) return;
    transcript.remove(busyBubble);
    busyBubble = null;
    invalidateTree(transcript);
    transcript.revalidate();
    transcript.repaint();
  }

  private void send() {
    String message = input.getText().strip();
    if (message.isEmpty()) {
      status.setText("Enter a purchase first, or choose Enter manually.");
      status.setForeground(BAD);
      input.requestFocusInWindow();
      return;
    }
    status.setForeground(MUTED);
    var split = pending;
    var day = desk.service.today();
    final long requestGeneration = generation;
    addUser(message);
    input.setText("");
    input.setEnabled(false);
    send.setEnabled(false);
    manual.setEnabled(false);
    cancel.setEnabled(true);
    status.setText("Reading expense details…");
    Col busy = bubble("Lunch Ledger", ACCENT);
    busy.setName("chat.busy");
    busy.put(note("Reading expense details…"));
    busyBubble = busy;
    post(busy);
    worker =
        new SwingWorker<>() {
          @Override
          protected ChatInterpreter.Reply doInBackground() throws Exception {
            return desk.interpreter.interpret(message, day, split);
          }

          @Override
          protected void done() {
            if (worker != this || generation != requestGeneration || isCancelled()
                || !desk.isDisplayable()) return;
            worker = null;
            removeBusy();
            try {
              var reply = get();
              if (reply.split() != null) {
                pending = reply.split();
                addQuestion(pending);
                idle();
                input.requestFocusInWindow();
                return;
              }
              idle();
              review(reply.drafts(), split != null, null);
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
              reset();
            } catch (CancellationException ex) {
              reset();
            } catch (ExecutionException ex) {
              Throwable cause = ex.getCause();
              String why =
                  cause instanceof ChatInterpreter.ManualReviewFailure failure
                      ? failureMessage((Exception) failure)
                      : cause.getMessage() == null
                          ? cause.getClass().getSimpleName()
                          : cause.getMessage();
              addError(why + " You can enter the details manually.");
              idle();
              manual("Could not interpret the message. " + why);
            }
          }
        };
    worker.execute();
  }

  /**
   * The first line states the problem; the recovery lines (original message, message to recover)
   * stay out of the manual form notice so it remains readable.
   */
  private static String failureMessage(Exception failure) {
    String text = failure.getMessage();
    int cut = text.indexOf('\n');
    return cut < 0 ? text : text.substring(0, cut);
  }

  private void manual(String notice) {
    if (pending != null) {
      manualSplit(notice);
      return;
    }
    Draft d = new Draft("", desk.service.today().toString(), "", null);
    review(new Draft[] {d}, false, notice);
  }

  private void manualSplit(String notice) {
    Draft[] drafts = new SplitDialog(desk, pending, notice).open();
    if (drafts == null) {
      status.setText("Answer the question above with both amounts, or cancel the draft.");
      return;
    }
    review(drafts, true, null);
  }

  private void review(Draft[] drafts, boolean split, String notice) {
    int saved = 0;
    for (int i = 0; i < drafts.length; i++) {
      Draft d = drafts[i];
      Review token;
      try {
        token =
            split
                ? desk.service.splitReview(Money.parse(d.amount(), "Amount"), d.category())
                : desk.service.review(null);
      } catch (ValidationException ex) {
        addError(ex.getMessage());
        break;
      }
      String title = split ? "Review expense " + (i + 1) + " of " + drafts.length : "Review expense";
      ReviewDialog dialog = new ReviewDialog(desk, d, null, token, title, notice, i + 1, drafts.length);
      if (!dialog.open()) break;
      saved++;
      addSaved(dialog.result());
    }
    pending = null;
    idle();
    if (saved == 0) addAssistant("Draft discarded. No expense was recorded.");
    input.requestFocusInWindow();
  }

  // ---------------------------------------------------------------- manual split

  private static final class SplitDialog extends JDialog {
    private final ChatInterpreter.Split split;
    private final Input first = new Input(""), second = new Input("");
    private final Field firstF, secondF;
    private final Banner problem = new Banner(true);
    private Draft[] result;
    private final String day;

    SplitDialog(Desk desk, ChatInterpreter.Split split, String notice) {
      super(desk, "Split " + rm(split.total()), true);
      this.split = split;
      this.day = desk.service.today().toString();
      getContentPane().setBackground(BG);
      first.setName("split.first");
      second.setName("split.second");
      firstF = new Field(pretty(split.first().name()) + " (RM)", first);
      secondF = new Field(pretty(split.second().name()) + " (RM)", second);
      Col body = new Col();
      body.setBorder(new EmptyBorder(20, 24, 6, 24));
      body.put(label("Split " + rm(split.total()), 20, Font.BOLD, INK));
      body.gap(4);
      body.put(note(split.question()));
      body.gap(12);
      if (notice != null && !notice.isBlank()) {
        body.put(new Banner(true, notice));
        body.gap(12);
      }
      Grid g = grid(2, 12);
      g.add(firstF);
      g.add(secondF);
      body.put(g);
      body.gap(10);
      body.put(problem);
      Btn ok = primary("Continue to review", this::accept);
      ok.setName("split.ok");
      Btn cancel = secondary("Cancel", this::dispose);
      JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
      south.setBackground(CARD);
      south.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
      south.add(cancel);
      south.add(ok);
      setLayout(new BorderLayout());
      add(body);
      add(south, BorderLayout.SOUTH);
      getRootPane().setDefaultButton(ok);
      getRootPane()
          .registerKeyboardAction(
              e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
      setSize(500, 400);
      for (int i = 0; i < 3; i++) {
        invalidateTree(getContentPane());
        getContentPane().validate();
      }
      setSize(500, body.getPreferredSize().height + 110);
      invalidateTree(getContentPane());
      getContentPane().validate();
      setLocationRelativeTo(desk);
    }

    private void accept() {
      firstF.clear();
      secondF.clear();
      problem.hideMessage();
      long a, b;
      try {
        a = Money.parse(first.getText(), "First");
      } catch (ValidationException ex) {
        firstF.fail(ex.getMessage());
        first.requestFocusInWindow();
        return;
      }
      try {
        b = Money.parse(second.getText(), "Second");
      } catch (ValidationException ex) {
        secondF.fail(ex.getMessage());
        second.requestFocusInWindow();
        return;
      }
      if (a <= 0 || b <= 0 || a + b != split.total()) {
        problem.show("Both amounts must be above zero and add up to " + rm(split.total()) + ".");
        first.requestFocusInWindow();
        return;
      }
      result =
          new Draft[] {
            new Draft(first.getText().strip(), day, "", split.first()),
            new Draft(second.getText().strip(), day, "", split.second())
          };
      dispose();
    }

    Draft[] open() {
      setVisible(true);
      return result;
    }
  }
}
