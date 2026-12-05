package campus.service;

import campus.ai.ChatInterpreter;
import campus.io.*;
import campus.model.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.*;
import java.util.Arrays;
import java.util.Objects;
import java.util.Properties;

public final class AccountSession {
  public enum Step { NAME, AGE, ALLOWANCE, COMMITMENTS, TRAVEL, PREFERENCES, DATES, REVIEW }

  public record Defaults(long allowance, long rent, long commute, Plan.Mode mode, int minutes) {}

  public record Preferences(String categories, String tags) {}

  public record Profile(String name, int age, Defaults defaults, Preferences preferences) {}

  public record Statement(String accountId, Plan plan, Expense[] receipts) {
    public Statement {
      receipts = receipts.clone();
    }

    @Override
    public Expense[] receipts() {
      return receipts.clone();
    }
  }

  public static final class ExpenseDraft {
    private final LedgerService owner;
    private final ChatInterpreter.Reply reply;
    private final boolean split;

    private ExpenseDraft(LedgerService owner, ChatInterpreter.Reply reply, boolean split) {
      this.owner = owner;
      this.reply = reply;
      this.split = split;
    }

    public ChatInterpreter.Reply reply() {
      owner.requireActive();
      return new ChatInterpreter.Reply(reply.drafts().clone(), reply.split());
    }
  }

  private final String id;
  private final Clock clock;
  private final Store months;
  private final Path setupFile;
  private Properties answers;
  private Plan firstPlan;
  private LedgerService ledger;
  private YearMonth ledgerMonth;
  private boolean active = true;

  AccountSession(String id, Clock clock, Path directory) throws StorageException {
    this.id = id;
    this.clock = clock;
    setupFile = directory.resolve("setup.properties");
    months = new Store(directory.resolve("months"));
    try {
      answers = AccountFiles.read(setupFile);
      String first = answers.getProperty("firstPlanMonth");
      if (first != null) {
        MonthData saved = months.load(YearMonth.parse(first));
        if (saved != null) firstPlan = saved.plan;
      }
    } catch (StorageException | DateTimeException ex) {
      try {
        close();
      } catch (StorageException cleanup) {
        ex.addSuppressed(cleanup);
      }
      if (ex instanceof StorageException storage) throw storage;
      throw new StorageException("Cannot read setup from " + setupFile, ex);
    }
  }

  public String accountId() {
    return id;
  }

  public synchronized boolean isActive() {
    return active;
  }

  synchronized Accounts.Startup startup() throws StorageException {
    requireActive();
    if (firstPlan == null) return new Accounts.Startup(Accounts.Screen.ONBOARDING, nextStep(), false);
    return new Accounts.Startup(Accounts.Screen.DASHBOARD, null, ledger().data() == null);
  }

  public synchronized Step nextStep() {
    requireActive();
    if (firstPlan != null) return null;
    for (Step step : Step.values()) {
      if (step == Step.REVIEW) return step;
      String[] saved = answer(step);
      if (saved.length == 0 || step == Step.DATES && !datesCurrent(saved)) return step;
    }
    throw new IllegalStateException("Missing onboarding review step.");
  }

  /** Values are returned in the same order as the corresponding save method. Dates start with the month. */
  public synchronized String[] answer(Step step) {
    requireActive();
    String value = answers.getProperty(step.name());
    return value == null ? new String[0] : value.split("\t", -1);
  }

  public synchronized void saveName(String name) throws ValidationException, StorageException {
    requireSetup();
    String value = name == null ? "" : name.strip();
    if (value.isEmpty() || value.length() > 120 || value.chars().anyMatch(Character::isISOControl))
      throw new ValidationException("Name", "Enter a name of 1 to 120 characters.");
    save(Step.NAME, value);
  }

  public synchronized void saveAge(int age) throws ValidationException, StorageException {
    requireSetup();
    if (age < 1 || age > 130) throw new ValidationException("Age", "Enter an age from 1 to 130.");
    save(Step.AGE, Integer.toString(age));
  }

  public synchronized void saveAllowance(long allowance) throws ValidationException, StorageException {
    requireSetup();
    checkMoney(allowance, "Allowance");
    save(Step.ALLOWANCE, Long.toString(allowance));
  }

  public synchronized void saveCommitments(long rent) throws ValidationException, StorageException {
    requireSetup();
    checkMoney(rent, "Rent");
    save(Step.COMMITMENTS, Long.toString(rent));
  }

  public synchronized void saveTravel(Plan.Mode mode, long commute, int minutes)
      throws ValidationException, StorageException {
    requireSetup();
    checkTravel(mode, commute, minutes);
    save(Step.TRAVEL, mode.name(), Long.toString(commute), Integer.toString(minutes));
  }

  public synchronized void savePreferences(Preferences preferences)
      throws ValidationException, StorageException {
    requireSetup();
    checkPreferences(preferences);
    save(Step.PREFERENCES, preferences.categories(), preferences.tags());
  }

