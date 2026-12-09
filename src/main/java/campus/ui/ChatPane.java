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

/** Expense logging and catalogue recommendations. */
final class ChatPane extends JPanel {
  private final Desk desk;
  private final ChatActions actions;
  private final Page transcript = new Page();
  private final JScrollPane scroller;
  private final JTextArea input = new JTextArea(3, 40);
  private final Wrap status = new Wrap("", 13, Font.PLAIN, MUTED);
  private final Btn send, manual, cancel;
  private ChatInterpreter.Split pending;
  private ChatActions.FollowUp followUp;
  private ChatActions.Exchange lastExchange;
  private SwingWorker<ChatActions.Result, Void> worker;
  private Btn retry;
  private JComponent busyBubble;
  private long generation;

  ChatPane(Desk desk) {
    this.desk = desk;
    actions = new ChatActions(desk.interpreter);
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
    input.getAccessibleContext().setAccessibleName("Chat message");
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

    send = primary("Send", this::send);
    send.setName("chat.send");
    manual = secondary("Enter manually", () -> manual(null));
    manual.setName("chat.manual");
    cancel = secondary("Cancel request", this::cancel);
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
            desk.interpreter.rehearsal()
                ? "Describe an expense to review it in the scripted demo."
                : "Ask a question, summarize your spending, or find a meal, drink or cafe on campus."));
    c.gap(10);
    String[] examples = desk.interpreter.rehearsal() ? new String[] {
      "I spent RM 8.50 on lunch at the canteen.",
      "Lunch and bus fare came to RM 12.",
      "I paid RM 300 for rent.",
      "I paid RM 28 for a bus pass."
    } : new String[] {
      "Log RM12 for lunch", "Summarize my expenses", "Suggest cafes in KK12 under RM10"
    };
    Btn[] prompts = new Btn[examples.length];
    for (int i = 0; i < examples.length; i++) {
      final String example = examples[i];
      prompts[i] =
          secondary(
              example,
              () -> {
                if (send.isEnabled() && pending == null && followUp == null) {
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

  private void addSaved(Expense e, Review automatic) {
    Col c = bubble("Saved to the month ledger", ACCENT);
    c.setName("chat.saved");
    c.put(body(e.id + " | " + e.description + " | " + rm(e.amount)));
    c.put(note(pretty(e.category.name()) + " | " + date(e.date)));
    c.gap(4);
    var open = link(
        "Open " + e.id + " in the ledger",
        () -> {
          desk.ledgerFilter = e.category;
          desk.ledgerSelected = e.id;
          desk.showPage(Desk.LEDGER);
        });
    c.put(open);
    if (automatic != null) {
      Btn undo = secondary("Undo", null);
      undo.setName("chat.undo");
      undo.addActionListener(event -> desk.save(desk, () -> desk.service.undoChat(automatic),
          new Desk.Outcome() {
            public void busy(boolean on) { undo.setEnabled(!on); }
            public void saved() {
              undo.setEnabled(false);
              open.setEnabled(false);
              desk.refreshAfterChatWrite();
              addAssistant("Undid " + e.id + ". The ledger and budget have been updated.");
            }
            public void invalid(ValidationException ex) {
              undo.setEnabled(false);
              addError(ex.getMessage());
            }
            public void failed(String message) { addError(message); }
          }));
      c.put(undo);
    }
    post(c);
  }

  private void addBudgetSummary(ChatActions.BudgetSummary summary) {
    var budget = summary.budget();
    Col c = bubble("Current budget", ACCENT);
    c.put(body(budget.deficit() > 0
        ? rm(budget.deficit()) + " over budget"
        : rm(budget.available()) + " available after expenses and commitments"));
    if (budget.remaining() > 0)
      c.put(note(rm(budget.cap()) + " per lunch across " + budget.remaining() + " remaining planned lunches"));
    post(c);
  }

  private void addExpenseSummary(ChatActions.ExpenseSummary summary) {
    var budget = summary.budget();
    String month = summary.month().getMonth().getDisplayName(
        java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " " + summary.month().getYear();
    Col c = bubble(month + " expense summary", ACCENT);
    c.setName("chat.expenseSummary");
    if (budget.actual() == 0) {
      c.put(body("No expenses have been recorded this month."));
    } else {
      c.put(body("Total spent " + rm(budget.actual())));
      c.gap(4);
      for (Category category : Category.values())
        c.put(note(pretty(category.name()) + "  " + rm(budget.total(category))));
    }
    post(c);
  }

  private void addMeals(ChatActions.Meals meals) {
    Col c = bubble("Ondewei recommendations", ACCENT);
    c.setName("chat.meals");
    if (meals.area() != null) c.put(note(meals.area()));
    if (meals.ceiling() != null)
      c.put(note((meals.savedCap() ? "Saved lunch cap: " : "Budget: ") + rm(meals.ceiling())));
    for (var dish : meals.dishes())
      c.put(body(dish.item().name() + " | " + rm(dish.item().priceSen()) + " | " + dish.outlet().name()
          + (meals.area() == null ? " (" + dish.outlet().location() + ")" : "")));
    c.put(note("Ondewei menu listings. Check availability and dietary details with the outlet."));
    post(c);
  }

  // ---------------------------------------------------------------- state

  private void idle() {
    input.setEnabled(true);
    send.setEnabled(true);
    manual.setEnabled(true);
    cancel.setEnabled(pending != null || followUp != null || retry != null);
    status.setText(
        pending == null && followUp == null
            ? "Enter sends. Shift+Enter adds a line."
            : "Answer the question above to continue.");
  }

  void reset() {
    generation++;
    if (worker != null) worker.cancel(true);
    worker = null;
    pending = null;
    followUp = null;
    lastExchange = null;
    clearRetry();
    idle();
  }

  private void cancel() {
    boolean wasBusy = worker != null;
    reset();
    removeBusy();
    if (wasBusy)
      addAssistant("Request cancelled.");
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
    if (!send.isEnabled()) return;
    String message = input.getText().strip();
    if (message.isEmpty()) {
      status.setText("Enter a message or choose Enter manually.");
      status.setForeground(BAD);
      input.requestFocusInWindow();
      return;
    }
    addUser(message);
    input.setText("");
    request(message);
  }

  private void clearRetry() {
    if (retry != null) retry.setEnabled(false);
    retry = null;
  }

  private void request(String message) {
    clearRetry();
    status.setForeground(MUTED);
    var split = pending;
    var context = followUp;
    var previous = lastExchange;
    var day = desk.service.today();
    var plan = desk.service.data().plan;
    var budget = desk.service.budget();
    final long requestGeneration = generation;
    input.setEnabled(false);
    send.setEnabled(false);
    manual.setEnabled(false);
    cancel.setEnabled(true);
    status.setText("Reading your message.");
    Col busy = bubble("Lunch Ledger", ACCENT);
    busy.setName("chat.busy");
    busy.put(note("Reading your message."));
    busyBubble = busy;
    post(busy);
    worker =
        new SwingWorker<>() {
          @Override
          protected ChatActions.Result doInBackground() throws Exception {
            return actions.answer(message, day, plan, budget, context, split, previous);
          }

          @Override
          protected void done() {
            if (worker != this || generation != requestGeneration || isCancelled()
                || !desk.isDisplayable()) return;
            worker = null;
            removeBusy();
            try {
              handleReply(get(), message, split);
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
              reset();
            } catch (CancellationException ex) {
              reset();
            } catch (ExecutionException ex) {
              requestFailed(message, ex.getCause());
            }
          }
        };
    worker.execute();
  }

  private void requestFailed(String message, Throwable cause) {
    Col c = bubble("AI request failed", BAD);
    c.setName("chat.error");
    String detail = cause instanceof ChatInterpreter.RequestFailure failure
        ? failure.getMessage() : "The AI service could not complete this request.";
    c.put(body(detail + " You can retry or enter the expense manually."));
    retry = secondary("Retry", null);
    Btn button = retry;
    button.setName("chat.retry");
    button.addActionListener(event -> {
      if (retry == button && send.isEnabled()) request(message);
    });
    c.put(button);
    post(c);
    idle();
    input.requestFocusInWindow();
  }

  private void handleReply(ChatActions.Result reply, String message, ChatInterpreter.Split split) {
    if (reply instanceof ChatActions.Question question) {
      followUp = new ChatActions.FollowUp(
          followUp == null ? message : followUp.messages() + "\n" + message, question.text());
      addAssistant(question.text());
    } else {
      followUp = null;
    }
    switch (reply) {
      case ChatActions.Question ignored -> { }
      case ChatActions.Message info -> addAssistant(info.text());
      case ChatActions.Conversation chat -> {
        addAssistant(chat.text());
        lastExchange = new ChatActions.Exchange(message, chat.text());
      }
      case ChatActions.Meals meals -> {
        addMeals(meals);
        lastExchange = new ChatActions.Exchange(message, "Showed matching Ondewei listings.", meals);
      }
      case ChatActions.ExpenseSummary summary -> addExpenseSummary(summary);
      case ChatActions.BudgetSummary summary -> addBudgetSummary(summary);
      case ChatActions.Purchase purchase -> {
        if (purchase.autoSave()) {
          saveExpense(purchase.draft());
          return;
        }
        review(new Draft[] {purchase.draft()}, false, null);
      }
      case ChatActions.Rehearsal demo -> {
        var result = demo.reply();
        if (result.split() == null) review(result.drafts(), split != null, null);
        else {
          pending = result.split();
          addQuestion(pending);
        }
      }
    }
    idle();
    input.requestFocusInWindow();
  }

  private void saveExpense(Draft draft) {
    Review token = desk.service.review(null);
    Expense[] result = new Expense[1];
    long requestGeneration = generation;
    desk.save(desk, () -> result[0] = desk.service.confirmChat(
        token, draft.amount(), draft.date(), draft.category(), draft.description()),
        new Desk.Outcome() {
          public void busy(boolean on) {
            if (generation != requestGeneration) return;
            if (!on) idle();
            else {
              cancel.setEnabled(false);
              status.setText("Saving expense.");
            }
          }
          public void saved() {
            if (generation != requestGeneration) return;
            desk.refreshAfterChatWrite();
            addSaved(result[0], token);
            input.requestFocusInWindow();
          }
          public void invalid(ValidationException ex) {
            if (generation == requestGeneration) addError(ex.getMessage());
          }
          public void failed(String message) {
            if (generation == requestGeneration) addError(message);
          }
        });
  }

  private void manual(String notice) {
    clearRetry();
    followUp = null;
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
      addSaved(dialog.result(), null);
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
