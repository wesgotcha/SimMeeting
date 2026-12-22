package com.simmeeting.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.text.JTextComponent;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * 这组轻量自绘 Swing 组件统一了卡片、按钮、输入框、头像和进度条的样式，不依赖第三方 UI 库。
 */
public final class UiComponents {
    private UiComponents() {
    }

    public static class RoundedPanel extends JPanel {
        private Color fillColor;
        private Color borderColor;
        private int arc;
        private float borderWidth = 1f;

        public RoundedPanel(LayoutManager layout, Color fillColor, Color borderColor, int arc) {
            super(layout);
            this.fillColor = fillColor;
            this.borderColor = borderColor;
            this.arc = arc;
            setOpaque(false);
        }

        public void setFillColor(Color fillColor) {
            this.fillColor = fillColor;
            repaint();
        }

        public void setBorderColor(Color borderColor) {
            this.borderColor = borderColor;
            repaint();
        }

        public void setBorderWidth(float borderWidth) {
            this.borderWidth = borderWidth;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (fillColor != null) {
                g2.setColor(fillColor);
                g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            }
            if (borderColor != null && borderWidth > 0) {
                g2.setStroke(new BasicStroke(borderWidth));
                g2.setColor(borderColor);
                int inset = borderWidth > 1 ? 1 : 0;
                g2.drawRoundRect(inset, inset, w - 1 - inset * 2, h - 1 - inset * 2, arc, arc);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public static class PillLabel extends JLabel {
        private final Color fill;
        private final Color textColor;
        private final int arc;

        public PillLabel(String text, Color fill, Color textColor, int fontSize, boolean bold) {
            super(text);
            this.fill = fill;
            this.textColor = textColor;
            this.arc = 40;
            setOpaque(false);
            setForeground(textColor);
            setFont(Theme.font(fontSize, bold ? Font.BOLD : Font.PLAIN));
            setBorder(BorderFactory.createEmptyBorder(4, 11, 4, 11));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }
    }

    public enum ButtonKind {
        PRIMARY, SECONDARY, DANGER, GHOST, GHOST_LIGHT, SIDEBAR
    }

    public static class AppButton extends JButton {
        private final ButtonKind kind;
        private boolean active;
        private int arc = 12;

        public AppButton(String text, ButtonKind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setRolloverEnabled(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(Theme.font(14, Font.BOLD));
            setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
            setPreferredSize(new Dimension(Math.max(96, getPreferredSize().width), 40));
        }

        public AppButton compact() {
            setFont(Theme.font(12, Font.BOLD));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            setPreferredSize(new Dimension(Math.max(70, getPreferredSize().width), 32));
            return this;
        }

        public void setActive(boolean active) {
            this.active = active;
            repaint();
        }

        public void setArc(int arc) {
            this.arc = arc;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean enabled = isEnabled();
            boolean rollover = getModel().isRollover();
            boolean pressed = getModel().isPressed();
            Color bg = null;
            Color fg = Theme.INK;
            Color border = null;
            switch (kind) {
                case PRIMARY -> {
                    bg = pressed ? Theme.PRIMARY_PRESSED : rollover ? Theme.PRIMARY_HOVER : Theme.PRIMARY;
                    fg = Color.WHITE;
                    if (!enabled) {
                        bg = new Color(0xAEBBB5);
                        fg = new Color(0xF2F5F3);
                    }
                }
                case SECONDARY -> {
                    bg = pressed ? new Color(0xECEDE7) : rollover ? Theme.SURFACE_ALT : Theme.SURFACE;
                    fg = Theme.INK;
                    border = rollover ? new Color(0xC8CEC8) : Theme.BORDER;
                    if (!enabled) {
                        bg = Theme.SURFACE_ALT;
                        fg = Theme.MUTED;
                    }
                }
                case DANGER -> {
                    bg = pressed ? new Color(0xF3D5D1) : rollover ? new Color(0xF8DFDC) : Theme.DANGER_BG;
                    fg = Theme.DANGER;
                    border = Theme.DANGER_BORDER;
                    if (!enabled) {
                        bg = Theme.SURFACE_ALT;
                        fg = Theme.MUTED;
                        border = Theme.BORDER;
                    }
                }
                case GHOST -> {
                    bg = pressed ? Theme.PRIMARY_LIGHT : rollover ? new Color(0xEFF5F1) : null;
                    fg = Theme.PRIMARY;
                    if (!enabled) {
                        fg = Theme.MUTED;
                    }
                }
                case GHOST_LIGHT -> {
                    bg = rollover ? new Color(0xFFFFFF) : null;
                    fg = Theme.PRIMARY;
                }
                case SIDEBAR -> {
                    if (!enabled) {
                        fg = new Color(0x678077);
                    } else if (active) {
                        bg = Theme.SIDEBAR_ACTIVE;
                        fg = Color.WHITE;
                    } else {
                        bg = rollover ? Theme.SIDEBAR_HOVER : null;
                        fg = Theme.SIDEBAR_MUTED;
                    }
                }
            }
            if (bg != null) {
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, w, h, arc, arc);
            }
            if (border != null) {
                g2.setColor(border);
                g2.drawRoundRect(0, 0, w - 1, h - 1, arc, arc);
            }
            String text = getText();
            if (text != null && !text.isEmpty()) {
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(fg);
                int tx = (w - fm.stringWidth(text)) / 2;
                int ty = (h - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(text, Math.max(4, tx), ty);
            }
            g2.dispose();
        }
    }

    public static class AvatarLabel extends JLabel {
        private final Color color;
        private final String initial;
        private final int size;

        public AvatarLabel(String name, Color color, int size) {
            this.color = color;
            this.initial = initialOf(name);
            this.size = size;
            setOpaque(false);
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
            setMaximumSize(new Dimension(size, size));
        }

        private static String initialOf(String name) {
            if (name == null || name.isBlank()) {
                return "?";
            }
            String trimmed = name.trim();
            return trimmed.substring(0, 1).toUpperCase();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fillOval(0, 0, size, size);
            g2.setColor(Color.WHITE);
            g2.setFont(Theme.font((int) (size * 0.42), Font.BOLD));
            FontMetrics fm = g2.getFontMetrics();
            int tx = (size - fm.stringWidth(initial)) / 2;
            int ty = (size - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(initial, tx, ty);
            g2.dispose();
        }
    }

    public static class RoundedProgressBar extends JComponent {
        private double progress;

        public RoundedProgressBar() {
            setPreferredSize(new Dimension(210, 8));
            setMinimumSize(new Dimension(120, 8));
            setMaximumSize(new Dimension(300, 8));
            setOpaque(false);
        }

        public void setProgress(double progress) {
            this.progress = Math.max(0, Math.min(1, progress));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(new Color(0xE2E7E2));
            g2.fillRoundRect(0, 0, w, h, h, h);
            int fillWidth = (int) Math.round(w * progress);
            if (fillWidth > 0) {
                g2.setColor(Theme.PRIMARY);
                g2.fillRoundRect(0, 0, Math.max(h, fillWidth), h, h, h);
            }
            g2.dispose();
        }
    }

    public static JTextArea readOnlyTextArea(String text) {
        JTextArea area = new JTextArea(text);
        area.setEditable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Theme.font(14, Font.PLAIN));
        area.setForeground(Theme.INK);
        area.setBorder(BorderFactory.createEmptyBorder());
        return area;
    }

    /**
     * 给文本框/密码框套上圆角边框，并在获得焦点时高亮。
     */
    public static RoundedPanel wrapInput(JTextComponent field, int height) {
        RoundedPanel wrapper = new RoundedPanel(new BorderLayout(), Theme.SURFACE, Theme.BORDER, 10);
        wrapper.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
        wrapper.setPreferredSize(new Dimension(320, height));
        wrapper.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        field.setOpaque(false);
        field.setBorder(BorderFactory.createEmptyBorder());
        field.setFont(Theme.font(14, Font.PLAIN));
        field.setForeground(Theme.INK);
        field.setCaretColor(Theme.PRIMARY);
        if (field instanceof JTextField textField) {
            textField.setSelectionColor(Theme.PRIMARY_LIGHT);
            textField.setSelectedTextColor(Theme.INK);
        }
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                wrapper.setBorderColor(Theme.PRIMARY);
                wrapper.setBorderWidth(1.5f);
            }

            @Override
            public void focusLost(FocusEvent e) {
                wrapper.setBorderColor(Theme.BORDER);
                wrapper.setBorderWidth(1f);
            }
        });
        wrapper.add(field, BorderLayout.CENTER);
        return wrapper;
    }

    public static JLabel htmlLabel(String html) {
        JLabel label = new JLabel(html);
        label.setVerticalAlignment(JLabel.TOP);
        label.setForeground(Theme.INK);
        return label;
    }
}
