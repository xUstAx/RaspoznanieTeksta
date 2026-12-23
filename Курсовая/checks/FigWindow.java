package formulagen;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

// снимки окна программы для пояснительной записки. окно на пару секунд
// показывается настоящим (чтоб раскладка была как у пользователя), сцена
// снимается в память в двойном размере — никаких скриншотов экрана
//
// screen_01_window — окно целиком, русский текст, светлая тема
// screen_03_dark  — тёмная тема, режим синтаксиса
// screen_04_blocks — полотно блоков (обрезано по содержимому)
// screen_08_preview — панель предпросмотра
// screen_09_gauss  — формула, нарисованная JLatexMath крупно
// screen_10_png    — файл PNG, какой пишет кнопка «Сохранить PNG»
// ribbon_tiles     — плитки ленты (наведение, нажатие), значки, пресеты
//
// запуск из корня проекта (нужны target/classes и target/libs):
//   java -cp "target/figbuild;target/classes;target/libs/*" formulagen.FigWindow <каталог>
public class FigWindow {
    // запас чёткости выходного файла: рисунок в двойном размере
    private static final int SCALE = 2;
    private static final String QUADRATIC = "дробь числитель минус бэ ± корень из бэ в квадрате минус 4ac знаменатель 2a";

    static Path out;
    static PrintWriter log;

