# Verification of AI-generated explanations

Each claim the AI made about the Sudoku app was checked against the real implementation,
either by running the app or by reading the code it cited. Run date: 2026-12-05, JDK 21.0.10, JavaFX 21.0.6.
Code version: branch `main` at commit `05effee` (includes the hint-freeze fix and the theme feature). The UI harness was re-run after a fresh `./mvnw compile` on this commit, with identical results.

## Methods

| Method | What it is | Used for |
|---|---|---|
| **Debugger trace** | Ran the real app under `jdb` with breakpoints on every startup method, logged each hit, then continued automatically. No project code changed. | Startup order (S0) |
| **UI harness** | `VerifyHarness.java` launches the real app through `SudokuApplication.start()`, fires the same JavaFX key, click and button events a user produces, then reads the UI and the model. | Input, undo/redo, reset, hint, win check, new game, check solution, save/load (S1–D5) |
| **Follow-up check** | `TimerCheck.java` reads the timer label right after New Game and 1.3 s later. | Re-testing B1 |
| **File inspection** | Read the `saved_games.xml` the app wrote, with spaces made visible. | Re-testing D1/D2 |

## Results

| ID | AI claim | How checked | Expected | Actual | Verdict |
|---|---|---|---|---|---|
| S0 | Startup order: `main` → `start` → FXML load → controller `initialize` (buttons, timer) → `Scene` → Repository → SolutionGrid → PuzzleGrid → Puzzle → PuzzleController → `setupGrid` (81 cells) → `show()` | Debugger trace | That order | Exactly that order; 81 cell hits; 18 timer ticks after `show()` | ✅ Confirmed |
| S0b | The timer starts before the window is shown | Debugger trace | `startTimer` before `Scene`/`show` | `startTimer` hit before `Scene.<init>` | ✅ Confirmed |
| S1 | 81 cell TextFields; child 0 of the grid is the grid-lines node (arrow navigation relies on it) | UI harness | 81 TextFields, child 0 not a cell | 81 TextFields, 82 children, child 0 = `Group` | ✅ Confirmed |
| A1 | Typing a digit updates the model and adds one undo entry | UI harness | model=5, undo=1 | model=5, undo=1 | ✅ Confirmed |
| A2 | The number pad overwrites the focused cell and adds an undo entry | UI harness | model=7, undo=2 | model=7, undo=2 | ✅ Confirmed |
| A3 | **Bug:** Undo always empties the cell instead of restoring the previous value | Cell 5 → pad 7 → Undo | cell empty, not 5 | model=0, text="" | ✅ Confirmed |
| A4 | Redo re-applies the undone value | Redo after A3 | model=7 | model=7 | ✅ Confirmed |
| A5 | **Bug:** clearing with X can't be undone | X on a filled cell | model=0, undo unchanged | model=0, undo 2→2 | ✅ Confirmed |
| A6 | **Bug:** clearing with Backspace can't be undone | Type 3, Backspace | model=0, undo unchanged | model=0, undo 3→3 | ✅ Confirmed |
| A7a | Arrow keys move focus to the neighbouring cell | Right from (0,1) | focus (0,2) | focus (0,2) | ✅ Confirmed |
| A7b | **Bug:** arrowing onto a filled cell adds a junk undo entry and clears redo | Undo once, then arrow onto a filled cell | undo 4→5, redo 1→0 | undo 4→5, redo 1→0 | ✅ Confirmed |
| A8a | Show Hint fills a cell and uses up one hint | Click Show Hint | hints 3→2 | hints 3→2 | ✅ Confirmed |
| A8b | Reset restores the starting board and clears undo/redo | Click Reset | board = givens, stacks empty | board = givens, undo=0, redo=0 | ✅ Confirmed |
| A8c | Reset does not give back used hints | Hints after Reset | 2 | 2 | ✅ Confirmed |
| A8d | Reset does not restart the timer | Timer before/after Reset | keeps counting | 00:01 → 00:04 | ✅ Confirmed |
| A9 | There is no automatic win check | Type the full correct solution, wait 2 s | nothing happens | solved board, 0 dialogs, `isSolved=false`, timer still running | ✅ Confirmed |
| B1 | New Game makes a new puzzle and **resets the timer** | UI harness + follow-up | timer shows 00:00 | label stayed at old time (00:04) until the next tick, then 00:01 | ⚠️ Partly correct (see finding 1) |
| B2 | **Bug:** New Game doesn't remove old bindings, so typing also writes into the previous puzzle | Type in the new game, read the old Puzzle | old cell changes | old puzzle 0 → 1 | ✅ Confirmed |
| C1 | Check Solution writes the answer into the model, overwriting the player's entry | Type wrong 9, Check Solution | model = answer 8 | model=8, cell pink | ✅ Confirmed |
| C2 | Check Solution locks the board, disables 4 buttons, stops the timer | Inspect + wait 2 s | all locked, disabled, frozen | all true, timer 00:06 → 00:06 | ✅ Confirmed |
| D0 | With an empty save file, Load shows "File is empty" | Click Load | that error | "File is empty. Nothing to load." | ✅ Confirmed |
| D1 | Save writes the game to `saved_games.xml` as XML | Save as `verify-game`, read the file | `<name>verify-game</name>` | `<name>verify-game    </name>` (extra spaces) | ⚠️ Partly correct (see finding 2) |
| D2 | Load restores the saved game | Load `verify-game` | name `verify-game` | name `verify-game␣␣`, cell value correct | ⚠️ Partly correct (see finding 2) |
| D3 | **Bug:** Load adds a second set of 81 cells | Count TextFields after Load | 162 | 162 | ✅ Confirmed |
| D4 | **Bug:** numbers the player typed come back locked after Load | Editability of the player's cell | not editable | both copies `editable=false` | ✅ Confirmed |
| D5 | **Bug:** a name with `<` or `&` makes the save file invalid XML | Save as `bad<name&`, parse the file | parse error | `SAXParseException` at line 91 | ✅ Confirmed |

