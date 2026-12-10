package campus.ui;

import static campus.ui.Style.*;

import campus.model.Plan;
import campus.model.Profile;
import campus.model.ValidationException;
import java.awt.*;
import javax.swing.*;
import javax.swing.border.*;

/**
 * First-run flow on a two-column hero: pitch and live preview on the left, three steps in a card
 * on the right. There are no accounts: this sets up the one student who uses this computer.
 */
final class OnboardingPane extends JPanel {
  private enum Step {
    PROFILE,
    COMMITMENTS,
    MEALS
  }

  private static final String[] STEP_NAMES = {"Student profile", "Commitments", "Meals and dates"};
  private final Desk desk;
  private final PlanForm form;
  private final boolean editing;
  private final Btn cancel;
  private boolean saving;
  private final Step[] steps = Step.values();
  private final Page page = new Page();
  private final JLabel stepLabel = label("", 13, Font.BOLD, MUTED);
  private final Btn next = primary("Continue →", this::next);
  private final Btn back = secondary("Back", this::back);
  private int at;
  private Profile who;

  // profile step
  private final Input name = new Input(""), age = new Input(""), campus = new Input("");
  private final Field nameF = new Field("Display name", name),
      ageF = new Field("Age (optional)", age),
      campusF = new Field("Campus / residential college (optional)", campus);
  private final Wrap summary = new Wrap("", 14, Font.PLAIN, INK);
  private final Card summaryCard = new Card(Theme.SUBTLE, RULE, 16, 18);
  private final Col previewBody = new Col();
  private final Banner planBanner;

  OnboardingPane(Desk desk) {
    this(desk, false);
  }

  OnboardingPane(Desk desk, boolean editing) {
    this.desk = desk;
    this.editing = editing;
    this.form = new PlanForm(desk, false);
    cancel = secondary("Cancel", desk::closeProfile);
    cancel.setName("profile.cancel");
    if (editing) {
      Profile saved = desk.profile();
      name.setText(saved.name());
      age.setText(saved.age());
      campus.setText(saved.campus());
      form.fillSaved(desk.service.data());
    }
    this.planBanner = form.banner();
    setOpaque(false);
    setLayout(new BorderLayout());
    page.setBorder(new EmptyBorder(28, 32, 24, 32));
    add(scroll(page));
    JPanel bar = new JPanel(new BorderLayout(12, 0)) {
      @Override
      public Insets getInsets() {
        int w = getWidth();
        int side = w < PHONE ? 16 : w < TABLET ? 24 : 32;
        if (w > 1240 + 2 * side) side = (w - 1240) / 2;
        return new Insets(12, side, 14, side);
      }
    };
    bar.setOpaque(true);
    bar.setBackground(CARD);
    bar.setBorder(new MatteBorder(1, 0, 0, 0, RULE));
    JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    left.setOpaque(false);
    if (editing) {
      left.add(cancel);
      left.add(Box.createHorizontalStrut(8));
    }
    left.add(back);
    JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
    right.setOpaque(false);
    right.add(next);
    bar.add(left, BorderLayout.WEST);
    bar.add(right, BorderLayout.EAST);
    add(bar, BorderLayout.SOUTH);
    back.setName("onb.back");
    next.setName("onb.next");
    stepLabel.setName("onb.step");
    wireProfileStep();
    form.onChange(
        () -> {
          refreshSummary();
          refreshPreview();
        });
    render();
  }

  private Step step() {
    return steps[at];
  }

  // ---------------------------------------------------------------- frame

  private void render() {
    page.removeAll();
    if (editing) {
      renderEditor();
      return;
    }
    Grid two = adaptiveGrid(2, 400, 32);
    two.add(hero());
    two.add(stepCard());
    page.put(two);
    back.setVisible(at > 0);
    next.setText(step() == Step.MEALS ? "Save and start  →" : "Continue  →");
    refreshPreview();
    invalidateTree(this);
    revalidate();
    repaint();
    desk.getRootPane().setDefaultButton(next);
  }

