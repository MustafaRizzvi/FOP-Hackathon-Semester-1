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
    ui/                         Swing screens, review dialog, controller and visual theme
src/test/java/campus/
    Acceptance.java             Executable December and boundary checks
```

**IntelliJ IDEA.** Open the extracted project folder, select JDK 25 as the Project SDK, mark `src/main/java` as **Sources Root** and `src/test/java` as **Test Sources Root**. Run `campus.Main`. For the December walkthrough set its program arguments to `--demo`. The package declarations match the directory tree.

## Enable ILMUCode chat

Create `%USERPROFILE%\.campus-lunch-budget\config.txt` on Windows, or
`~/.campus-lunch-budget/config.txt` on macOS or Linux. Keep this file outside the repository.
Use your ILMU Console API key and set the endpoint and model as shown below. Use a different
model ID if your organizer assigned one.

```properties
ILMUCODE_API_URL=https://api.ilmu.ai/v1/chat/completions
ILMUCODE_MODEL=nemo-super
ILMUCODE_API_KEY=PASTE_KEY_HERE
```

The same names can be set in the launch environment instead. Environment settings, including
the aliases below, take precedence over the local file.

| Variable | Value | Legacy environment alias |
| --- | --- | --- |
| `ILMUCODE_API_URL` | Full HTTPS chat-completions endpoint | `LUNCH_AI_URL` |
| `ILMUCODE_MODEL` | Model ID from your ILMUCode configuration | `LUNCH_AI_MODEL` |
| `ILMUCODE_API_KEY` | Bearer API key | `LUNCH_AI_KEY` |

Run `.\run.cmd` after saving the file or setting the variables. If a setting is missing, chat names it when you send a message. **Enter manually** works without AI.

Try **Log RM12 for lunch** to save an expense and see its **Undo** action. A purchase description such as **I spent RM12 on lunch** opens a review. **Log my lunch** asks for missing details. **Suggest noodles under RM10 in KK12** searches the Ondewei catalogue. A meal request without a price uses your lunch cap when one is available.

With no local or environment settings, `--demo` runs the existing scripted expense walkthrough.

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

Swing calls Java services directly in the same process. The Plan screen previews `BudgetService.calculate`. The finder calls `MealFinder.find` with the resulting cap and arrival time. Expense chat calls ILMUCode in a background worker. Java validates the response and saves explicit logging requests through the ledger service. Other complete purchase descriptions use the review dialog. The ledger publishes changes after the snapshot write succeeds.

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