**Score:** 25 claims checked. 22 fully confirmed, 3 partly correct, 0 wrong.

## Where the AI was incomplete

1. **Timer on New Game (B1).** The AI said New Game "resets the timer". The counter does reset (`secondsElapsed = 0`), but `startTimer()` doesn't update the label. The old time stays on screen for up to one second, until the next tick shows `00:01`. My harness expected `00:00` immediately, which was also too strict. The follow-up run showed 00:04 → 00:04 → 00:01.

2. **Save corrupts names and dates (D1/D2): a bug the AI missed.** The AI said `Repository.save()` "puts two spaces in front of every `<`" and that this breaks names containing `<`. It missed a bigger effect: the closing tags also get two spaces in front, so the spaces end up *inside* the text values:
   ```
   <name>verify-game····</name>
   <date_time>2026-12-05·15:35:30.398347····</date_time>
   ```
   Every Save first loads the file and then rewrites it, so each save adds **2 more spaces** to every stored name and date. `verify-game` was saved once and then re-saved once, and it now has 4 trailing spaces. The grids aren't affected only because the number parser calls `trim()`.

## Limitations

- **Events are simulated, not OS-level.** The harness fires JavaFX events on the nodes rather than real mouse and keyboard input. They go through the same handlers, text formatter and bindings. Key-release events are sent to the scene's focus owner, which matches how JavaFX routes them.
- **The window didn't have OS focus during the run.** The focus listener therefore never updated `lastFocused`, so the harness set `lastFocused` directly before number-pad clicks. Typing, arrow keys and buttons don't depend on it.
- **The repo's save file wasn't touched.** All saves went to a separate scratch folder, never to `saved_games.xml` in the repo.

## How to re-run

Startup trace (S0) needs `jdb`, which comes with the JDK:

```bash
./verification/startup-trace.sh
```

The UI harness (S1–D5) and the timer follow-up need compiled classes (`./mvnw compile`). Run them from an empty folder so the app's `saved_games.xml` is written there:

```bash
mkdir -p /tmp/sudoku-verify && : > /tmp/sudoku-verify/saved_games.xml && cd /tmp/sudoku-verify
FX=$(cd ~/Documents/sudoku-maintenance && ./mvnw -q dependency:build-classpath -Dmdep.outputFile=/dev/stdout | tr ':' '\n' | grep openjfx | paste -sd: -)
java --module-path "$FX" --add-modules javafx.controls,javafx.fxml -cp ~/Documents/sudoku-maintenance/target/classes ~/Documents/sudoku-maintenance/verification/VerifyHarness.java
```

Results are printed and written to `results.md` in the folder you ran it from.
