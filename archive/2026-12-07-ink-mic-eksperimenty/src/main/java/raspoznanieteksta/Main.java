package raspoznanieteksta;

import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.SwingUtilities;
import java.awt.Font;

public class Main {
    public static void main(String[] args) {
        FlatLightLaf.setup();
        UIManager.put("defaultFont", new Font("Segoe UI", Font.PLAIN, 13));
        // крупный результат формулы набран шрифтом для математики
        UIManager.put("Formula.resultFont", new Font("Cambria Math", Font.BOLD, 22));
        UIManager.put("Component.arc", 8);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Panel.arc", 12);
        UIManager.put("Button.arc", 8);
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 12);
        SwingUtilities.invokeLater(() -> {
            UIManager.getDefaults().put("SplitPane.dividerSize", 0);
            MainFrame frame = new MainFrame();
            applyWindowTweaks(frame);
            frame.setVisible(true);
        });
    }

    private static void applyWindowTweaks(MainFrame frame) {
        frame.getRootPane().setBorder(
                BorderFactory.createEmptyBorder(0, 0, 0, 0));
    }
}
