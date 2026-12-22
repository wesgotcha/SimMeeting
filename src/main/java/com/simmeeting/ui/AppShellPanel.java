package com.simmeeting.ui;

import com.simmeeting.exception.TeamSimException;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.Role;
import com.simmeeting.model.User;
import com.simmeeting.service.AppServices;
import com.simmeeting.ui.UiComponents.AppButton;
import com.simmeeting.ui.UiComponents.AvatarLabel;
import com.simmeeting.ui.UiComponents.ButtonKind;
import com.simmeeting.ui.UiComponents.PillLabel;
import com.simmeeting.ui.UiComponents.RoundedPanel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.function.Consumer;

/**
 * 登录后的主框架：左侧深色导航栏（用户、当前角色、新建/历史、运行模式），右侧内容区。
 */
public class AppShellPanel extends JPanel {
    private static final String CARD_SETUP = "setup";
    private static final String CARD_HISTORY = "history";
    private static final String CARD_MEETING = "meeting";

    private final AppServices services;
    private final User user;
    private final Runnable onLogout;
    private final Consumer<User> onChangeRole;
    private final Consumer<Role> onOpenPreflight;

    private Role currentRole;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel content = new JPanel(cardLayout);
    private final MeetingSetupPanel setupPanel;
    private final HistoryPanel historyPanel;
    private MeetingPanel activeMeetingPanel;

    private final AppButton navSetup = new AppButton("新建会议", ButtonKind.SIDEBAR);
    private final AppButton navHistory = new AppButton("历史会议", ButtonKind.SIDEBAR);
    private final AppButton navPreflight = new AppButton("会前自检", ButtonKind.SIDEBAR);
    private final JPanel avatarHolder = new JPanel(new BorderLayout());
    private final JLabel roleLabel = new JLabel();

    public AppShellPanel(AppServices services, User user, Role initialRole, Runnable onLogout, Consumer<User> onChangeRole,
                         Consumer<Role> onOpenPreflight) {
        this.services = services;
        this.user = user;
        this.currentRole = initialRole;
        this.onLogout = onLogout;
        this.onChangeRole = onChangeRole;
        this.onOpenPreflight = onOpenPreflight;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);

        add(buildSidebar(), BorderLayout.WEST);

        content.setBackground(Theme.BG);
        setupPanel = new MeetingSetupPanel(services, this::startMeeting);
        historyPanel = new HistoryPanel(services, this::showSetup);
        content.add(setupPanel, CARD_SETUP);
        content.add(historyPanel, CARD_HISTORY);
        add(content, BorderLayout.CENTER);

        navSetup.addActionListener(e -> confirmLeaveIfNeeded(this::showSetup));
        navHistory.addActionListener(e -> confirmLeaveIfNeeded(this::showHistory));
        navPreflight.addActionListener(e -> confirmLeaveIfNeeded(() -> {
            cleanupActiveMeeting();
            onOpenPreflight.accept(currentRole);
        }));
        showSetup();
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(Theme.SIDEBAR);
        sidebar.setPreferredSize(new Dimension(240, 700));
        sidebar.setBorder(BorderFactory.createEmptyBorder(20, 16, 16, 16));

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JLabel brand = new JLabel("SimMeeting");
        brand.setFont(Theme.font(22, Font.BOLD));
        brand.setForeground(Color.WHITE);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel tagline = new JLabel("软件开发团队模拟系统");
        tagline.setFont(Theme.font(12, Font.PLAIN));
        tagline.setForeground(Theme.SIDEBAR_MUTED);
        tagline.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(brand);
        top.add(Box.createVerticalStrut(3));
        top.add(tagline);
        top.add(Box.createVerticalStrut(20));

