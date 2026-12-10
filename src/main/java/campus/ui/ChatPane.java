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
  private final JTextArea input =
      new JTextArea(2, 40) {
        @Override
        protected void paintComponent(Graphics g) {
          super.paintComponent(g);
          if (getText().isEmpty()) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(Theme.DISABLED);
            g2.setFont(getFont());
            Insets in = getInsets();
            g2.drawString(
                desk.interpreter.rehearsal()
                    ? "Describe a purchase, e.g. I spent RM 8.50 on lunch"
                    : "Describe a purchase or ask a question",
                in.left,
                in.top + g2.getFontMetrics().getAscent());
            g2.dispose();
          }
        }
      };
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
    transcript.setBorder(new EmptyBorder(18, 20, 12, 20));
    transcript.startAtTop = false;
    transcript.setBackground(CARD);
    scroller = scroll(transcript);
    // Follow the newest message while the transcript grows, unless the student has scrolled up to read.
    transcript.addComponentListener(
        new java.awt.event.ComponentAdapter() {
          @Override
          public void componentResized(java.awt.event.ComponentEvent e) {
            if (followBottom) SwingUtilities.invokeLater(ChatPane.this::toBottom);
          }
        });
    scroller.getVerticalScrollBar().addAdjustmentListener(e -> {
      if (e.getValueIsAdjusting()) {
        JScrollBar bar = scroller.getVerticalScrollBar();
        followBottom = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 24;
      }
    });
    scroller.getViewport().setBackground(CARD);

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
    send.setToolTipText("Send (Enter)");
    send.setName("chat.send");
    manual = secondary("Enter manually", () -> manual(null));
    manual.setName("chat.manual");
    cancel = secondary("Cancel request", this::cancel);
    cancel.setName("chat.cancel");

    Col composer = new Col();
    composer.setOpaque(false);
    composer.setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, RULE), new EmptyBorder(12, 16, 12, 16)));
    JPanel line = new JPanel(new BorderLayout(8, 0));
    line.setOpaque(false);
    line.add(wrapInput(), BorderLayout.CENTER);
    JPanel sendBox = new JPanel(new BorderLayout());
    sendBox.setOpaque(false);
    sendBox.add(send, BorderLayout.SOUTH);
    line.add(sendBox, BorderLayout.EAST);
    line.setAlignmentX(Component.LEFT_ALIGNMENT);
    line.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
    composer.put(line);
    composer.gap(4);
    JPanel foot = new JPanel(new BorderLayout(12, 0));
    foot.setOpaque(false);
    foot.add(buttons(manual, cancel), BorderLayout.CENTER);
    foot.add(status, BorderLayout.SOUTH);
    foot.setAlignmentX(Component.LEFT_ALIGNMENT);
    foot.setMaximumSize(new Dimension(Integer.MAX_VALUE, foot.getPreferredSize().height));
    composer.put(foot);

    // The conversation and the message box share one rounded card, under the page header.
    JPanel panel =
        new JPanel(new BorderLayout()) {
          @Override
          protected void paintComponent(Graphics gr) {
            Graphics2D g = (Graphics2D) gr.create();
            smooth(g);
            g.setColor(CARD);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 20, 20);
            g.setColor(RULE);
            g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 20, 20);
            g.dispose();
          }
        };
    panel.setOpaque(false);
    panel.setBorder(new EmptyBorder(4, 2, 2, 2));
    panel.setName("chat.panel");
    panel.add(scroller, BorderLayout.CENTER);
    panel.add(composer, BorderLayout.SOUTH);
    Pill mode = pill(desk.interpreter.rehearsal() ? "Demo mode" : desk.interpreter.mode(), desk.interpreter.rehearsal() ? Tone.WARN : Tone.OK);
    mode.setName("chat.mode");
    mode.setToolTipText(
        desk.interpreter.rehearsal()
            ? "Demo mode: replies are scripted, no AI service is used."
            : "Messages are read by the ILMUCode assistant. Enter manually always works.");
    JPanel frame =
        new JPanel(new BorderLayout(0, 16)) {
          @Override
          public Insets getInsets() {
            int w = getWidth();
            int side = w < PHONE ? 12 : w < TABLET ? 24 : 32;
            if (w > 920 + 2 * side) side = (w - 920) / 2;
            return new Insets(w < PHONE ? 8 : 4, side, w < PHONE ? 12 : 24, side);
          }
        };
    frame.setOpaque(false);
    frame.add(Kit.pageHead("Log spending in plain words or ask about your budget", "AI assistant", mode), BorderLayout.NORTH);
    frame.add(panel, BorderLayout.CENTER);
    add(frame);
    welcome();
    reset();
  }

  private static Border inputBorder(boolean focus) {
    float t = focus ? 1.5f : 1f;
    return new RoundBorder(focus ? Theme.PRIMARY : Theme.OUTLINE, 12, t, new Insets(10, 13, 10, 13));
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
    boolean bad = accent == BAD, mine = accent == MUTED && who.equals("You");
    Col c =
        new Card(
            bad ? Theme.BAD_BG : mine ? Theme.ICE : Theme.SUBTLE,
            bad ? Theme.BAD_LINE : mine ? Theme.ICE_LINE : Theme.SUBTLE,
            12,
            16);
    c.putClientProperty("mine", mine);
    JLabel name = label(who, 12, Font.BOLD, bad ? BAD : mine ? Theme.ICE_TEXT : MUTED);
    if (!mine) {
      name.setIcon(Icons.icon(bad ? Icons.ALERT : Icons.SPARK, 14, bad ? BAD : Theme.PRIMARY));
      name.setIconTextGap(6);
    }
    c.put(name);
    c.gap(4);
    return c;
  }

  /** Places a bubble: the student's on the right, the assistant's on the left, never full width. */
  private static final class BubbleRow extends JPanel {
    private final JComponent bubble;
    private final boolean mine;

    BubbleRow(JComponent bubble, boolean mine) {
      super(null);
      this.bubble = bubble;
      this.mine = mine;
      setOpaque(false);
      add(bubble);
      setAlignmentX(Component.LEFT_ALIGNMENT);
    }

    private int bubbleWidth(int w) {
      int max = Math.min(w, Math.max(260, (int) (w * (mine ? 0.78 : 0.9))));
      if (!mine) return max;
      int natural = 0;
      for (Component k : bubble.getComponents())
        if (k instanceof JTextArea t) {
          FontMetrics fm = t.getFontMetrics(t.getFont());
          for (String line : t.getText().split("\n")) natural = Math.max(natural, fm.stringWidth(line));
        } else if (k instanceof JLabel l) natural = Math.max(natural, l.getPreferredSize().width);
      Insets in = bubble.getInsets();
      return Math.min(max, Math.max(120, natural + in.left + in.right + 8));
    }

    @Override
    public Dimension getPreferredSize() {
      int w = getWidth() > 0 ? getWidth() : getParent() != null ? getParent().getWidth() - getParent().getInsets().left - getParent().getInsets().right : 600;
      return new Dimension(w, measure(bubbleWidth(Math.max(200, w))));
    }

    /** Height of the bubble at width {@code bw}; laid out twice so wrapping rows know their width. */
    private int measure(int bw) {
      int h = 10;
      for (int pass = 0; pass < 2; pass++) {
        bubble.setSize(bw, h);
        invalidateTree(bubble);
        bubble.validate();
        h = bubble.getPreferredSize().height;
      }
      return h;
    }

    @Override
    public Dimension getMaximumSize() {
      return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    public void doLayout() {
      int w = getWidth(), bw = bubbleWidth(w);
      int h = measure(bw);
      bubble.setBounds(mine ? w - bw : 0, 0, bw, h);
    }
  }

  private void post(JComponent c) {
    transcript.put(new BubbleRow(c, Boolean.TRUE.equals(c.getClientProperty("mine"))));
    transcript.gap(12);
    invalidateTree(transcript);
    transcript.revalidate();
    followBottom = true;
    SwingUtilities.invokeLater(this::toBottom);
  }

  private boolean followBottom = true;

  private void toBottom() {
    JScrollBar bar = scroller.getVerticalScrollBar();
    bar.setValue(bar.getMaximum() - bar.getVisibleAmount());
  }

  /** Example messages that work in the current mode. */
  static String[] examples(boolean rehearsal) {
    return rehearsal
        ? new String[] {
          "I spent RM 8.50 on lunch at the canteen.",
          "Lunch and bus fare came to RM 12.",
          "I paid RM 300 for rent.",
          "I paid RM 28 for a bus pass."
        }
        : new String[] {"Log RM12 for lunch", "Summarize my expenses", "Suggest cafes in KK12 under RM10"};
  }

  /** Sends a message typed elsewhere, such as on the dashboard. If a question is open, it waits in the box. */
  void ask(String text) {
    input.setText(text);
    if (send.isEnabled() && pending == null && followUp == null) send();
    else input.requestFocusInWindow();
  }

  private void welcome() {
    Col c = bubble("Lunch Ledger", ACCENT);
    c.put(
        body(
            desk.interpreter.rehearsal()
                ? "Describe an expense to review it in the scripted demo."
                : "Ask a question, summarize your spending, or find a meal, drink or cafe on campus."));
    c.gap(10);
    String[] examples = examples(desk.interpreter.rehearsal());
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
            ? "Enter to send · Shift+Enter for a new line"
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
    Container row = busyBubble.getParent();
    transcript.remove(row instanceof BubbleRow ? row : busyBubble);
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
    busy.put(note("Thinking…"));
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

  private static final class SplitDialog {
    private final ChatInterpreter.Split split;
    private final Input first = new Input(""), second = new Input("");
    private final Field firstF, secondF;
    private final Banner problem = new Banner(true);
    private Draft[] result;
    private final String day;
    private final Sheet sheet;
    private final Desk desk;

    SplitDialog(Desk desk, ChatInterpreter.Split split, String notice) {
      this.desk = desk;
      this.split = split;
      this.day = desk.service.today().toString();
      sheet = new Sheet("Split " + rm(split.total()), split.question());
      sheet.setName("split");
      first.setName("split.first");
      second.setName("split.second");
      firstF = new Field(pretty(split.first().name()) + " (RM)", first);
      secondF = new Field(pretty(split.second().name()) + " (RM)", second);
      if (notice != null && !notice.isBlank()) {
        sheet.put(new Banner(true, notice));
        sheet.gap(12);
      }
      Grid g = adaptiveGrid(2, 180, 12);
      g.add(firstF);
      g.add(secondF);
      sheet.put(g);
      sheet.gap(6);
      sheet.put(note("The two amounts must add up to " + rm(split.total()) + "."));
      sheet.gap(10);
      sheet.put(problem);
      Btn ok = primary("Continue", this::accept);
      ok.setName("split.ok");
      Btn cancel = secondary("Cancel", sheet::close);
      sheet.actions(cancel, ok);
      sheet.focusFirst(first);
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
      sheet.close();
    }

    Draft[] open() {
      sheet.showModal(desk);
      return result;
    }
  }
}
