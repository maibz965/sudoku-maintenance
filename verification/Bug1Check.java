import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Stage;
import model.entity.Puzzle;
import start.SudokuApplication;

import java.nio.file.*;
import java.util.concurrent.CountDownLatch;

/**
 * Bug 1: a save name with & or < damages saved_games.xml, and the next Save wipes the older games.
 * Run it from an empty folder: it overwrites saved_games.xml in the current folder.
 */
public class Bug1Check extends VerifyHarness {
    static final Path FILE = Path.of("saved_games.xml");
    static String dialogText;

    static void result(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + " | " + detail);
    }

    static void save(String name) {
        onNextDialog(dp -> {
            dialogText = dp.getContentText();
            if (dp.lookup(".text-field") instanceof TextField t) t.setText(name);
            ((Button) dp.lookupButton(ButtonType.OK)).fire();
        });
        btn("saveGameBtn").fire();
    }

    static void loadFirst() {
        onNextDialog(dp -> {
            dialogText = dp.getContentText();
            if (dp.lookup(".combo-box") instanceof ComboBox<?> cb) cb.getSelectionModel().select(0);
            ((Button) dp.lookupButton(ButtonType.OK)).fire();
        });
        btn("loadGameBtn").fire();
    }

    public static void main(String[] args) throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        Platform.startup(up::countDown);
        up.await();
        Platform.setImplicitExit(false);
        fx(() -> { stage = new Stage(); new SudokuApplication().start(stage); scene = stage.getScene(); return null; });
        Thread.sleep(800);
        fx(() -> { mwc = findController(); return null; });

        // The file is already damaged when the app opens it.
        fx(() -> {
            Puzzle old = new Puzzle();
            old.setName("old game");
            String damaged = "<puzzles>\n" + old.saveState() + "<puzzle><name>Tom & Jerry</name></puzzle></puzzles>";
            Files.writeString(FILE, damaged);
            loadFirst();
            result("Load explains the problem", dialogText != null && dialogText.contains("damaged"), "dialog: \"" + dialogText + "\"");
            save("new game");
            boolean kept = Files.readString(FILE).equals(damaged);
            result("Save keeps the damaged file", kept, "file unchanged=" + kept + ", dialog: \"" + dialogText + "\"");
            return null;
        });

        // Special characters in a name, then a second save.
        fx(() -> {
            Files.writeString(FILE, "");
            int[] p = emptyCells().get(0);
            int answer = puzzle().getSolutionGrid().getGrid()[p[0]][p[1]];
            type(cell(p[0], p[1]), answer);
            save("Tom & Jerry <3");
            save("second");
            int games = Files.readString(FILE).split("<puzzle>", -1).length - 1;
            loadFirst();
            String name = ((String) field(puzzle(), "name")).strip();
            result("Both games are kept", games == 2, "games in file=" + games);
            result("The name and board load back", name.equals("Tom & Jerry <3") && model(p[0], p[1]) == answer,
                    "name=\"" + name + "\", cell=" + model(p[0], p[1]) + " (expected " + answer + ")");
            return null;
        });
        Platform.exit();
        System.exit(0);
    }
}
