package campus.ui;

import static campus.ui.Style.*;

import campus.ai.*;
import campus.io.StorageException;
import campus.model.*;
import campus.service.*;
import java.awt.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

final class ChatPane extends JPanel {
  private final Desk desk;
  private final JTextArea input = new JTextArea(3, 40), status = note("");
  private final JLabel prompt = heading("Describe a purchase");
  private final JButton interpret, manual, cancel;
  private final AccountSession accountSession;
  private ChatInterpreter.Split pending;
  private AccountSession.ExpenseDraft sessionPending;
  private SwingWorker<Interpretation, Void> worker;
  private long generation;

  private record Interpretation(
      ChatInterpreter.Reply reply, AccountSession.ExpenseDraft accountDraft) {}

  ChatPane(Desk desk, AccountSession accountSession) {
    this.desk = desk;
    this.accountSession = accountSession;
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
    manual = button("Enter manually", false, () -> manual(null));
    cancel = button("Cancel draft", false, this::reset);
    Style.add(paper, row(interpret, manual, cancel));
    gap(paper, 9);
    status.setColumns(48);
    Style.add(paper, status);
    Style.add(this, paper);
    gap(this, 14);
    JPanel examples = card();
    Style.add(examples, heading("Example messages"));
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
    generation++;
    if (worker != null) worker.cancel(true);
    worker = null;
    pending = null;
    sessionPending = null;
    input.setText("");
    input.setEnabled(true);
    prompt.setText("Describe a purchase");
    status.setText("Review the date, category and amount before saving.");
    interpret.setEnabled(true);
    manual.setEnabled(true);
    cancel.setEnabled(false);
  }

  void endConversation() {
    reset();
  }

  private void sessionEnded() {
    reset();
    input.setEnabled(false);
    interpret.setEnabled(false);
    manual.setEnabled(false);
    cancel.setEnabled(false);
    status.setText("Your account session ended. Sign in again to continue.");
  }

  private void send() {
    String message = input.getText().strip();
    if (message.isEmpty()) {
      status.setText("Enter a purchase or choose Enter manually.");
      input.requestFocusInWindow();
      return;
    }
    ChatInterpreter.Split split = pending;
    AccountSession.ExpenseDraft accountSplit = sessionPending;
    AccountSession requestSession = accountSession;
    long requestGeneration = generation;
    if (requestSession != null && !requestSession.isActive()) {
      sessionEnded();
      return;
    }
    var day = desk.service.today();
    interpret.setEnabled(false);
    manual.setEnabled(false);
    cancel.setEnabled(true);
    input.setEnabled(false);
    status.setText("Reading expense details…");
    worker =
        new SwingWorker<>() {
          protected Interpretation doInBackground() throws Exception {
            if (requestSession != null) {
              AccountSession.ExpenseDraft draft =
                  requestSession.interpret(desk.interpreter, message, accountSplit);
              return new Interpretation(draft.reply(), draft);
            }
            return new Interpretation(desk.interpreter.interpret(message, day, split), null);
          }

          protected void done() {
            if (worker != this
                || generation != requestGeneration
                || isCancelled()
                || !desk.isDisplayable()) return;
            if (accountSession != requestSession) return;
            if (requestSession != null && !requestSession.isActive()) {
              sessionEnded();
              return;
            }
            worker = null;
            interpret.setEnabled(true);
            manual.setEnabled(true);
            input.setEnabled(true);
            try {
              var result = get();
              var reply = result.reply();
              if (reply.split() != null) {
                pending = reply.split();
                sessionPending = result.accountDraft();
                prompt.setText("Split this purchase");
                status.setText(pending.question() + "   Total " + Money.rm(pending.total()));
                input.setText("");
                input.requestFocusInWindow();
                return;
              }
              review(reply.drafts(), split != null || accountSplit != null, null,
                  result.accountDraft());
            } catch (InterruptedException ex) {
              Thread.currentThread().interrupt();
              reset();
            } catch (CancellationException ex) {
              reset();
            } catch (ExecutionException ex) {
              if (requestSession != null && !requestSession.isActive()) return;
              manual("Could not interpret the message. " + ex.getCause().getMessage());
            }
          }
        };
    worker.execute();
  }

  private void manual(String notice) {
    if (accountSession != null && !accountSession.isActive()) {
      sessionEnded();
      return;
    }
    ChatInterpreter.Split split = currentSplit();
    if (split != null) {
      manualSplit(notice);
      return;
    }
    Draft d = new Draft("", desk.service.today().toString(), "", null);
    review(new Draft[] {d}, false, notice, null);
  }

  private void manualSplit(String notice) {
    ChatInterpreter.Split split = currentSplit();
    if (split == null) return;
    JTextField first = input(""), second = input("");
    JPanel fields = column();
    if (notice != null) {
      JTextArea text = note(notice);
      text.setColumns(36);
      Style.add(fields, text);
      gap(fields, 8);
    }
    Style.add(fields, label("Total to allocate   " + Money.rm(split.total()), 16, INK));
    gap(fields, 8);
    Style.add(fields, field(pretty(split.first().name()) + " (RM)", first));
    gap(fields, 8);
    Style.add(fields, field(pretty(split.second().name()) + " (RM)", second));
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
                if (a <= 0 || b <= 0 || a + b != split.total())
                  throw new ValidationException(
                      "First",
                      "Both amounts must be positive and add up to "
                          + Money.rm(split.total())
                          + ".");
              },
              s -> s.equals("First") ? first : second);
      if (!valid) continue;
      if (accountSession != null && !accountSession.isActive()) {
        sessionEnded();
        return;
      }
      String day = desk.service.today().toString();
      review(
          new Draft[] {
            new Draft(first.getText(), day, "", split.first()),
            new Draft(second.getText(), day, "", split.second())
          },
          true,
          null,
          null);
      return;
    }
    status.setText(split.question() + "   Total " + Money.rm(split.total()));
  }

  private ChatInterpreter.Split currentSplit() {
    if (accountSession != null) {
      if (sessionPending == null) return null;
      try {
        return sessionPending.reply().split();
      } catch (IllegalStateException ex) {
        return null;
      }
    }
    return pending;
  }

  private void review(
      Draft[] drafts,
      boolean split,
      String notice,
      AccountSession.ExpenseDraft accountDraft) {
    int saved = 0;
    for (int i = 0; i < drafts.length; i++) {
      Draft d = drafts[i];
      Review token;
      try {
        if (accountSession != null && !accountSession.isActive()) {
          sessionEnded();
          return;
        }
        token = accountDraft != null
            ? accountSession.reviewDraft(accountDraft, i)
            : split
                ? desk.service.splitReview(Money.parse(d.amount(), "Amount"), d.category())
                : desk.service.review(null);
      } catch (ValidationException ex) {
        status.setText(ex.getMessage());
        return;
      } catch (StorageException | IllegalStateException ex) {
        status.setText("This account draft expired. Start a new message.");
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
