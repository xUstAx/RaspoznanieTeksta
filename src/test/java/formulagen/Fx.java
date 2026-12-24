package formulagen;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.Region;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;
import java.util.function.Supplier;

// прогоны JavaFX без экрана: всё что трогает интерфейс делается в потоке JavaFX,
// тулкит стартует один раз на JVM. сцену никто не показывает — её раскладывают
// вручную и читают размеры узлов
final class Fx {

    private static boolean started;

    private Fx() {}

    // выполняет код в потоке JavaFX и ждёт конца; ошибку проверки пробрасывает дальше
    static void run(Runnable body) {
        get(() -> {
            body.run();
            return null;
        });
    }

    // то же с результатом
    static <T> T get(Supplier<T> body) {
        if (Platform.isFxApplicationThread()) return body.get();
        start();
        FutureTask<T> task = new FutureTask<>(body::get);
        Platform.runLater(task);
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException error) throw error;
            if (e.getCause() instanceof Error error) throw error;
            throw new RuntimeException(e.getCause());
        }
    }

    private static synchronized void start() {
        if (started) return;
        java.awt.Toolkit.getDefaultToolkit(); // как в main(): AWT запускается раньше JavaFX
        Platform.startup(() -> {});
        Platform.setImplicitExit(false);
        started = true;
    }

    // сцена с оформлением программы, но без окна
    static Scene scene(Region root, double width, double height) {
        Scene scene = new Scene(root, width, height);
        scene.getStylesheets().add(Main.css());
        root.setStyle(Theme.style());
        place(scene);
        return scene;
    }

    // панель всплывающего окна (у неё нет своей сцены): раскладывается по собственному размеру
    static void fit(Parent panel) {
        Scene scene = new Scene(panel);
        scene.getStylesheets().add(Main.css());
        panel.setStyle(Theme.style());
        for (int pass = 0; pass < 4; pass++) {
            panel.resize(panel.prefWidth(-1), panel.prefHeight(-1));
            panel.applyCss();
            force(panel);
        }
    }

    // полная раскладка сцены без экрана: стили и несколько принудительных проходов
    static void place(Scene scene) {
        Parent root = scene.getRoot();
        for (int pass = 0; pass < 4; pass++) {
            root.resize(scene.getWidth(), scene.getHeight());
            root.applyCss();
            force(root);
        }
    }

    private static void force(Parent parent) {
        parent.requestLayout();
        parent.layout();
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (child instanceof Parent p) force(p);
        }
    }

    // положение и размер узла в координатах сцены
    static Bounds at(Node node) {
        return node.localToScene(node.getLayoutBounds());
    }

    // все узлы под root (включая его самого) подходящие под условие, в порядке обхода дерева
    static List<Node> all(Node root, Predicate<Node> test) {
        List<Node> out = new ArrayList<>();
        collect(root, test, out);
        return out;
    }

    private static void collect(Node node, Predicate<Node> test, List<Node> out) {
        if (test.test(node)) out.add(node);
        if (node instanceof Parent p) {
            for (Node child : p.getChildrenUnmodifiable()) collect(child, test, out);
        }
    }
}