  /** Profile editing: every section on one page with a single Save. */
  private void renderEditor() {
    page.put(
        Kit.pageHead(
            "Change anything below, then save once",
            "Profile and plan"));
    page.gap(18);
    page.put(planBanner);
    page.gap(planBanner.isVisible() ? 12 : 0);
    Grid two = adaptiveGrid(2, 400, 16);
    Col left = new Col();
    Col who = card();
    who.setName("profile.details");
    who.put(title("Your details"));
    who.gap(14);
    who.put(nameF);
    who.gap(12);
    Grid small = adaptiveGrid(2, 160, 12);
    small.add(ageF);
    small.add(campusF);
    who.put(small);
    left.put(who);
    left.gap(16);
    Col money = card();
    money.put(form.commitmentsContent());
    left.put(money);
    two.add(left);
    Col right = new Col();
    Col prefs = card();
    prefs.put(form.preferencesContent());
    right.put(prefs);
    right.gap(16);
    Col cal = card();
    cal.put(form.calendarContent());
    right.put(cal);
    two.add(right);
    page.put(two);
    back.setVisible(false);
    stepLabel.setVisible(false);
    next.setText("Save changes");
    invalidateTree(this);
    revalidate();
    repaint();
    desk.getRootPane().setDefaultButton(next);
  }

  private JComponent hero() {
    Col c = new Col();
    c.setBorder(new EmptyBorder(8, 0, 0, 0));
    c.put(pill("Student meal planner", Tone.INFO));
    c.gap(16);
    c.put(new Wrap("Plan your meals.\nStretch your allowance.", 36, MEDIUM, INK));
    c.gap(12);
    c.put(
        new Wrap(
            "Set up your month in three short steps. Lunch Ledger turns what is left after rent and"
                + " transport into a spending cap for every campus lunch, then shows where you can"
                + " eat within it.",
            15,
            Font.PLAIN,
            MUTED));
    c.gap(22);
    Col preview = card();
    preview.setName("onb.preview");
    preview.put(caption("How it works"));
    preview.gap(10);
    preview.put(previewBody);
    c.put(preview);
    return c;
  }

  private void refreshPreview() {
    if (editing) return;
    previewBody.removeAll();
    PlanForm.Preview p = form.preview();
    long allowance = 36000, rent = 30000, commute = 2800, food = 3200, cap = 800;
    int lunches = 4;
    boolean mine = p != null && p.plan().slotCount > 0 && p.budget().shortfall() == 0;
    if (mine) {
      allowance = p.plan().allowance;
      rent = p.plan().rent;
      commute = p.plan().commute;
      food = p.budget().target();
      cap = p.budget().cap();
      lunches = p.budget().remaining();
    }
    previewBody.put(
        new Dialogs.Rows()
            .add("Monthly allowance", rm(allowance))
            .add("Rent", "− " + rm(rent))
            .add("Commute", "− " + rm(commute))
            .add("Left for food", rm(food), true, INK));
    previewBody.gap(12);
    previewBody.put(label(rm(cap) + " per lunch", 26, Font.BOLD, Theme.OK_FG));
    previewBody.gap(2);
    previewBody.put(
        note(
            mine
                ? "Your plan: " + rm(food) + " across " + lunches + " lunch" + (lunches == 1 ? "" : "es") + "."
                : "Example: " + rm(food) + " across " + lunches + " lunches. Enter your own numbers to see yours."));
    invalidateTree(previewBody);
    previewBody.revalidate();
  }

  private JComponent stepCard() {
    Col c = card();
    c.setName("onb.card");
    JPanel pills = new JPanel(new WrapLayout(FlowLayout.LEFT, 6, 6));
    pills.setOpaque(false);
    pills.setBorder(new EmptyBorder(-3, -6, -3, 0));
    for (int i = 0; i < steps.length; i++) {
      Tone tone = i == at ? Tone.DARK : i < at ? Tone.OK : Tone.NEUTRAL;
      Pill pill = pill((i + 1) + "  " + STEP_NAMES[i], tone);
      pill.setName("onb.pill." + steps[i].name());
      pills.add(pill);
    }
    pills.setAlignmentX(Component.LEFT_ALIGNMENT);
    c.put(pills);
    c.gap(8);
    stepLabel.setText("Step " + (at + 1) + " of " + steps.length);
    c.put(stepLabel);
    c.gap(16);
    switch (step()) {
      case PROFILE -> profileStep(c);
      case COMMITMENTS -> commitmentsStep(c);
      default -> mealsStep(c);
    }
    return c;
  }

  private void back() {
    if (at > 0) {
      at--;
      render();
    }
  }

  private void next() {
    if (saving) return;
    if (editing) {
      if (checkProfile()) saveProfile();
      return;
    }
    switch (step()) {
      case PROFILE -> {
        if (checkProfile()) {
          at++;
          render();
        }
      }
      case COMMITMENTS -> {
        if (form.checkCommitments(true)) {
          at++;
          render();
        }
      }
      default -> {
        PlanPane.save(desk, form, next);
      }
    }
  }