  public synchronized void saveDates(LocalDate... dates) throws ValidationException, StorageException {
    requireSetup();
    validateDates(dates);
    String[] values = new String[dates.length + 1];
    values[0] = currentMonth().toString();
    for (int i = 0; i < dates.length; i++) values[i + 1] = dates[i].toString();
    save(Step.DATES, values);
  }

  public synchronized Plan previewFirstPlan(boolean acknowledged) throws ValidationException {
    requireSetup();
    if (nextStep() != Step.REVIEW)
      throw new ValidationException("Setup", "Finish answering the setup questions.");
    String[] saved = answer(Step.DATES);
    LocalDate[] dates = new LocalDate[saved.length - 1];
    for (int i = 0; i < dates.length; i++) dates[i] = LocalDate.parse(saved[i + 1]);
    return buildPlan(dates, acknowledged);
  }

  public synchronized Plan confirmFirstPlan(boolean acknowledged)
      throws ValidationException, StorageException {
    requireActive();
    if (firstPlan != null) return firstPlan;
    Plan plan = previewFirstPlan(acknowledged);
    LedgerService target = currentLedger();
    if (target.data() != null)
      throw new ValidationException("Plan", "This month already has a locked plan.");
    // Once the month file exists, its atomic write is the commit record for onboarding.
    Properties next = copyAnswers();
    next.setProperty("firstPlanMonth", plan.month.toString());
    persist(next);
    target.savePlan(plan);
    firstPlan = plan;
    return firstPlan;
  }

  public synchronized Profile profile() {
    requireCompleted();
    return new Profile(answer(Step.NAME)[0], Integer.parseInt(answer(Step.AGE)[0]),
        defaults(), preferences());
  }

  public synchronized void updateDefaults(Defaults value) throws ValidationException, StorageException {
    requireCompleted();
    checkMoney(value.allowance(), "Allowance");
    checkMoney(value.rent(), "Rent");
    checkTravel(value.mode(), value.commute(), value.minutes());
    Properties next = copyAnswers();
    put(next, Step.ALLOWANCE, Long.toString(value.allowance()));
    put(next, Step.COMMITMENTS, Long.toString(value.rent()));
    put(next, Step.TRAVEL, value.mode().name(), Long.toString(value.commute()),
        Integer.toString(value.minutes()));
    persist(next);
  }

  public synchronized void updatePreferences(Preferences value)
      throws ValidationException, StorageException {
    requireCompleted();
    checkPreferences(value);
    save(Step.PREFERENCES, value.categories(), value.tags());
  }

  public synchronized Plan previewMonthlyPlan(LocalDate[] dates, boolean acknowledged)
      throws ValidationException {
    requireCompleted();
    return buildPlan(dates, acknowledged);
  }

  public synchronized void saveMonthlyPlan(LocalDate[] dates, boolean acknowledged)
      throws ValidationException, StorageException {
    ledger().savePlan(previewMonthlyPlan(dates, acknowledged));
  }

  public synchronized LedgerService ledger() throws StorageException {
    requireCompleted();
    return currentLedger();
  }

  public synchronized MealFinder.Result findMeals(LocalTime departure) throws StorageException {
    LedgerService current = ledger();
    MonthData data = current.data();
    if (data == null) throw new IllegalStateException("Set up the monthly plan first.");
    Preferences preferences = preferences();
    return MealFinder.find(data, BudgetService.calculate(data, current.today()), departure,
        preferences.categories(), preferences.tags());
  }

  public synchronized Statement statement(YearMonth month) throws StorageException {
    requireCompleted();
    MonthData saved = months.load(Objects.requireNonNull(month));
    if (saved == null) return null;
    Expense[] latest = new Expense[saved.revisionCount()];
    int count = 0;
    for (int i = 0; i < saved.revisionCount(); i++) {
      Expense row = saved.row(i);
      if (row == saved.latest(row.id)) latest[count++] = row;
    }
    return new Statement(id, saved.plan, Arrays.copyOf(latest, count));
  }

  public ExpenseDraft interpret(ChatInterpreter interpreter, String message, ExpenseDraft pending)
      throws Exception {
    LedgerService owner;
    LocalDate date;
    synchronized (this) {
      owner = ledger();
      if (owner.data() == null) throw new IllegalStateException("Set up the monthly plan first.");
      if (pending != null && (pending.owner != owner || pending.reply.split() == null))
        throw new ValidationException("Draft", "Start a new expense draft.");
      date = owner.today();
    }
    ChatInterpreter.Reply reply = interpreter.interpret(message, date,
        pending == null ? null : pending.reply.split());
    synchronized (this) {
      if (!active || ledger() != owner)
        throw new ValidationException("Draft", "This expense draft has expired.");
      return new ExpenseDraft(owner, reply, pending != null);
    }
  }

  public synchronized Review reviewDraft(ExpenseDraft draft, int index)
      throws ValidationException, StorageException {
    LedgerService owner = ledger();
    if (draft == null || draft.owner != owner || index < 0 || index >= draft.reply.drafts().length)
      throw new ValidationException("Draft", "Start a new expense draft.");
    var expense = draft.reply.drafts()[index];
    return draft.split ? owner.splitReview(Money.parse(expense.amount(), "Amount"), expense.category())
        : owner.review(null);
  }