        RoundedPanel userCard = new RoundedPanel(new BorderLayout(0, 8), new Color(0x17352B), new Color(0x2A5243), 14);
        userCard.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 12));
        userCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        userCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 178));
        userCard.setPreferredSize(new Dimension(206, 168));

        JPanel userRow = new JPanel();
        userRow.setOpaque(false);
        userRow.setLayout(new BoxLayout(userRow, BoxLayout.X_AXIS));
        avatarHolder.setOpaque(false);
        avatarHolder.add(new AvatarLabel(user.getUsername(), Theme.ACCENT, 34), BorderLayout.CENTER);
        avatarHolder.setPreferredSize(new Dimension(34, 34));
        avatarHolder.setMaximumSize(new Dimension(34, 34));
        userRow.add(avatarHolder);
        userRow.add(Box.createHorizontalStrut(10));
        JPanel userNames = new JPanel();
        userNames.setOpaque(false);
        userNames.setLayout(new BoxLayout(userNames, BoxLayout.Y_AXIS));
        JLabel name = new JLabel(user.getUsername());
        name.setFont(Theme.font(15, Font.BOLD));
        name.setForeground(Color.WHITE);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel status = new JLabel("已登录 · 团队会议");
        status.setFont(Theme.font(11, Font.PLAIN));
        status.setForeground(Theme.SIDEBAR_MUTED);
        status.setAlignmentX(Component.LEFT_ALIGNMENT);
        userNames.add(name);
        userNames.add(Box.createVerticalStrut(2));
        userNames.add(status);
        userRow.add(userNames);
        userRow.add(Box.createHorizontalGlue());
        userCard.add(userRow, BorderLayout.NORTH);

        JPanel roleGroup = new JPanel();
        roleGroup.setOpaque(false);
        roleGroup.setLayout(new BoxLayout(roleGroup, BoxLayout.Y_AXIS));
        JLabel roleCaption = new JLabel("你的当前角色");
        roleCaption.setFont(Theme.font(11, Font.PLAIN));
        roleCaption.setForeground(Theme.SIDEBAR_MUTED);
        roleCaption.setAlignmentX(Component.LEFT_ALIGNMENT);
        roleLabel.setFont(Theme.font(13, Font.BOLD));
        roleLabel.setForeground(Theme.SIDEBAR_TEXT);
        roleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        roleGroup.add(roleCaption);
        roleGroup.add(Box.createVerticalStrut(3));
        roleGroup.add(roleLabel);
        userCard.add(roleGroup, BorderLayout.CENTER);

        AppButton changeRole = new AppButton("更换登录角色", ButtonKind.SIDEBAR).compact();
        changeRole.setAlignmentX(Component.LEFT_ALIGNMENT);
        changeRole.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        changeRole.addActionListener(e -> confirmLeaveIfNeeded(() -> {
            cleanupActiveMeeting();
            onChangeRole.accept(user);
        }));
        userCard.add(changeRole, BorderLayout.SOUTH);
        top.add(userCard);
        top.add(Box.createVerticalStrut(22));

        JLabel navCaption = new JLabel("会议");
        navCaption.setFont(Theme.font(11, Font.BOLD));
        navCaption.setForeground(Theme.SIDEBAR_MUTED);
        navCaption.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(navCaption);
        top.add(Box.createVerticalStrut(8));

        styleNavButton(navSetup);
        styleNavButton(navHistory);
        styleNavButton(navPreflight);
        top.add(navSetup);
        top.add(Box.createVerticalStrut(8));
        top.add(navHistory);
        top.add(Box.createVerticalStrut(8));
        top.add(navPreflight);

        sidebar.add(top, BorderLayout.NORTH);
        sidebar.add(buildStatusPanel(), BorderLayout.SOUTH);
        refreshRoleCard();
        return sidebar;
    }

    private void styleNavButton(AppButton button) {
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        button.setPreferredSize(new Dimension(200, 42));
        button.setArc(12);
    }

    private JPanel buildStatusPanel() {
        JPanel bottom = new JPanel();
        bottom.setOpaque(false);
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel caption = new JLabel("运行模式");
        caption.setFont(Theme.font(11, Font.BOLD));
        caption.setForeground(Theme.SIDEBAR_MUTED);
        caption.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottom.add(caption);
        bottom.add(Box.createVerticalStrut(8));

        String llmShort = services.llmOnlineConfigured() ? "DeepSeek 在线" : services.llmDisplayName();
        PillLabel llmPill = new PillLabel("LLM · " + llmShort, new Color(0x1F4638), new Color(0xD7EAE1), 11, true);
        llmPill.setAlignmentX(Component.LEFT_ALIGNMENT);
        llmPill.setToolTipText(services.llmStatusNote());
        bottom.add(llmPill);
        bottom.add(Box.createVerticalStrut(6));

        String voiceShort = services.voiceCloudActive() ? "豆包在线" : services.voiceDisplayName();
        PillLabel voicePill = new PillLabel("语音 · " + voiceShort, new Color(0x3B2F20), new Color(0xF1D8BD), 11, true);
        voicePill.setAlignmentX(Component.LEFT_ALIGNMENT);
        voicePill.setToolTipText(services.voiceStatusNote());
        bottom.add(voicePill);
        bottom.add(Box.createVerticalStrut(8));

        JLabel note = new JLabel("<html><body style='color:#8FA79D;'>"
                + sidebarNote() + "</body></html>");
        note.setFont(Theme.font(11, Font.PLAIN));
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottom.add(note);
        bottom.add(Box.createVerticalStrut(12));

        AppButton logout = new AppButton("退出登录", ButtonKind.SIDEBAR);
        logout.setAlignmentX(Component.LEFT_ALIGNMENT);
        logout.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        logout.addActionListener(e -> {
            int choice = JOptionPane.showConfirmDialog(this, "确认退出登录并返回登录页？\n进行中的会议草稿会保留在 data/meetings/drafts/，但需要重新创建会议继续。",
                    "退出登录", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (choice == JOptionPane.YES_OPTION) {
                cleanupActiveMeeting();
                onLogout.run();
            }
        });
        bottom.add(logout);
        return bottom;
    }

    private String sidebarNote() {
        if (services.voiceCloudActive()) {
            return "豆包语音已启用；<br>识别或合成失败时<br>会自动退回文字。";
        }
        return "当前离线：语音走文件演示。<br>到“会前自检”填写豆包凭据并保存，<br>即可启用真实语音。";
    }

    private void refreshRoleCard() {
        avatarHolder.removeAll();
        Color color;
        try {
            color = Color.decode(currentRole.getColorHex());
        } catch (RuntimeException e) {
            color = Theme.PRIMARY;
        }
        avatarHolder.add(new AvatarLabel(currentRole.getName(), color, 34), BorderLayout.CENTER);
        roleLabel.setText(HtmlUtil.wrapHtml(HtmlUtil.escape(currentRole.getDisplayName()), 160));
        avatarHolder.revalidate();
        avatarHolder.repaint();
        java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(this);
        if (window instanceof MainFrame frame) {
            frame.setTitle("SimMeeting · " + currentRole.getDisplayName());
        }
        revalidate();
        repaint();
    }

    private void startMeeting(MeetingSetupPanel.StartRequest request) {
        try {
            Meeting meeting = services.meetingService().startMeeting(user, currentRole.getId(),
                    request.template(), request.topic(), request.rounds());
            openMeeting(meeting, request.voiceBroadcast(), request.llmEnabled());
        } catch (TeamSimException e) {
            JOptionPane.showMessageDialog(this, e.getDisplayMessage(), "无法开始会议", JOptionPane.WARNING_MESSAGE);
        } catch (RuntimeException e) {
            JOptionPane.showMessageDialog(this,
                    "无法开始会议：发生了未预期错误（" + e.getClass().getSimpleName() + "）。请重试；若仍失败，请检查 data 目录权限并重启程序。",
                    "无法开始会议", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void openMeeting(Meeting meeting, boolean voiceBroadcast, boolean llmEnabled) {
        cleanupActiveMeeting();
        MeetingPanel panel = new MeetingPanel(services, meeting, voiceBroadcast, llmEnabled, new MeetingPanel.Listener() {
            @Override
            public void onRoleChanged(Role newRole) {
                currentRole = newRole;
                refreshRoleCard();
            }

            @Override
            public void onLeaveToHistory() {
                showHistory();
            }
        });
        activeMeetingPanel = panel;
        content.add(panel, CARD_MEETING);
        cardLayout.show(content, CARD_MEETING);
        navSetup.setActive(false);
        navHistory.setActive(false);
        navPreflight.setActive(false);
        content.revalidate();
        content.repaint();
    }

    private void cleanupActiveMeeting() {
        if (activeMeetingPanel != null) {
            activeMeetingPanel.cleanup();
            content.remove(activeMeetingPanel);
            activeMeetingPanel = null;
        }
    }

    private void confirmLeaveIfNeeded(Runnable action) {
        if (activeMeetingPanel != null && !activeMeetingPanel.isMeetingFinished()) {
            int choice = JOptionPane.showConfirmDialog(this,
                    "当前会议尚未结束。离开后本轮对话已保存到草稿，但需要重新新建会议才能继续讨论。\n确认离开当前会议？",
                    "离开会议", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (choice != JOptionPane.YES_OPTION) {
                return;
            }
        }
        action.run();
    }

    private void showSetup() {
        cleanupActiveMeeting();
        cardLayout.show(content, CARD_SETUP);
        navSetup.setActive(true);
        navHistory.setActive(false);
        navPreflight.setActive(false);
        content.revalidate();
        content.repaint();
    }

    private void showHistory() {
        cleanupActiveMeeting();
        historyPanel.refresh();
        cardLayout.show(content, CARD_HISTORY);
        navSetup.setActive(false);
        navHistory.setActive(true);
        navPreflight.setActive(false);
        content.revalidate();
        content.repaint();
    }
}
