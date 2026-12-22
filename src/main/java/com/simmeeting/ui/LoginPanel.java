package com.simmeeting.ui;

import com.simmeeting.exception.TeamSimException;
import com.simmeeting.model.User;
import com.simmeeting.service.AppServices;
import com.simmeeting.service.AuthService;
import com.simmeeting.ui.UiComponents.AppButton;
import com.simmeeting.ui.UiComponents.ButtonKind;
import com.simmeeting.ui.UiComponents.RoundedPanel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;
import java.util.function.Consumer;

/**
 * 登录 / 注册页面：左侧品牌与项目背景，右侧表单。
 */
public class LoginPanel extends JPanel {
    private final AppServices services;
    private final Consumer<User> onLoggedIn;

    private final JTextField usernameField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();
    private final JPasswordField confirmField = new JPasswordField();
    private final JPanel confirmGroup = new JPanel();
    private final JLabel titleLabel = new JLabel();
    private final JLabel subtitleLabel = new JLabel();
    private final JLabel errorLabel = new JLabel(" ");
    private final JPanel tabsPanel = new JPanel();
    private final AppButton submitButton = new AppButton("登录", ButtonKind.PRIMARY);
    private boolean registerMode;

    public LoginPanel(AppServices services, Consumer<User> onLoggedIn) {
        this.services = services;
        this.onLoggedIn = onLoggedIn;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        add(new BrandArtPanel(), BorderLayout.WEST);
        add(buildFormArea(), BorderLayout.CENTER);
        refreshMode();
    }

