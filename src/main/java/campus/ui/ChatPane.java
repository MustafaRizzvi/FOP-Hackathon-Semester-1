package campus.ui;

import static campus.ui.Style.*;

import campus.ai.*;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

final class ChatPane extends JPanel {
  private final Desk desk;
  private final JTextArea input = new JTextArea(3, 40), status = note("");
  private final JLabel prompt = heading("AI Expense Assistant");
  private final JButton interpret, manual, cancel;
  private ChatInterpreter.Split pending;
  private SwingWorker<ChatInterpreter.Reply, Void> worker;

  ChatPane(Desk desk) {
    this.desk = desk;
    setOpaque(false);
    setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
    JPanel paper = card();
    Style.add(paper, prompt);
    gap(paper, 6);
    Style.add(paper, label(desk.interpreter.mode(), 13, MUTED));
    gap(paper, 14);
    input.setLineWrap(true);
    input.setWrapStyleWord(true);
    input.setFont(sans(16, Font.PLAIN));
    input.getAccessibleContext().setAccessibleName("Expense message");
    input.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(RULE), BorderFactory.createEmptyBorder(9, 9, 9, 9)));
    Style.add(paper, input);
    gap(paper, 8);
    interpret = button("Interpret message", true, this::send);
    manual =
        button(
            "Enter manually",
            false,
            () -> manual("Complete the review manually. No new AI request will be sent."));
    cancel = button("Cancel draft", false, this::reset);
    Style.add(paper, row(interpret, manual, cancel));
    gap(paper, 9);
    status.setColumns(48);
    status.getAccessibleContext().setAccessibleName("Expense chat status");
    Style.add(paper, status);
    Style.add(this, paper);
    gap(this, 14);
    JPanel examples = card();
    Style.add(examples, heading("Quick Start Examples"));
    gap(examples, 9);
    for (String example :
        new String[] {
          "I spent RM 8.50 on lunch at the canteen.",
          "Lunch and bus fare came to RM 12.",
          "I paid RM 300 for rent.",
          "I paid RM 28 for a bus pass."
        }) {
      JButton b =
          button(
              example,
              false,
              () -> {
                if (pending == null && worker == null) {
                  input.setText(example);
                  input.requestFocusInWindow();
                }
              });
      Style.add(examples, b);
      gap(examples, 4);
    }
    Style.add(this, examples);
    reset();
  }

  private void reset() {
    if (worker != null) worker.cancel(true);
    worker = null;
    pending = null;
    input.setText("");
    input.setEnabled(true);
    prompt.setText("AI Expense Assistant");
    status.setText(
        "Examples: 'I spent RM 8.50 on lunch at the canteen' or 'I paid RM 300 for rent'.");
    interpret.setEnabled(true);
    manual.setEnabled(true);
    cancel.setEnabled(false);
  }

  private void send() {
    String message = input.getText().strip();
    if (message.isEmpty()) {
      status.setText("Example: I spent RM 8.50 on lunch at the canteen.");
      input.requestFocusInWindow();
      return;
    }
    var split = pending;
    var day = desk.service.today();
    interpret.setEnabled(false);
    manual.setEnabled(false);
    cancel.setEnabled(true);
    input.setEnabled(false);
    status.setText("Analyzing purchase and preparing a review draft...");
    worker =
        new SwingWorker<>() {
          protected ChatInterpreter.Reply doInBackground() throws Exception {
            return desk.interpreter.interpret(message, day, split);
          }

          protected void done() {
            if (worker != this || isCancelled() || !desk.isDisplayable()) return;
            worker = null;
            interpret.setEnabled(true);
            manual.setEnabled(true);
            input.setEnabled(true);
            try {
              var reply = get();
              if (reply.split() != null) {
                pending = reply.split();
                prompt.setText("Split this purchase");
                status.setText(
                  "Please clarify: "
                    + pending.question()
                    + " Total "
                    + Money.rm(pending.total()));
                input.setText("");
                input.requestFocusInWindow();
                return;
              }
              review(reply.drafts(), split != null, null);
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
              reset();
            } catch (ExecutionException ex) {
              Throwable cause = ex.getCause();
              manual(
                  "AI could not interpret this message. "
                      + (cause == null || cause.getMessage() == null
                          ? "You can enter the details manually."
                          : cause.getMessage()));
            }
          }
        };
    worker.execute();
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
    JTextField first = input(""), second = input("");
    JPanel fields = column();
    if (notice != null) {
      JTextArea text = note(notice);
      text.setColumns(36);
      Style.add(fields, text);
      gap(fields, 8);
    }
    Style.add(fields, label("Total to allocate   " + Money.rm(pending.total()), 16, INK));
    gap(fields, 8);
    Style.add(fields, field(pretty(pending.first().name()) + " (RM)", first));
    gap(fields, 8);
    Style.add(fields, field(pretty(pending.second().name()) + " (RM)", second));
    while (JOptionPane.showConfirmDialog(
            this,
            fields,
            "Review split amounts",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE)
        == JOptionPane.OK_OPTION) {
      boolean valid =
          desk.attempt(
              this,
              () -> {
                long a = Money.parse(first.getText(), "First"),
                    b = Money.parse(second.getText(), "Second");
                if (a <= 0 || b <= 0 || a + b != pending.total())
                  throw new ValidationException(
                      "First",
                      "Both amounts must be positive and add up to "
                          + Money.rm(pending.total())
                          + ".");
              },
              s -> s.equals("First") ? first : second);
      if (!valid) continue;
      String day = desk.service.today().toString();
      review(
          new Draft[] {
            new Draft(first.getText(), day, "", pending.first()),
            new Draft(second.getText(), day, "", pending.second())
          },
          true,
          null);
      return;
    }
    status.setText(pending.question() + "   Total " + Money.rm(pending.total()));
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
        status.setText(ex.getMessage());
        return;
      }
      String title =
          split ? "Review expense " + (i + 1) + " of " + drafts.length : "Review expense";
      if (!new ReviewDialog(desk, d, null, token, title, notice).open()) break;
      saved++;
    }
    reset();
    status.setText(
        saved == 0
            ? "Draft discarded."
            : saved + " receipt" + (saved == 1 ? "" : "s") + " saved to the month ledger.");
  }
}
