# Campus Lunch Budget

Lunch Ledger is a single-user Java 25 desktop app for a student planning campus lunches in Kuala Lumpur. Set aside rent and transport, choose campus dates, and see what each remaining lunch can cost. A confirmed expense updates the meal finder and the month ledger together.

![Lunch finder showing the December plan, open vegetable rice, a wrap with unverified hours and a fruit cup without a price](docs/lunch-finder.png)

## Run on Windows

Install a **JDK 25** with `java`, `javac` and `jar` on your PATH. This project uses the JDK standard library. [Temurin JDK 25 downloads](https://adoptium.net/temurin/releases/?version=25)

1. Clone the repository, or use **Code → Download ZIP** on GitHub and extract the entire folder. Keep the folder structure as supplied.
2. Open PowerShell in the folder containing `run.cmd`. Check that `java -version` and `javac -version` both report 25.
3. Run the first command below for Aina’s December walkthrough. For your own current Kuala Lumpur month, use the second command.

```powershell
.\run.cmd --demo
.\run.cmd
```

Each invocation compiles the source and builds `build/campus-lunch-budget.jar`. Close the first window before starting another instance against the same data folder. On macOS or Linux with a graphical desktop, use `sh run.sh --demo` or `sh run.sh`.

**Build and test without opening a window**

```powershell
.\run.cmd test
.\run.cmd build
java -jar build/campus-lunch-budget.jar --demo
```

On macOS or Linux use `sh run.sh test` and `sh run.sh build`. The tests create temporary snapshots and a loopback HTTP fixture. They can run without model credentials.

## Where the files go

```text
run.cmd                         Windows build, test and launch
run.sh                          macOS/Linux build, test and launch
docs/lunch-finder.png           Screenshot from the Swing app
src/main/java/campus/
    Main.java                   Entry point, clock, data folder and AI configuration
    model/                      Plan, catalogue items, expenses, amounts and month arrays
    service/                    Budget arithmetic, meal matching, review tokens and ledger writes
    io/                         UTF-8 snapshot reader/writer, locking and storage errors
    ai/                         HTTP client, JSON reader, clarification and draft decoding
    report/                     Offline PDF statement renderer for downloads and email
    ui/                         Swing screens, review dialog, controller and visual theme
src/test/java/campus/
    Acceptance.java             Executable December and boundary checks
    AccountChatSessionChecks.java Account-switch late-response regression check
    report/StatementPdfChecks.java Offline PDF and pagination checks
```

**IntelliJ IDEA.** Open the extracted project folder, select JDK 25 as the Project SDK, mark `src/main/java` as **Sources Root** and `src/test/java` as **Test Sources Root**. Run `campus.Main`. For the December walkthrough set its program arguments to `--demo`. The package declarations match the directory tree.

## Enable live AI expense drafts

The Java client accepts a chat-completions endpoint. For a local setup, install Ollama, start it, and download a model. The following PowerShell session uses a 1.9 GB model. The expense screen shows **AI expense drafts** when the endpoint and model are configured. [Ollama chat-completions interface](https://docs.ollama.com/api/openai-compatibility) · [Model details](https://ollama.com/library/qwen2.5:3b)

```powershell
ollama pull qwen2.5:3b
$env:LUNCH_AI_URL = "http://localhost:11434/v1/chat/completions"
$env:LUNCH_AI_MODEL = "qwen2.5:3b"
.\run.cmd --demo
```

If using Ollama from the CLI without its desktop service, run `ollama serve` in another terminal. For a hosted provider, supply its full HTTPS chat-completions URL, model ID and bearer token in the process environment (`LUNCH_AI_KEY`). On macOS/Linux, use `export LUNCH_AI_URL=...` and `export LUNCH_AI_MODEL=...`. Restart the app after changing the environment.

**Try it.** Open Expense chat and enter “I spent RM 8.50 on lunch at the canteen.” Review the amount, date, description and category. Select the planned lunch only if this purchase uses that date. Confirm writes the entry. “Lunch and bus fare came to RM 12” followed by “RM 8 and RM 4” exercises clarification and separate confirmations.

**Offline behaviour.** With no endpoint, normal mode offers manual entry. In `--demo` mode, the four example buttons use a labelled, deterministic rehearsal interpreter. Other messages open manual review. A failed live request or invalid model response also opens manual review with the error. Use a configured live endpoint to demonstrate AI inference.

## Demonstrate the four screens

| Screen | Action | What to look for |
| --- | --- | --- |
| Monthly plan | Launch `--demo`, review the four selected dates, then select **Review monthly plan → Save plan**. | RM 360 allowance less RM 300 rent and RM 28 transport leaves RM 32 for four lunches. The original target is locked. |
| Lunch finder | Leave departure at 11:25 and open **Budget details**. | A 35-minute journey gives a noon arrival. Vegetable rice fits the RM 8 cap by RM 0.10. The wrap has unverified hours. The fruit cup has an unknown price. |
| Expense chat | Confirm the rent and bus-pass examples. Try the combined lunch-and-bus message and cancel. Then confirm the RM 8.50 lunch with its date checked. | Rent and bus payments leave the initial cap intact. The lunch receives ID T003. RM 23.50 remains for three lunches, with a cap of RM 7.83 and one sen held. |
| Month ledger | Select **Food**, select T003 and choose **Correct receipt**. Change the amount to 8.20 and confirm. Open **History**. | The latest revision gives RM 23.80 remaining and a RM 7.93 cap. History retains the RM 8.50 receipt. |

Close and reopen with `--demo` to check persistence. For the remainder of the walkthrough, advance the demo clock in order, closing the app between dates. Use **Enter manually** for the RM 7.90 vegetable rice, selecting FOOD and the matching planned date each time.

```powershell
.\run.cmd --demo --date 2026-12-08
.\run.cmd --demo --date 2026-12-15
.\run.cmd --demo --date 2026-12-22
.\run.cmd --demo --date 2026-12-31
```

After 22 December, the finder shows **No lunches planned** and RM 0.10 remaining. On 31 December, Food totals RM 31.90 against RM 32 planned. Actual spending totals RM 359.90. Each category button opens the contributing receipts.

## Where data is saved

Normal mode writes one file per month under `~/.campus-lunch-budget/months/`. Demo runs share `~/.campus-lunch-budget/demo/`. On Windows, `~` means your user profile folder. To rehearse from a fresh plan, choose an unused directory, for example `.\run.cmd --demo --data ".\demo-data\rehearsal-2"`. Keep using that same directory when advancing the clock.

The file contains the original plan, selected slots, catalogue and all receipt revisions. The writer takes an exclusive directory lock, writes a sibling temporary file, then atomically replaces the month snapshot. Loading checks the file version, row structure, revision sequence, references and active slot claims. A load error identifies the affected file. Close the app and restore a valid backup to that path before retrying. Use a local filesystem that supports atomic replacement.

## How the frontend connects to the backend

Swing calls Java services directly in the same process. The Plan screen previews `BudgetService.calculate`. The finder calls `MealFinder.find` with the resulting cap and arrival time. Expense chat calls `ChatInterpreter` in a background worker. Its draft enters the same review dialog used for corrections. Only `LedgerService.confirm` can turn a review into a receipt, and it publishes the new state after the snapshot write succeeds.

## Account backend integration

- Swing opens `Accounts` with a dedicated account directory and the app clock. Use `startup()` for routing, `current()` for the active session and `register()` or `signIn()` to authenticate. After `logout()` succeeds, cancel workers and dispose of personal views before routing again. Close `Accounts` on application exit to release the locks and preserve sign-in across restarts.
- Onboarding uses `nextStep()`, `answer(step)` and the corresponding `save…()` methods. Back can edit earlier answers. Call `previewFirstPlan()` for Review and `confirmFirstPlan()` only on confirmation. On the dashboard, `needsPlan()` signals when to offer `previewMonthlyPlan()` and `saveMonthlyPlan()`.
- Use `profile()`, `updateDefaults()` and `updatePreferences()` for Profile. Use `findMeals()` for live dietary preferences. Use `ledger()` for the current month and reacquire it after rollover or sign-in.
- Use `interpret()` and `reviewDraft()` for session-bound expense drafts. The ledger still requires confirmation before writing a receipt. Use `statement(month)` as the shared input for downloads and email. It includes the locked plan and one latest revision per receipt. Account startup in `Main`, the PDF renderer and email delivery are team integration work.

**Account-bound expense chat.** Open the expense window with `new Desk(session, interpreter, demo, rollover)`. That window keeps every AI request and draft with the `AccountSession` that created it. After `Accounts.logout()` succeeds, call `desk.endAccountSession()` before opening a window for the next account. This clears its pending split, cancels its worker and closes the personal view. A late AI reply from the closed session is discarded, and its review token cannot be confirmed in another account.

**Shared offline PDF renderer.** Both the download screen and email sender use `campus.report.StatementPdfRenderer`; it only needs the completed statement and destination path and does not contact the AI endpoint.

```java
var renderer = new StatementPdfRenderer();
var statement = session.statement(month);
renderer.render(statement, destination);
// When Arsyad's completed statement supplies its final summary:
renderer.render(statement, arsyadSummary, destination);
```

The renderer uses the account ID and plan month from the statement, labels the current month **Month to date**, graphs category and weekly totals, lists the latest receipts by category with subtotals, and repeats receipt table headings across pages. `run.cmd test` creates empty, one-page, and multi-page samples under `build/pdf-checks` for visual inspection. The current `AccountSession.Statement` does not itself carry Arsyad's narrative summary; until that model is extended, the one-argument summary overload derives a factual closing summary from the receipt data.

## Requirement evidence

| Requirement | Implementation and evidence |
| --- | --- |
| Java backend and connected GUI | `campus.service`, `campus.io`, `campus.ai` and the four Swing screens in `campus.ui`. |
| Arrays with counters | `MonthData` holds item and revision arrays with explicit counts. Full arrays double with `Arrays.copyOf`. `Plan` holds a date array and slot count. |
| Inheritance and polymorphism | `FoodExpense` overrides `Expense.plannedLunchDate()`. The budget service calls that method on expense references when checking a date. |
| Custom exceptions | `ValidationException` identifies the field to highlight. `StorageException` reaches a Retry/Cancel or Retry/Exit dialog. |
| File I/O and restart | `Store` escapes text, writes UTF-8 snapshots and restores the latest revisions and next receipt number. |
| AI feature | `ChatInterpreter` sends the local date, allowed categories and chat turns via Java `HttpClient`. Java decodes the draft, verifies split totals and issues a review token. |
| Feature checks | `Acceptance` covers the December walkthrough, rounding, deficits, date expiry, hours boundaries, duplicate claims, stale revisions, corrupt snapshots, failed-save retry and the HTTP draft contract. |

## GitHub workflow

Clone the shared repository to get the complete file tree and `main` branch.

```sh
git clone https://github.com/MustafaRizzvi/FOP-Hackathon-Semester-1.git
cd FOP-Hackathon-Semester-1
```

After editing, run the acceptance checks, then commit and push from the project root. Stage only the files you intend to publish.

```sh
git status
git add src README.md
git commit -m "Describe the change"
git push origin main
```

The GUI runs on the student's computer. GitHub hosts the source. Personal monthly snapshots belong in the local data directory.
