package com.simmeeting.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 统一视觉规范：暖纸色背景、深绿色主色、清晰的层级与中文字体回退。
 */
public final class Theme {
    public static final Color BG = new Color(0xF3F1EA);
    public static final Color SURFACE = Color.WHITE;
    public static final Color SURFACE_ALT = new Color(0xFAF9F5);
    public static final Color INK = new Color(0x17231E);
    public static final Color INK_SOFT = new Color(0x33423B);
    public static final Color MUTED = new Color(0x66746E);
    public static final Color BORDER = new Color(0xE0E3DC);
    public static final Color PRIMARY = new Color(0x1C5D4A);
    public static final Color PRIMARY_HOVER = new Color(0x164C3C);
    public static final Color PRIMARY_PRESSED = new Color(0x0F3B2E);
    public static final Color PRIMARY_LIGHT = new Color(0xE7F1ED);
    public static final Color ACCENT = new Color(0xC96A32);
    public static final Color ACCENT_LIGHT = new Color(0xFBEEE4);
    public static final Color DANGER = new Color(0xB83A2E);
    public static final Color DANGER_BG = new Color(0xFBE9E6);
    public static final Color DANGER_BORDER = new Color(0xEFC5BF);
    public static final Color WARN = new Color(0x9A5B13);
    public static final Color WARN_BG = new Color(0xFDF3DE);
    public static final Color SUCCESS = new Color(0x1F7A5A);
    public static final Color SIDEBAR = new Color(0x10261F);
    public static final Color SIDEBAR_HOVER = new Color(0x1A3A2F);
    public static final Color SIDEBAR_ACTIVE = new Color(0x1E4A3B);
    public static final Color SIDEBAR_TEXT = new Color(0xEAF2EE);
    public static final Color SIDEBAR_MUTED = new Color(0x9DB5AB);
    public static final Color CHAT_BG = new Color(0xEFEEE7);
    public static final Color USER_BUBBLE = new Color(0x1C5D4A);

    private static final String FONT_FAMILY = resolveFontFamily();

    private Theme() {
    }

    public static Font font(int size, int style) {
        return new Font(FONT_FAMILY, style, size);
    }

    private static String resolveFontFamily() {
        try {
            Set<String> available = new HashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            for (String candidate : new String[]{"Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC",
                    "Noto Sans CJK SC", "Source Han Sans SC", "WenQuanYi Micro Hei", "SimHei"}) {
                if (available.contains(candidate)) {
                    return candidate;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return Font.SANS_SERIF;
    }

    public static void install() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // 使用默认 LookAndFeel
        }
        Font body = font(14, Font.PLAIN);
        UIManager.put("Label.font", body);
        UIManager.put("Button.font", body);
        UIManager.put("TextArea.font", body);
        UIManager.put("TextField.font", body);
        UIManager.put("PasswordField.font", body);
        UIManager.put("ComboBox.font", body);
        UIManager.put("CheckBox.font", body);
        UIManager.put("OptionPane.messageFont", body);
        UIManager.put("OptionPane.buttonFont", body);
        UIManager.put("ToolTip.font", font(12, Font.PLAIN));
    }

    public static void styleScrollPane(JScrollPane scroll, Color background) {
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(background);
        scroll.setBackground(background);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getHorizontalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setOpaque(false);
        scroll.getHorizontalScrollBar().setOpaque(false);
        scroll.getVerticalScrollBar().setUI(new ThinScrollBarUI());
        scroll.getHorizontalScrollBar().setUI(new ThinScrollBarUI());
    }

    private static final class ThinScrollBarUI extends BasicScrollBarUI {
        @Override
        protected void configureScrollBarColors() {
            thumbColor = new Color(0xBFC8C2);
            trackColor = new Color(0, 0, 0, 0);
        }

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return zeroButton();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return zeroButton();
        }

        private static JButton zeroButton() {
            JButton button = new JButton();
            Dimension zero = new Dimension(0, 0);
            button.setPreferredSize(zero);
            button.setMinimumSize(zero);
            button.setMaximumSize(zero);
            button.setFocusable(false);
            return button;
        }

        @Override
        protected void paintTrack(Graphics g, javax.swing.JComponent c, Rectangle trackBounds) {
            // 透明轨道
        }

        @Override
        protected void paintThumb(Graphics g, javax.swing.JComponent c, Rectangle thumbBounds) {
            if (thumbBounds.isEmpty() || !scrollbar.isEnabled()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(0xB8C2BC));
            int width = Math.max(6, thumbBounds.width - 4);
            int x = thumbBounds.x + (thumbBounds.width - width) / 2;
            g2.fillRoundRect(x, thumbBounds.y + 2, width, Math.max(8, thumbBounds.height - 4), width, width);
            g2.dispose();
        }
    }
}