    private Component buildFormArea() {
        JPanel wrapper = new JPanel(new GridBagLayout());
        wrapper.setBackground(Theme.BG);

        JPanel card = new JPanel();
        card.setOpaque(false);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));

        tabsPanel.setOpaque(false);
        tabsPanel.setLayout(new BoxLayout(tabsPanel, BoxLayout.X_AXIS));
        tabsPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        tabsPanel.setMaximumSize(new Dimension(360, 38));
        card.add(tabsPanel);
        card.add(Box.createVerticalStrut(26));

        titleLabel.setFont(Theme.font(26, Font.BOLD));
        titleLabel.setForeground(Theme.INK);
        titleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(titleLabel);
        card.add(Box.createVerticalStrut(8));

        subtitleLabel.setFont(Theme.font(13, Font.PLAIN));
        subtitleLabel.setForeground(Theme.MUTED);
        subtitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(subtitleLabel);
        card.add(Box.createVerticalStrut(24));

        card.add(formGroup("用户名", UiComponents.wrapInput(usernameField, 44)));
        card.add(Box.createVerticalStrut(14));
        card.add(formGroup("密码", UiComponents.wrapInput(passwordField, 44)));
        card.add(Box.createVerticalStrut(14));

        confirmGroup.setOpaque(false);
        confirmGroup.setLayout(new BoxLayout(confirmGroup, BoxLayout.Y_AXIS));
        confirmGroup.setAlignmentX(Component.LEFT_ALIGNMENT);
        confirmGroup.add(formGroup("确认密码", UiComponents.wrapInput(confirmField, 44)));
        confirmGroup.setMaximumSize(new Dimension(360, 72));
        card.add(confirmGroup);
        card.add(Box.createVerticalStrut(6));

        errorLabel.setFont(Theme.font(13, Font.PLAIN));
        errorLabel.setForeground(Theme.DANGER);
        errorLabel.setVerticalAlignment(JLabel.TOP);
        errorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        errorLabel.setPreferredSize(new Dimension(360, 46));
        errorLabel.setMaximumSize(new Dimension(360, 46));
        card.add(errorLabel);

        submitButton.setAlignmentX(Component.LEFT_ALIGNMENT);
        submitButton.setPreferredSize(new Dimension(360, 46));
        submitButton.setMaximumSize(new Dimension(360, 46));
        submitButton.setFont(Theme.font(15, Font.BOLD));
        submitButton.addActionListener(e -> submit());
        card.add(submitButton);
        card.add(Box.createVerticalStrut(18));

        RoundedPanel demoBox = new RoundedPanel(new BorderLayout(10, 0), Theme.PRIMARY_LIGHT, null, 12);
        demoBox.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 10));
        demoBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        demoBox.setPreferredSize(new Dimension(360, 54));
        demoBox.setMaximumSize(new Dimension(360, 54));
        JLabel demoText = new JLabel("<html><span style='color:#1C5D4A; font-weight:bold;'>演示账号</span>"
                + "&nbsp;&nbsp;demo / Java@2026</html>");
        demoText.setFont(Theme.font(13, Font.PLAIN));
        demoBox.add(demoText, BorderLayout.CENTER);
        AppButton fillButton = new AppButton("一键填入", ButtonKind.GHOST);
        fillButton.compact();
        fillButton.addActionListener(e -> fillDemo());
        demoBox.add(fillButton, BorderLayout.EAST);
        card.add(demoBox);
        card.add(Box.createVerticalStrut(16));

        JLabel rule = new JLabel("<html>密码至少 8 位且同时包含字母和数字；密码以 PBKDF2 加盐哈希保存，不存明文。</html>");
        rule.setFont(Theme.font(12, Font.PLAIN));
        rule.setForeground(Theme.MUTED);
        rule.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(rule);

        wrapper.add(card);
        return wrapper;
    }

    private JPanel formGroup(String labelText, JPanel inputWrapper) {
        JPanel group = new JPanel();
        group.setOpaque(false);
        group.setLayout(new BoxLayout(group, BoxLayout.Y_AXIS));
        group.setAlignmentX(Component.LEFT_ALIGNMENT);
        group.setMaximumSize(new Dimension(360, 68));
        JLabel label = new JLabel(labelText);
        label.setFont(Theme.font(13, Font.BOLD));
        label.setForeground(Theme.INK_SOFT);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        inputWrapper.setAlignmentX(Component.LEFT_ALIGNMENT);
        inputWrapper.setPreferredSize(new Dimension(360, 44));
        inputWrapper.setMaximumSize(new Dimension(360, 44));
        group.add(label);
        group.add(Box.createVerticalStrut(6));
        group.add(inputWrapper);
        return group;
    }

    private void refreshMode() {
        tabsPanel.removeAll();
        AppButton loginTab = new AppButton("登录", registerMode ? ButtonKind.SECONDARY : ButtonKind.PRIMARY);
        loginTab.setPreferredSize(new Dimension(96, 34));
        loginTab.setMaximumSize(new Dimension(96, 34));
        loginTab.addActionListener(e -> {
            registerMode = false;
            refreshMode();
        });
        AppButton registerTab = new AppButton("注册", registerMode ? ButtonKind.PRIMARY : ButtonKind.SECONDARY);
        registerTab.setPreferredSize(new Dimension(96, 34));
        registerTab.setMaximumSize(new Dimension(96, 34));
        registerTab.addActionListener(e -> {
            registerMode = true;
            refreshMode();
        });
        tabsPanel.add(loginTab);
        tabsPanel.add(Box.createHorizontalStrut(8));
        tabsPanel.add(registerTab);
        tabsPanel.add(Box.createHorizontalGlue());

        titleLabel.setText(registerMode ? "创建你的账号" : "欢迎回来");
        subtitleLabel.setText(registerMode
                ? "注册后即可选择团队角色，进入 CampusTrade v1.0 模拟会议。"
                : "登录后选择一位团队角色，其余 6 位由 AI 扮演。");
        confirmGroup.setVisible(registerMode);
        submitButton.setText(registerMode ? "注册并进入" : "登录");
        errorLabel.setText(" ");
        refreshActionListeners();
        tabsPanel.revalidate();
        tabsPanel.repaint();
        revalidate();
        repaint();
    }

    private void refreshActionListeners() {
        usernameField.setActionCommand("submit");
        passwordField.setActionCommand("submit");
        confirmField.setActionCommand("submit");
        // 避免重复监听：先清空再挂载
        for (var l : usernameField.getActionListeners()) {
            usernameField.removeActionListener(l);
        }
        for (var l : passwordField.getActionListeners()) {
            passwordField.removeActionListener(l);
        }
        for (var l : confirmField.getActionListeners()) {
            confirmField.removeActionListener(l);
        }
        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(e -> submit());
        confirmField.addActionListener(e -> submit());
    }

    private void fillDemo() {
        registerMode = false;
        refreshMode();
        usernameField.setText(AuthService.DEMO_USERNAME);
        passwordField.setText(AuthService.DEMO_PASSWORD);
        errorLabel.setText(" ");
        submitButton.requestFocusInWindow();
    }

    private void submit() {
        errorLabel.setText(" ");
        String username = usernameField.getText();
        String password = new String(passwordField.getPassword());
        try {
            User user;
            if (registerMode) {
                String confirm = new String(confirmField.getPassword());
                if (!password.equals(confirm)) {
                    setError("两次输入的密码不一致。请重新确认密码后重试（至少 8 位且包含字母和数字）。");
                    return;
                }
                user = services.authService().register(username, password);
            } else {
                user = services.authService().login(username, password);
            }
            onLoggedIn.accept(user);
        } catch (TeamSimException e) {
            setError(e.getDisplayMessage());
        } catch (RuntimeException e) {
            setError("操作未完成：发生了未预期的错误（" + e.getClass().getSimpleName()
                    + "）。请重试；若仍失败，请重启程序并检查 data 目录是否可写。");
        }
    }

    private void setError(String message) {
        errorLabel.setText(HtmlUtil.wrapHtml(HtmlUtil.escape(message), 330));
    }

    /**
     * 左侧品牌视觉：纯自绘渐变与节点装饰，避免依赖外部图片资源。
     */
    private static final class BrandArtPanel extends JPanel {
        BrandArtPanel() {
            setPreferredSize(new Dimension(470, 800));
            setMinimumSize(new Dimension(400, 600));
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, Theme.SIDEBAR, w, h, new Color(0x235A48)));
            g2.fillRect(0, 0, w, h);

            // 装饰：会议协作网络节点
            g2.setColor(new Color(255, 255, 255, 12));
            g2.fillOval(w - 190, -100, 360, 360);
            g2.fillOval(-160, h - 300, 380, 380);
            int[][] nodes = {{w - 84, 120}, {w - 46, 210}, {w - 120, 250}, {w - 66, 318}, {w - 160, 160}};
            g2.setColor(new Color(255, 255, 255, 38));
            g2.setStroke(new java.awt.BasicStroke(1.2f));
            int[] links = {0, 1, 0, 2, 1, 2, 1, 3, 2, 3, 2, 4, 0, 4};
            for (int i = 0; i < links.length; i += 2) {
                int[] a = nodes[links[i]];
                int[] b = nodes[links[i + 1]];
                g2.drawLine(a[0], a[1], b[0], b[1]);
            }
            for (int i = 0; i < nodes.length; i++) {
                g2.setColor(i % 2 == 0 ? new Color(0xE7A36F) : new Color(0x86C6AE));
                int r = i == 0 ? 11 : 7;
                g2.fillOval(nodes[i][0] - r, nodes[i][1] - r, r * 2, r * 2);
            }

            int x = 48;
            int y = 68;
            g2.setColor(new Color(255, 255, 255, 220));
            g2.setFont(Theme.font(13, Font.BOLD));
            g2.drawString("TEAM SIMULATION · JAVA EDITION", x, y);
            g2.setColor(new Color(255, 255, 255, 70));
            g2.fillRoundRect(x, y + 16, 46, 4, 4, 4);

            int titleY = Math.max(210, h / 4 + 70);
            g2.setColor(Color.WHITE);
            g2.setFont(Theme.font(42, Font.BOLD));
            g2.drawString("SimMeeting", x, titleY);
            g2.setFont(Theme.font(23, Font.BOLD));
            g2.setColor(new Color(0xE9F2EE));
            g2.drawString("软件开发团队模拟系统", x, titleY + 44);
            g2.setFont(Theme.font(14, Font.PLAIN));
            g2.setColor(new Color(0xC7DAD1));
            g2.drawString("登录 · 选择角色 · 团队会议 · 文字/语音讨论 · 保存记录", x, titleY + 84);

            String[] bullets = {
                    "7 个差异化角色，AI 不串角、不替用户发言",
                    "3 类会议模板，默认 8 轮并自动生成纪要",
                    "DeepSeek 在线 / Mock 离线双模式无缝降级",
                    "豆包流式语音识别 + 7 种音色语音合成"
            };
            int by = titleY + 132;
            g2.setFont(Theme.font(14, Font.PLAIN));
            for (String line : bullets) {
                g2.setColor(new Color(0xE7A36F));
                g2.fillOval(x, by - 7, 6, 6);
                g2.setColor(new Color(0xDDECE5));
                g2.drawString(line, x + 18, by);
                by += 30;
            }

            int cardY = h - 190;
            int cardW = Math.min(w - 96, 374);
            g2.setColor(new Color(255, 255, 255, 18));
            g2.fillRoundRect(x, cardY, cardW, 118, 18, 18);
            g2.setColor(new Color(255, 255, 255, 42));
            g2.drawRoundRect(x, cardY, cardW, 118, 18, 18);
            g2.setColor(new Color(0xA9C5B8));
            g2.setFont(Theme.font(12, Font.BOLD));
            g2.drawString("模拟项目", x + 20, cardY + 28);
            g2.setColor(Color.WHITE);
            g2.setFont(Theme.font(19, Font.BOLD));
            g2.drawString("CampusTrade v1.0 校园二手交易平台", x + 20, cardY + 58);
            g2.setColor(new Color(0xC7DAD1));
            g2.setFont(Theme.font(12, Font.PLAIN));
            g2.drawString("12 周上线 · 团队约 7 人 · 预算 2 万元", x + 20, cardY + 82);
            g2.drawString("v1.0 不含在线支付、物流与站内即时聊天", x + 20, cardY + 102);
            g2.dispose();
        }
    }
}
