package com.simmeeting.ui;

import com.simmeeting.model.Role;
import com.simmeeting.model.User;
import com.simmeeting.service.AppServices;

import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.CardLayout;
import java.awt.Dimension;

/**
 * 顶层窗口：登录 -> 选择角色 -> 主框架，通过 CardLayout 在三个阶段间切换。
 */
public class MainFrame extends JFrame {
    private final AppServices services;
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);

    public MainFrame(AppServices services) {
        super("SimMeeting · 软件开发团队模拟系统");
        this.services = services;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1180, 720));
        setSize(1260, 830);
        setLocationRelativeTo(null);
        setContentPane(root);
        showLogin();
    }

    private void showLogin() {
        root.removeAll();
        root.add(new LoginPanel(services, this::onLoggedIn), "login");
        cards.show(root, "login");
        setTitle("SimMeeting · 登录");
        root.revalidate();
        root.repaint();
    }

    private void onLoggedIn(User user) {
        showRoleSelect(user);
    }

    private void showRoleSelect(User user) {
        root.removeAll();
        root.add(new RoleSelectPanel(services, user, role -> showPreflight(user, role), this::showLogin), "roles");
        cards.show(root, "roles");
        setTitle("SimMeeting · 选择角色");
        root.revalidate();
        root.repaint();
    }

    /**
     * 选角色后进入独立会前自检页：确认 API Key 导入情况与麦克风后，再进入新建会议。
     */
    private void showPreflight(User user, Role role) {
        root.removeAll();
        root.add(new PreflightPanel(services, user, role, () -> showShell(user, role),
                () -> showRoleSelect(user), this::showLogin), "preflight");
        cards.show(root, "preflight");
        setTitle("SimMeeting · 会前自检");
        root.revalidate();
        root.repaint();
    }

    private void showShell(User user, Role role) {
        root.removeAll();
        root.add(new AppShellPanel(services, user, role, this::showLogin, this::showRoleSelect,
                currentRole -> showPreflight(user, currentRole)), "shell");
        cards.show(root, "shell");
        setTitle("SimMeeting · " + role.getDisplayName());
        root.revalidate();
        root.repaint();
    }
}