  synchronized void close() throws StorageException {
    active = false;
    if (ledger != null) ledger.invalidate();
    ledger = null;
    answers = null;
    firstPlan = null;
    try {
      months.close();
    } catch (IOException ex) {
      throw new StorageException("Cannot close account " + id, ex);
    }
  }

  private LedgerService currentLedger() throws StorageException {
    YearMonth month = currentMonth();
    if (!month.equals(ledgerMonth)) {
      LedgerService candidate = new LedgerService(clock, months, month);
      if (ledger != null) ledger.invalidate();
      ledger = candidate;
      ledgerMonth = month;
    }
    return ledger;
  }

  private YearMonth currentMonth() {
    return YearMonth.now(clock);
  }

  private boolean datesCurrent(String[] saved) {
    if (!saved[0].equals(currentMonth().toString())) return false;
    LocalDate today = LocalDate.now(clock);
    for (int i = 1; i < saved.length; i++) if (LocalDate.parse(saved[i]).isBefore(today)) return false;
    return true;
  }

  private void validateDates(LocalDate[] dates) throws ValidationException {
    if (dates == null) throw new ValidationException("Dates", "Choose campus dates.");
    LocalDate today = LocalDate.now(clock);
    for (LocalDate date : dates)
      if (date == null || date.isBefore(today))
        throw new ValidationException("Dates", "Select dates from today onwards.");
    new Plan(currentMonth(), 0, 0, Plan.Mode.WALK, 0, 0, "ANY", "ANY", dates, dates.length, false);
  }

  private Plan buildPlan(LocalDate[] dates, boolean acknowledged) throws ValidationException {
    validateDates(dates);
    Defaults defaults = defaults();
    Preferences preferences = preferences();
    return new Plan(currentMonth(), defaults.allowance(), defaults.rent(), defaults.mode(),
        defaults.commute(), defaults.minutes(), preferences.categories(), preferences.tags(),
        dates, dates.length, acknowledged);
  }

  private Defaults defaults() {
    String[] travel = answer(Step.TRAVEL);
    return new Defaults(Long.parseLong(answer(Step.ALLOWANCE)[0]),
        Long.parseLong(answer(Step.COMMITMENTS)[0]), Long.parseLong(travel[1]),
        Plan.Mode.valueOf(travel[0]), Integer.parseInt(travel[2]));
  }

  private Preferences preferences() {
    String[] saved = answer(Step.PREFERENCES);
    return new Preferences(saved[0], saved[1]);
  }

  private static void checkMoney(long value, String field) throws ValidationException {
    if (value < 0 || value > Money.MAX)
      throw new ValidationException(field, "Amount outside the accepted range.");
  }

  private static void checkTravel(Plan.Mode mode, long commute, int minutes) throws ValidationException {
    if (mode == null) throw new ValidationException("Mode", "Choose a commute mode.");
    checkMoney(commute, "Commute cost");
    if (minutes < 0 || minutes > 1440)
      throw new ValidationException("Minutes", "Enter 0 to 1,440 whole minutes.");
  }

  private static void checkPreferences(Preferences value) throws ValidationException {
    Plan.validateList(value.categories(), "Food categories");
    Plan.validateList(value.tags(), "Dietary tags");
    MealItem[] items = MealItem.fixtures();
    for (String category : value.categories().split(","))
      if (!knownPreference(items, category, false))
        throw new ValidationException("Food categories", "Unknown food category " + category);
    for (String tag : value.tags().split(","))
      if (!knownPreference(items, tag, true))
        throw new ValidationException("Dietary tags", "Unknown dietary tag " + tag);
  }

  private static boolean knownPreference(MealItem[] items, String choice, boolean dietary) {
    if (choice.equals("ANY")) return true;
    for (MealItem item : items)
      for (String name : (dietary ? item.tags() : item.category()).split(","))
        if (choice.equals(name)) return true;
    return false;
  }

  private Properties copyAnswers() {
    Properties copy = new Properties();
    copy.putAll(answers);
    return copy;
  }

  private static void put(Properties values, Step step, String... fields) {
    values.setProperty(step.name(), String.join("\t", fields));
  }

  private void save(Step step, String... fields) throws StorageException {
    Properties next = copyAnswers();
    put(next, step, fields);
    persist(next);
  }

  private void persist(Properties next) throws StorageException {
    AccountFiles.write(setupFile, next);
    answers = next;
  }

  private void requireActive() {
    if (!active) throw new IllegalStateException("The account session has ended.");
  }

  private void requireSetup() {
    requireActive();
    if (firstPlan != null) throw new IllegalStateException("Onboarding is complete. Use Profile.");
  }

  private void requireCompleted() {
    requireActive();
    if (firstPlan == null) throw new IllegalStateException("Finish onboarding first.");
  }
}