    public static void main(String[] args) throws Exception {
        java.awt.Toolkit.getDefaultToolkit();
        out = Path.of(args[0]);
        Files.createDirectories(out);
        log = new PrintWriter(Files.newBufferedWriter(out.resolve("figwindow_log.txt"), StandardCharsets.UTF_8));
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(60000);
            } catch (InterruptedException ignored) {
                return;
            }
            log.println("HANG: окно не закрылось за минуту");
            log.close();
            System.exit(7);
        });
        watchdog.setDaemon(true);
        watchdog.start();
        Application.launch(FigWindow.App.class, args);
    }

    static void later(double seconds, Runnable action) {
        PauseTransition pause = new PauseTransition(Duration.seconds(seconds));
        pause.setOnFinished(e -> action.run());
        pause.play();
    }

    static SnapshotParameters scaled(double scale) {
        SnapshotParameters parameters = new SnapshotParameters();
        parameters.setTransform(new Scale(scale, scale));
        return parameters;
    }

    static Image shot(Node node, double scale) {
        return node.snapshot(scaled(scale), null);
    }



    // кадр в PNG: opaque — на непрозрачном фоне (RGB), иначе прозрачный (ARGB)
    static void save(Image image, String name, boolean opaque) throws Exception {
        save(image, name, opaque, null);
    }

    // то же с обрезкой: рамка вокруг пикселей отличных от фона (фон — цвет левого верхнего угла)
    static void save(Image image, String name, boolean opaque, Integer margin) throws Exception {
        int w = (int) image.getWidth(), h = (int) image.getHeight();
        int[] pixels = new int[w * h];
        image.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
        BufferedImage buffered = new BufferedImage(w, h, opaque ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
        buffered.setRGB(0, 0, w, h, pixels, 0, w);
        if (margin != null) {
            int background = buffered.getRGB(0, 0);
            int left = w, top = h, right = -1, bottom = -1;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (Math.abs(buffered.getRGB(x, y) - background) > 0x030303) {
                        left = Math.min(left, x);
                        top = Math.min(top, y);
                        right = Math.max(right, x);
                        bottom = Math.max(bottom, y);
                    }
                }
            }
            left = Math.max(0, left - margin);
            top = Math.max(0, top - margin);
            right = Math.min(w - 1, right + margin);
            bottom = Math.min(h - 1, bottom + margin);
            buffered = buffered.getSubimage(left, top, right - left + 1, bottom - top + 1);
        }
        ImageIO.write(buffered, "png", out.resolve(name).toFile());
        log.println("снимок " + name + " " + buffered.getWidth() + "x" + buffered.getHeight());
    }

    // плитки ленты, значки и образцы пресетов — как их рисует программа
    static Image ribbonFigure() {
        Ribbon ribbon = new Ribbon();
        String[] groups = {"Дробь", "Корень", "Интеграл", "Крупный оператор", "Скобка", "Матрица"};
        HBox row1 = new HBox(10);
        row1.setAlignment(Pos.TOP_LEFT);
        for (int i = 0; i < groups.length; i++) {
            TileButton tile = ribbon.tile(groups[i]);
            if (i == 1) tile.setStyle("-fx-background-color: -tile-hover;"); // подложка как при наведении
            if (i == 2) tile.pseudoClassStateChanged(PseudoClass.getPseudoClass("pressed"), true);
            row1.getChildren().add(tile);
        }
        HBox row2 = new HBox(10);
        row2.setAlignment(Pos.CENTER_LEFT);
        row2.getChildren().addAll(Icons.gear(22).view(), Icons.paste().view(), Icons.openWord().view(),
                Icons.copyText().view(), Icons.more().view());
        Pane gap = new Pane();
        gap.setPrefWidth(2);
        row2.getChildren().add(gap);
        for (Theme.Preset preset : Theme.PRESETS) {
            Node swatch = Icons.swatch(preset, 20).view();
            HBox.setMargin(swatch, new javafx.geometry.Insets(0, 0, 0, 4));
            row2.getChildren().add(swatch);
        }
        // исходные картинки двух значков в три раза крупнее, без сглаживания — виден запас чёткости
        HBox row3 = new HBox(24);
        row3.setAlignment(Pos.CENTER_LEFT);
        ImageView gear = raw(Icons.gear(22));
        ImageView word = raw(Icons.openWord());
        row3.getChildren().addAll(gear, word);
        VBox rows = new VBox(18, row1, row2, row3);
        rows.setPadding(new javafx.geometry.Insets(10));
        StackPane root = new StackPane(rows);
        root.setStyle(Theme.style() + " -fx-background-color: -bg; -fx-border-color: -border;");
        Scene scene = new Scene(root);
        scene.getStylesheets().add(Main.css());
        for (int pass = 0; pass < 4; pass++) {
            root.resize(root.prefWidth(-1), root.prefHeight(-1));
            root.applyCss();
            force(root);
        }
        root.resize(root.prefWidth(-1), root.prefHeight(-1));
        root.layout();
        return shot(root, SCALE);
    }

    private static ImageView raw(Icons.Picture picture) {
        ImageView view = new ImageView(picture.raw());
        view.setFitWidth(picture.raw().getWidth() * 3);
        view.setFitHeight(picture.raw().getHeight() * 3);
        view.setSmooth(false);
        return view;
    }

    private static void force(Parent parent) {
        parent.requestLayout();
        parent.layout();
        for (Node child : parent.getChildrenUnmodifiable()) {
            if (child instanceof Parent p) force(p);
        }
    }

    public static final class App extends Application {
        private Main main;
        private Theme.Preset userPreset;
        private double userZoom;

        @Override
        public void start(Stage stage) {
            try {
                userPreset = Theme.current();
                userZoom = Theme.zoom();
                main = new Main(false);
                main.show(stage);
                stage.toBack();
                later(3, () -> step1());
            } catch (Throwable t) {
                fail(t);
            }
        }

        // светлая тема, русский текст: окно, блоки и предпросмотр
        void step1() {
            try {
                Theme.apply(Theme.DEFAULT, false);
                main.setZoom(1.0, false);
                main.mode.getSelectionModel().select(1);
                main.input.setText(QUADRATIC);
                later(1.0, () -> {
                    try {
                        save(shot(main.root, SCALE), "screen_01_window.png", true);
                        save(shot((Node) main.blocks.getContent(), SCALE), "screen_04_blocks.png", true, 10);
                        save(shot(main.preview, SCALE), "screen_08_preview.png", true);
                        step2();
                    } catch (Throwable t) {
                        fail(t);
                    }
                });
            } catch (Throwable t) {
                fail(t);
            }
        }

        // тёмная тема и режим синтаксиса; затем рисунки без окна
        void step2() {
            try {
                Theme.apply(Theme.PRESETS.stream().filter(p -> p.name().equals("Тёмный")).findFirst().orElseThrow(), false);
                main.mode.getSelectionModel().select(0);
                main.input.setText("frac{-b pm sqrt{b^2 - 4ac}}{2a}");
                later(1.0, () -> {
                    try {
                        save(shot(main.root, SCALE), "screen_03_dark.png", true);
                        Theme.apply(Theme.DEFAULT, false);
                        save(ribbonFigure(), "ribbon_tiles.png", true);
                        BufferedImage gauss = FormulaImage.render("sum_{i=1}^{n} i = frac{n(n+1)}{2}", 160f, java.awt.Color.BLACK);
                        ImageIO.write(gauss, "png", out.resolve("screen_09_gauss.png").toFile());
                        log.println("снимок screen_09_gauss.png " + gauss.getWidth() + "x" + gauss.getHeight());
                        // файл PNG тем же путём, что и кнопка «Сохранить PNG» (с блоком pHYs)
                        ImageExport.savePng(FormulaGenerator.parse("frac{-b pm sqrt{b^2 - 4ac}}{2a}"),
                                out.resolve("screen_10_png.png").toFile());
                        log.println("файл screen_10_png.png записан как кнопкой «Сохранить PNG»");
                        main.setZoom(userZoom, false);
                        Theme.apply(userPreset, false);
                        log.println("DONE");
                        log.close();
                        System.exit(0);
                    } catch (Throwable t) {
                        fail(t);
                    }
                });
            } catch (Throwable t) {
                fail(t);
            }
        }
    }

    static void fail(Throwable t) {
        log.println("ERROR " + t);
        for (StackTraceElement e : t.getStackTrace()) log.println("   " + e);
        log.close();
        System.exit(3);
    }
}
