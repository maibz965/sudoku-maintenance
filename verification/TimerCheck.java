import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.stage.Stage;
import start.SudokuApplication;

import java.util.concurrent.*;

/** Follow-up for B1: what does the timer label show right after New Game, and 1.3 s later? */
public class TimerCheck {
    static Scene scene;

    static <T> T fx(Callable<T> c) throws Exception {
        CompletableFuture<T> f = new CompletableFuture<>();
        Platform.runLater(() -> { try { f.complete(c.call()); } catch (Throwable t) { f.completeExceptionally(t); } });
        return f.get(60, TimeUnit.SECONDS);
    }
    static String timer() { return ((Label) scene.lookup("#timerLabel")).getText(); }

    public static void main(String[] a) throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        Platform.startup(up::countDown);
        up.await();
        fx(() -> { Stage s = new Stage(); new SudokuApplication().start(s); scene = s.getScene(); return null; });
        Thread.sleep(4300);
        String before = fx(TimerCheck::timer);
        String immediately = fx(() -> {
            ((MenuButton) scene.lookup("#newGameBtn")).getItems().get(1).fire();   // "Easy"
            return timer();
        });
        Thread.sleep(1300);
        String later = fx(TimerCheck::timer);
        System.out.println("before New Game: " + before);
        System.out.println("immediately after New Game: " + immediately);
        System.out.println("1.3 s after New Game: " + later);
        Platform.exit();
        System.exit(0);
    }
}
