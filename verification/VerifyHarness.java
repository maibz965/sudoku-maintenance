import controller.PuzzleController;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import model.entity.Puzzle;
import start.SudokuApplication;
import view.MainWindowController;

import javax.xml.parsers.DocumentBuilderFactory;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Drives the real Sudoku app (real SudokuApplication.start, real FXML, real controllers)
 * by firing the same JavaFX events a user produces, then inspects UI + model state.
 */
public class VerifyHarness {
    static Stage stage;
    static Scene scene;
    static MainWindowController mwc;
    static final List<String[]> results = new ArrayList<>();
    static final List<String> notes = new ArrayList<>();

    // ---------- plumbing ----------
    static <T> T fx(Callable<T> c) throws Exception {
        CompletableFuture<T> f = new CompletableFuture<>();
        Platform.runLater(() -> {
            try { f.complete(c.call()); } catch (Throwable t) { f.completeExceptionally(t); }
        });
        return f.get(120, TimeUnit.SECONDS);
    }

    static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try { Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o); }
            catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    static void setField(Object o, String name, Object v) throws Exception {
        Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); f.set(o, v);
    }

    static void record(String id, String claim, String method, String expected, String actual, boolean ok) {
        String verdict = ok ? "CONFIRMED" : "NOT CONFIRMED";
        results.add(new String[]{id, claim, method, expected, actual, verdict});
        System.out.println("[" + id + "] " + verdict + " | " + claim + " | expected: " + expected + " | actual: " + actual);
    }

    static GridPane grid() { return (GridPane) scene.lookup("#sudokuGrid"); }
    static List<TextField> cells() {
        return grid().getChildren().stream().filter(n -> n instanceof TextField).map(n -> (TextField) n).toList();
    }
    static TextField cell(int r, int c) {
        for (TextField t : cells()) if (GridPane.getRowIndex(t) == r && GridPane.getColumnIndex(t) == c) return t;
        return null;
    }
    static PuzzleController pc() throws Exception { return (PuzzleController) field(mwc, "puzzleController"); }
    static Puzzle puzzle() throws Exception { return pc().getPuzzle(); }
    static int undoSize() throws Exception { return ((Stack<?>) field(pc(), "undoStack")).size(); }
    static int redoSize() throws Exception { return ((Stack<?>) field(pc(), "redoStack")).size(); }
    static int model(int r, int c) throws Exception { return puzzle().getCell(r, c); }
    static List<int[]> emptyCells() throws Exception {
        int[][] g = puzzle().getCompletedGrid().getGrid();
        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < 9; r++) for (int c = 0; c < 9; c++) if (g[r][c] == 0) out.add(new int[]{r, c});
        return out;
    }
    static Button btn(String id) { return (Button) scene.lookup("#" + id); }
    static String timer() { return ((Label) scene.lookup("#timerLabel")).getText(); }
    static int secs(String t) { String[] p = t.split(":"); return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]); }
    static long otherWindows() { return Window.getWindows().stream().filter(w -> w != stage && w.isShowing()).count(); }

    static KeyEvent key(EventType<KeyEvent> t, String ch, KeyCode code) {
        return new KeyEvent(t, ch, "", code, false, false, false, false);
    }

    /** Key press + typed go to the cell; key release goes to whatever node owns focus (as JavaFX routes it). */
    static void type(TextField tf, int d) {
        tf.requestFocus();
        KeyCode code = KeyCode.valueOf("DIGIT" + d);
        Event.fireEvent(tf, key(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, code));
        Event.fireEvent(tf, key(KeyEvent.KEY_TYPED, String.valueOf(d), KeyCode.UNDEFINED));
        Event.fireEvent(scene.getFocusOwner(), key(KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, code));
    }

    static void backspace(TextField tf) {
        tf.requestFocus();
        tf.end();
        Event.fireEvent(tf, key(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, KeyCode.BACK_SPACE));
        Event.fireEvent(scene.getFocusOwner(), key(KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, KeyCode.BACK_SPACE));
    }

    static void arrow(TextField from, KeyCode code) {
        from.requestFocus();
        Event.fireEvent(from, key(KeyEvent.KEY_PRESSED, KeyEvent.CHAR_UNDEFINED, code));
        Event.fireEvent(scene.getFocusOwner(), key(KeyEvent.KEY_RELEASED, KeyEvent.CHAR_UNDEFINED, code));
    }

    static void focusForPad(TextField tf) throws Exception {
        tf.requestFocus();
        if (field(mwc, "lastFocused") != tf) {
            setField(mwc, "lastFocused", tf);
            notes.add("Window did not have OS focus, so the focus listener didn't update lastFocused; the harness set lastFocused directly before number-pad clicks.");
        }
    }

    static void padClick(String label) {
        HBox pad = (HBox) scene.lookup("#numberButtons");
        Button b = pad.getChildren().stream().map(n -> (Button) n).filter(x -> x.getText().equals(label)).findFirst().orElseThrow();
        Event.fireEvent(b, new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, true, false, false, null));
    }

    static void menuNewGame(String difficulty) {
        MenuButton mb = (MenuButton) scene.lookup("#newGameBtn");
        mb.getItems().stream().filter(i -> i.getText().equals(difficulty)).findFirst().orElseThrow().fire();
    }

    /** Handles the next dialog that opens (dialogs block in showAndWait, so this runs inside its nested loop). */
    static void onNextDialog(Consumer<DialogPane> action) {
        int[] tries = {0};
        Runnable[] r = new Runnable[1];
        r[0] = () -> {
            for (Window w : new ArrayList<>(Window.getWindows())) {
                if (w != stage && w.isShowing() && w.getScene() != null && w.getScene().getRoot() instanceof DialogPane dp) {
                    action.accept(dp);
                    return;
                }
            }
            if (tries[0]++ < 5000) Platform.runLater(r[0]);
        };
        Platform.runLater(r[0]);
    }

    static MainWindowController findController() throws Exception {
        Object h = cells().get(0).getOnKeyReleased();   // mainWindowController::handleCellInput
        for (Field f : h.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            if (f.get(h) instanceof MainWindowController m) return m;
        }
        throw new IllegalStateException("controller not found");
    }

    interface Check { void run() throws Exception; }
    static void check(String id, Check c) {
        try { c.run(); }
        catch (Throwable t) {
            t.printStackTrace();
            results.add(new String[]{id, "(harness error)", "", "", t.toString(), "ERROR"});
        }
    }

    // ---------- checks ----------
    public static void main(String[] args) throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        Platform.startup(up::countDown);
        up.await();
        Platform.setImplicitExit(false);

        fx(() -> {
            stage = new Stage();
            new SudokuApplication().start(stage);   // the real startup path
            scene = stage.getScene();
            stage.toFront();
            stage.requestFocus();
            return null;
        });
        Thread.sleep(1500);
        fx(() -> { mwc = findController(); return null; });
        notes.add("Window had OS focus at start: " + fx(() -> stage.isFocused()));

        // S1: board structure
        check("S1", () -> fx(() -> {
            int tf = cells().size();
            Node first = grid().getChildren().get(0);
            boolean ok = tf == 81 && !(first instanceof TextField);
            record("S1", "Startup builds 81 cell TextFields; child 0 of the GridPane is the grid-lines node (moveFocus relies on this)",
                    "Inspect GridPane children", "81 TextFields, child 0 not a TextField",
                    tf + " TextFields, " + grid().getChildren().size() + " children, child 0 = " + first.getClass().getSimpleName(), ok);
            return null;
        }));

        List<int[]> E = fx(VerifyHarness::emptyCells);
        int[] e1 = E.get(0), e2 = E.get(1);

        // A1: typing a digit updates model + records undo
        check("A1", () -> fx(() -> {
            type(cell(e1[0], e1[1]), 5);
            int m = model(e1[0], e1[1]), u = undoSize();
            record("A1", "Typing a digit in an empty cell updates the model and pushes one undo entry",
                    "Fire key press/typed/release on cell", "model=5, undo=1", "model=" + m + ", undo=" + u, m == 5 && u == 1);
            return null;
        }));

        // A2 + A3 + A4: overwrite via number pad, then undo/redo
        check("A3", () -> fx(() -> {
            TextField c1 = cell(e1[0], e1[1]);
            focusForPad(c1);
            padClick("7");
            int afterPad = model(e1[0], e1[1]), uPad = undoSize();
            btn("undoBtn").fire();
            int afterUndo = model(e1[0], e1[1]);
            String text = c1.getText();
            record("A2", "Number pad overwrites the focused cell and pushes an undo entry",
                    "Fire click on pad button 7", "model=7, undo=2", "model=" + afterPad + ", undo=" + uPad, afterPad == 7 && uPad == 2);
            record("A3", "Undo always empties the cell instead of restoring the previous value (oldValue never recorded)",
                    "Cell 5 -> pad 7 -> click Undo", "cell becomes empty (0), not 5",
                    "model=" + afterUndo + ", cell text=\"" + text + "\"", afterUndo == 0);
            btn("redoBtn").fire();
            int afterRedo = model(e1[0], e1[1]);
            record("A4", "Redo re-applies the undone value",
                    "Click Redo after A3", "model=7", "model=" + afterRedo, afterRedo == 7);
            return null;
        }));

        // A5: X clear not undoable
        check("A5", () -> fx(() -> {
            TextField c1 = cell(e1[0], e1[1]);
            focusForPad(c1);
            int u0 = undoSize();
            padClick("X");
            int m = model(e1[0], e1[1]), u1 = undoSize();
            record("A5", "Clearing with the X button changes the model but records no undo entry",
                    "Fire click on X with cell = 7", "model=0, undo unchanged (" + u0 + ")",
                    "model=" + m + ", undo=" + u1, m == 0 && u1 == u0);
            return null;
        }));

        // A6: Backspace clear not undoable
        check("A6", () -> fx(() -> {
            TextField c2 = cell(e2[0], e2[1]);
            type(c2, 3);
            int u0 = undoSize();
            backspace(c2);
            int m = model(e2[0], e2[1]), u1 = undoSize();
            record("A6", "Clearing with Backspace changes the model but records no undo entry",
                    "Type 3, then Backspace", "model=0, undo unchanged (" + u0 + ")",
                    "model=" + m + ", undo=" + u1, m == 0 && u1 == u0);
            return null;
        }));

        // A7: arrow navigation onto a user-filled cell adds junk undo + clears redo; also verifies moveFocus index mapping
        check("A7", () -> fx(() -> {
            List<int[]> free = emptyCells();
            int[] e3 = free.stream().filter(p -> p[1] > 0).findFirst().orElseThrow();
            int[] e5 = free.stream().filter(p -> p != e3).findFirst().orElseThrow();
            type(cell(e3[0], e3[1]), 4);
            type(cell(e5[0], e5[1]), 6);
            btn("undoBtn").fire();                     // makes redo non-empty
            int u0 = undoSize(), r0 = redoSize();
            arrow(cell(e3[0], e3[1] - 1), KeyCode.RIGHT);
            Node owner = scene.getFocusOwner();
            boolean landed = owner == cell(e3[0], e3[1]);
            int u1 = undoSize(), r1 = redoSize();
            record("A7a", "Arrow keys move focus to the neighbouring cell (moveFocus uses child index row*9+col+1)",
                    "Press Right from (" + e3[0] + "," + (e3[1] - 1) + ")", "focus on (" + e3[0] + "," + e3[1] + ")",
                    "focus on (" + GridPane.getRowIndex(owner) + "," + GridPane.getColumnIndex(owner) + ")", landed);
            record("A7b", "Arrowing onto a user-filled cell pushes a no-op undo entry and clears redo",
                    "Undo once (redo=1), then arrow onto a filled cell", "undo " + u0 + "->" + (u0 + 1) + ", redo " + r0 + "->0",
                    "undo " + u0 + "->" + u1 + ", redo " + r0 + "->" + r1, u1 == u0 + 1 && r1 == 0 && r0 > 0);
            return null;
        }));

        // A8: hint + reset
        int[] hintBefore = new int[1];
        String[] tBefore = new String[1];
        check("A8", () -> {
            fx(() -> {
                hintBefore[0] = puzzle().getAvailableHints();
                btn("showHintBtn").fire();
                return null;
            });
            int hAfterHint = fx(() -> puzzle().getAvailableHints());
            record("A8a", "Show Hint fills one empty cell and decrements hints",
                    "Click Show Hint", "hints " + hintBefore[0] + "->" + (hintBefore[0] - 1),
                    "hints " + hintBefore[0] + "->" + hAfterHint, hAfterHint == hintBefore[0] - 1);
            fx(() -> { tBefore[0] = timer(); btn("resetBtn").fire(); return null; });
            Thread.sleep(2500);
            fx(() -> {
                int[][] comp = puzzle().getCompletedGrid().getGrid();
                int[][] giv = puzzle().getCompletedGrid().getPuzzleGrid().getGrid();
                boolean boardIsGivens = Arrays.deepEquals(comp, giv);
                int u = undoSize(), r = redoSize(), h = puzzle().getAvailableHints();
                String tAfter = timer();
                record("A8b", "Reset restores the starting board and clears undo/redo",
                        "Click Reset", "board == givens, undo=0, redo=0",
                        "board==givens: " + boardIsGivens + ", undo=" + u + ", redo=" + r, boardIsGivens && u == 0 && r == 0);
                record("A8c", "Reset does not give back used hints",
                        "Compare hints before/after Reset", "hints stay " + (hintBefore[0] - 1), "hints=" + h, h == hintBefore[0] - 1);
                record("A8d", "Reset does not restart the timer",
                        "Timer before Reset vs 2.5 s after", "timer keeps counting up from " + tBefore[0],
                        tBefore[0] + " -> " + tAfter, secs(tAfter) > secs(tBefore[0]));
                return null;
            });
        });

        // A9: no automatic win check
        check("A9", () -> {
            String[] t0 = new String[1];
            fx(() -> {
                int[][] sol = puzzle().getSolutionGrid().getGrid();
                for (int[] p : emptyCells()) type(cell(p[0], p[1]), sol[p[0]][p[1]]);
                t0[0] = timer();
                return null;
            });
            Thread.sleep(2000);
            fx(() -> {
                boolean full = Arrays.deepEquals(puzzle().getCompletedGrid().getGrid(), puzzle().getSolutionGrid().getGrid());
                boolean solvedFlag = (boolean) field(puzzle(), "isSolved");
                long dialogs = otherWindows();
                String t1 = timer();
                boolean buttonsOn = !btn("undoBtn").isDisabled() && !btn("resetBtn").isDisabled();
                record("A9", "There is no automatic win check: solving the board triggers nothing",
                        "Type the full correct solution, wait 2 s",
                        "no dialog, isSolved=false, timer still running, buttons enabled",
                        "board solved=" + full + ", dialogs=" + dialogs + ", isSolved=" + solvedFlag + ", timer " + t0[0] + "->" + t1 + ", buttons enabled=" + buttonsOn,
                        full && dialogs == 0 && !solvedFlag && secs(t1) > secs(t0[0]) && buttonsOn);
                return null;
            });
        });

        // B: new game leaves stale bindings to the old puzzle
        check("B1", () -> fx(() -> {
            Puzzle old = puzzle();
            menuNewGame("Easy");
            Puzzle now = puzzle();
            String t = timer();
            int[] p = emptyCells().get(0);
            int oldVal = old.getCell(p[0], p[1]);
            int d = oldVal == 1 ? 2 : 1;
            type(cell(p[0], p[1]), d);
            int newModel = now.getCell(p[0], p[1]), oldModel = old.getCell(p[0], p[1]);
            record("B1", "New Game creates a new puzzle, resets the timer, keeps 81 cells",
                    "Pick New Game > Easy", "new Puzzle object, timer ~00:00, 81 TextFields",
                    "new object=" + (old != now) + ", timer=" + t + ", TextFields=" + cells().size(),
                    old != now && secs(t) <= 1 && cells().size() == 81);
            record("B2", "Old bindings are not removed: typing in the new game also writes into the previous Puzzle",
                    "Type " + d + " at (" + p[0] + "," + p[1] + ") after New Game", "old puzzle cell changes " + oldVal + " -> " + d,
                    "new puzzle=" + newModel + ", old puzzle " + oldVal + " -> " + oldModel, oldModel == d && newModel == d);
            return null;
        }));

        // C: check solution
        check("C1", () -> {
            int[] cellRC = new int[2];
            int[] vals = new int[2];
            String[] t0 = new String[1];
            fx(() -> {
                int[] p = emptyCells().get(0);
                int s = puzzle().getSolutionGrid().getGrid()[p[0]][p[1]];
                int w = s % 9 + 1;
                type(cell(p[0], p[1]), w);
                cellRC[0] = p[0]; cellRC[1] = p[1]; vals[0] = s; vals[1] = w;
                btn("checkSolutionBtn").fire();
                t0[0] = timer();
                return null;
            });
            Thread.sleep(2000);
            fx(() -> {
                int m = model(cellRC[0], cellRC[1]);
                TextField tf = cell(cellRC[0], cellRC[1]);
                boolean allLocked = cells().stream().noneMatch(TextField::isEditable);
                boolean disabled = btn("undoBtn").isDisabled() && btn("redoBtn").isDisabled() && btn("resetBtn").isDisabled() && btn("showHintBtn").isDisabled();
                String t1 = timer();
                record("C1", "Check Solution writes the answer into the model (overwrites the player's wrong entry)",
                        "Type wrong value " + vals[1] + ", click Check Solution", "model becomes answer " + vals[0],
                        "model=" + m + ", cell style pink=" + tf.getStyle().contains("ff0084"), m == vals[0]);
                record("C2", "Check Solution locks all cells, disables undo/redo/reset/hint, stops the timer",
                        "Inspect after Check Solution, wait 2 s", "all locked, 4 buttons disabled, timer frozen",
                        "all locked=" + allLocked + ", disabled=" + disabled + ", timer " + t0[0] + "->" + t1,
                        allLocked && disabled && t0[0].equals(t1));
                return null;
            });
        });

        // D: save / load
        check("D0", () -> fx(() -> {
            String[] msg = {null};
            onNextDialog(dp -> { msg[0] = dp.getContentText(); ((Button) dp.lookupButton(ButtonType.OK)).fire(); });
            btn("loadGameBtn").fire();
            record("D0", "With an empty saved_games.xml, Load shows a 'File is empty' error",
                    "Click Load with an empty file", "error dialog \"File is empty. Nothing to load.\"",
                    "dialog text=\"" + msg[0] + "\"", "File is empty. Nothing to load.".equals(msg[0]));
            return null;
        }));

        int[] saved = new int[3];
        check("D1", () -> fx(() -> {
            menuNewGame("Novice");
            int[] p = emptyCells().get(0);
            int s = puzzle().getSolutionGrid().getGrid()[p[0]][p[1]];
            type(cell(p[0], p[1]), s);
            saved[0] = p[0]; saved[1] = p[1]; saved[2] = s;
            onNextDialog(dp -> {
                ((TextField) dp.lookup(".text-field")).setText("verify-game");
                ((Button) dp.lookupButton(ButtonType.OK)).fire();
            });
            btn("saveGameBtn").fire();
            String xml = Files.readString(Path.of("saved_games.xml"));
            boolean ok = xml.contains("<name>verify-game</name>") && xml.contains("<puzzle_grid>") && xml.contains("<completed_grid>");
            record("D1", "Save writes the game as XML (puzzle, solution, completed grids, name...) into saved_games.xml",
                    "Type a value, click Save, name it", "file contains <puzzle> with the 3 grids and <name>verify-game</name>",
                    "file " + xml.length() + " chars, has name+grids=" + ok, ok);
            return null;
        }));

        check("D2", () -> fx(() -> {
            onNextDialog(dp -> {
                @SuppressWarnings("unchecked")
                ComboBox<Object> cb = (ComboBox<Object>) dp.lookup(".combo-box");
                for (int i = 0; i < cb.getItems().size(); i++)
                    if (cb.getItems().get(i).toString().contains("verify-game")) cb.getSelectionModel().select(i);
                ((Button) dp.lookupButton(ButtonType.OK)).fire();
            });
            btn("loadGameBtn").fire();
            int m = model(saved[0], saved[1]);
            int tfCount = cells().size();
            List<TextField> copies = cells().stream()
                    .filter(t -> GridPane.getRowIndex(t) == saved[0] && GridPane.getColumnIndex(t) == saved[1]).toList();
            boolean locked = copies.stream().noneMatch(TextField::isEditable);
            String name = (String) field(puzzle(), "name");
            record("D2", "Load restores the saved game into the model",
                    "Click Load, pick verify-game", "name=verify-game, saved cell value=" + saved[2],
                    "name=" + name + ", cell=" + m, "verify-game".equals(name) && m == saved[2]);
            record("D3", "Load adds a second set of 81 cells on top of the grid (setupGrid called again)",
                    "Count TextFields in the GridPane after Load", "162 TextFields", tfCount + " TextFields", tfCount == 162);
            record("D4", "Numbers the player typed before saving come back locked (treated as givens)",
                    "Check editability of the player-filled cell after Load", "cell not editable",
                    copies.size() + " copies of the cell, editable=" + copies.stream().map(t -> String.valueOf(t.isEditable())).toList(),
                    locked);
            return null;
        }));

        check("D5", () -> {
            fx(() -> {
                onNextDialog(dp -> {
                    ((TextField) dp.lookup(".text-field")).setText("bad<name&");
                    ((Button) dp.lookupButton(ButtonType.OK)).fire();
                });
                btn("saveGameBtn").fire();
                return null;
            });
            String err;
            try {
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(Path.of("saved_games.xml").toFile());
                err = "parsed OK";
            } catch (Exception e) { err = e.getClass().getSimpleName() + ": " + e.getMessage(); }
            record("D5", "A save name containing < or & is written unescaped and makes saved_games.xml invalid XML",
                    "Save as \"bad<name&\", then parse the file", "XML parse error", err, !err.equals("parsed OK"));
        });

        // ---------- report ----------
        StringBuilder md = new StringBuilder("| ID | Claim | How checked | Expected | Actual | Result |\n|---|---|---|---|---|---|\n");
        for (String[] r : results) md.append("| ").append(String.join(" | ", r)).append(" |\n");
        md.append("\nNotes:\n");
        for (String n : new LinkedHashSet<>(notes)) md.append("- ").append(n).append("\n");
        Files.writeString(Path.of("results.md"), md.toString());
        System.out.println("\n" + md);
        Platform.exit();
        System.exit(0);
    }
}
