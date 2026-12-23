package formulagen;

import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

// панель предпросмотра слева: нарисованная формула (JLatexMath), под ней
// подпись с её линейной записью. пока описание не разбирается прежняя формула
// остаётся но бледнеет. кегль растёт вместе с масштабом окна
public class PreviewPanel extends Pane {

    // кегль формулы при масштабе 100%; длинная формула уменьшается чтоб влезть в панель
    private static final float FORMULA_SIZE = 34f;
    private static final float CAPTION_SIZE = 12f;
    // поля панели и отступ подписи от формулы
    private static final int PAD = 12;

    private final ImageView picture = new ImageView();
    private final Text captionText = new Text();
    private final TextFlow captionBox = new TextFlow(captionText);
    private final Label notice = new Label();
    // LaTeX последней показанной формулы — по нему она перерисовывается при смене масштаба или темы
    private String latex = "";
    private String caption = "";
    // логический размер картинки формулы (кегль с учётом масштаба)
    private double imageWidth;
    private double imageHeight;
    private boolean stale;
    // масштаб: 1 — 100%
    private double scale = 1;

    public PreviewPanel() {
        getStyleClass().add("preview");
        picture.setSmooth(true);
        notice.getStyleClass().add("caption"); // пишется цветом подписи
        getChildren().addAll(picture, captionBox, notice);
        setPrefSize(340, 220);
    }

    // показывает формулу; linear — подпись под ней
    public void showFormula(Ast.Row formula, String linear) {
        latex = LatexGen.toLatex(formula);
        caption = linear;
        stale = false;
        render();
    }

    // масштаб формулы (1 — 100%): формула и подпись перерисовываются крупнее или мельче
    public void setScale(double value) {
        if (value == scale) return;
        scale = value;
        render();
    }

    // бумага и формула — цвета текущей темы
    void refreshTheme() {
        render();
    }

    // описание перестало разбираться: формула остаётся но бледнеет
    public void markStale() {
        stale = true;
        render();
    }

    // убирает формулу и подпись
    public void clear() {
        latex = "";
        caption = "";
        render();
    }

    // линейная запись из подписи
    public String getCaptionText() {
        return caption;
    }

    // кегль формулы с учётом масштаба
    float formulaSize() {
        return (float) (FORMULA_SIZE * scale);
    }

    private void render() {
        picture.setImage(null);
        notice.setText("");
        if (!latex.isBlank()) {
            try {
                javafx.scene.image.Image image =
                        FormulaImage.screen(latex, formulaSize(), stale ? Theme.staleInk() : Theme.ink());
                picture.setImage(image);
                imageWidth = image.getWidth() / FormulaImage.SHARP;
                imageHeight = image.getHeight() / FormulaImage.SHARP;
            } catch (RuntimeException e) {
                notice.setText("Эту формулу не удалось нарисовать"); // подпись остаётся
            }
        }
        captionText.setFont(Font.font("Arial", CAPTION_SIZE * scale));
        captionText.setText(caption);
        requestLayout();
    }

    // высота полосы подписи при данной ширине панели
    int captionHeight(int panelWidth) {
        if (caption.isBlank()) return 0;
        return (int) Math.ceil(captionBox.prefHeight(Math.max(1, panelWidth - 2 * PAD)) + PAD);
    }

    @Override
    protected void layoutChildren() {
        double width = getWidth();
        double capHeight = captionHeight((int) width);
        double capWidth = Math.max(1, width - 2 * PAD);
        captionBox.resize(capWidth, Math.max(0, capHeight - PAD));
        captionBox.relocate(PAD, getHeight() - capHeight + PAD / 2);
        notice.relocate(PAD, PAD);
        double areaHeight = getHeight() - capHeight;
        if (picture.getImage() == null) return;
        // длинная формула уменьшается чтоб влезть в панель
        double fit = Math.max(0.05, Math.min(1d,
                Math.min(capWidth / imageWidth, (areaHeight - 2 * PAD) / imageHeight)));
        double w = imageWidth * fit;
        double h = imageHeight * fit;
        picture.setFitWidth(w);
        picture.setFitHeight(h);
        picture.relocate(Math.max(PAD, (width - w) / 2), Math.max(PAD, (areaHeight - h) / 2));
    }
}