  private void saveProfile() {
    Plan plan = form.collect(true);
    if (plan == null) {
      if (planBanner.isVisible()) render();
      return;
    }
    Profile profile = who;
    desk.save(this, () -> desk.service.updateProfile(plan, profile), new Desk.Outcome() {
      public void busy(boolean on) {
        saving = on;
        next.setEnabled(!on);
        back.setEnabled(!on);
        cancel.setEnabled(!on);
      }

      public void saved() {
        desk.setProfile(profile);
        desk.closeProfile();
        Toast.show(desk, "Profile and plan saved", "Your budget has been updated for the lunches still to come.");
      }

      public void invalid(ValidationException ex) {
        form.showInvalid(ex);
      }

      public void failed(String message) {
        planBanner.show(message);
        render();
      }
    });
  }

  // ---------------------------------------------------------------- step: profile

  private void wireProfileStep() {
    name.setName("onb.name");
    age.setName("onb.age");
    campus.setName("onb.campus");
    for (Input in : new Input[] {name, age, campus})
      in.getDocument()
          .addDocumentListener(
              new javax.swing.event.DocumentListener() {
                void edited() {
                  nameF.clear();
                  ageF.clear();
                  campusF.clear();
                }

                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                  edited();
                }

                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                  edited();
                }

                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                  edited();
                }
              });
  }

  private void profileStep(Col c) {
    c.put(label("Who is planning?", 22, Font.BOLD, INK));
    c.gap(4);
    c.put(note("Just a name to personalise the app. No account or sign-in is needed."));
    c.gap(18);
    c.put(nameF);
    c.gap(12);
    c.put(ageF);
    c.gap(12);
    c.put(campusF);
    if (editing) return;
    c.gap(16);
    Btn demo = link("Try it with a demo student (Aina)", this::useDemoProfile);
    demo.setName("onb.demo");
    c.put(buttons(demo));
  }

  /** Format checks only. The name is required, age is a whole number if given. */
  private boolean checkProfile() {
    nameF.clear();
    ageF.clear();
    campusF.clear();
    Profile entered = new Profile(name.getText().strip(), age.getText().strip(), campus.getText().strip());
    String nameError = entered.invalidName();
    String ageError = entered.invalidAge();
    String campusError = entered.invalidCampus();
    if (nameError != null) nameF.fail(nameError);
    if (ageError != null) ageF.fail(ageError);
    if (campusError != null) campusF.fail(campusError);
    if (nameError != null || ageError != null || campusError != null) return false;
    who = entered;
    if (!editing) desk.setProfile(who);
    return true;
  }

  private void useDemoProfile() {
    name.setText("Aina");
    age.setText("");
    campus.setText("Universiti Malaya");
    form.fillDemo();
    if (checkProfile()) {
      at = 1;
      render();
    }
  }

  // ---------------------------------------------------------------- step: commitments

  private void commitmentsStep(Col c) {
    c.put(planBanner);
    if (planBanner.isVisible()) c.gap(10);
    c.put(form.commitmentsContent());
    if (editing) return;
    c.gap(12);
    Btn b = link("Prefer one page? Use the full plan form", desk::showMainWithPlanForm);
    b.setName("onb.fullform");
    c.put(buttons(b));
  }

  // ---------------------------------------------------------------- step: meals and dates

  private void mealsStep(Col c) {
    c.put(planBanner);
    if (planBanner.isVisible()) c.gap(10);
    summaryCard.removeAll();
    summaryCard.put(title("Your setup"));
    summaryCard.gap(8);
    summaryCard.put(summary);
    summaryCard.gap(10);
    if (!editing) summaryCard.put(pill("Saving locks this month's food budget", Tone.INFO));
    summaryCard.setName("onb.summary");
    c.put(summaryCard);
    c.gap(20);
    c.put(form.preferencesContent());
    c.gap(20);
    c.put(form.calendarContent());
    refreshSummary();
  }

  private void refreshSummary() {
    if (step() != Step.MEALS) return;
    StringBuilder s = new StringBuilder();
    if (who != null) {
      s.append("Name:  ").append(who.name()).append('\n');
      if (!who.campus().isBlank()) s.append("Campus:  ").append(who.campus()).append('\n');
    }
    PlanForm.Preview p = form.preview();
    s.append("Food budget:  ").append(p == null ? "complete the commitments step first" : p.line()).append('\n');
    if (p != null) s.append("Lunches:  ").append(p.detail()).append('\n');
    s.append("Preferences:  ").append(form.preferenceText());
    summary.setText(s.toString());
    invalidateTree(summaryCard);
    summaryCard.revalidate();
  }
}
