package com.simmeeting.ui;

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
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * 登录后的角色选择页：列出 7 个角色卡，选择其一进入团队会议。
 */
public class RoleSelectPanel extends JPanel {
    private final AppServices services;
    private final User user;
    private final Consumer<Role> onRoleChosen;
    private final Runnable onLogout;
    private final List<RoleCard> cards = new ArrayList<>();
    private final JLabel selectedLabel = new JLabel("请选择一个角色");
    private final AppButton confirmButton = new AppButton("以此角色进入团队会议", ButtonKind.PRIMARY);
    private Role selectedRole;

    public RoleSelectPanel(AppServices services, User user, Consumer<Role> onRoleChosen, Runnable onLogout) {
        this.services = services;
        this.user = user;
        this.onRoleChosen = onRoleChosen;
        this.onLogout = onLogout;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        add(buildTopBar(), BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);
        add(buildBottomBar(), BorderLayout.SOUTH);
    }

    private JPanel buildTopBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.BG);
        bar.setBorder(BorderFactory.createEmptyBorder(18, 28, 10, 28));
        JLabel brand = new JLabel("SimMeeting");
        brand.setFont(Theme.font(20, Font.BOLD));
        brand.setForeground(Theme.PRIMARY);
        bar.add(brand, BorderLayout.WEST);

        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.X_AXIS));
        JLabel account = new JLabel("已登录：" + user.getUsername());
        account.setFont(Theme.font(13, Font.PLAIN));
        account.setForeground(Theme.MUTED);
        right.add(account);
        right.add(Box.createHorizontalStrut(14));
        AppButton logout = new AppButton("退出登录", ButtonKind.GHOST).compact();
        logout.addActionListener(e -> onLogout.run());
        right.add(logout);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private Component buildContent() {
        JPanel inner = new JPanel(new BorderLayout());
        inner.setBackground(Theme.BG);
        inner.setBorder(BorderFactory.createEmptyBorder(6, 28, 10, 28));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("选择你在本次会议中的角色");
        title.setFont(Theme.font(25, Font.BOLD));
        title.setForeground(Theme.INK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel sub = new JLabel("其余 6 个角色由 AI 扮演；AI 只代表自己的岗位，不会替你发言。会议中可用 /switch 切换角色（需二次确认并写入记录）。");
        sub.setFont(Theme.font(13, Font.PLAIN));
        sub.setForeground(Theme.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.add(title);
        heading.add(Box.createVerticalStrut(6));
        heading.add(sub);
        heading.add(Box.createVerticalStrut(16));
        inner.add(heading, BorderLayout.NORTH);

        JPanel grid = new JPanel(new GridLayout(3, 3, 14, 14));
        grid.setOpaque(false);
        for (Role role : services.roleService().list()) {
            RoleCard card = new RoleCard(role);
            cards.add(card);
            grid.add(card);
        }
        grid.add(buildRuleCard());
        grid.add(new JPanel() {{
            setOpaque(false);
        }});
        // 行高按卡片实际首选高度计算，适配 Windows 150% 等字体/DPI 缩放，避免底部文字被裁切。
        int naturalHeight = grid.getPreferredSize().height;
        grid.setPreferredSize(new Dimension(1100, Math.max(596, naturalHeight)));

        JPanel gridHolder = new JPanel(new BorderLayout());
        gridHolder.setOpaque(false);
        gridHolder.add(grid, BorderLayout.CENTER);
        JScrollPane scroll = new JScrollPane(gridHolder);
        Theme.styleScrollPane(scroll, Theme.BG);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        inner.add(scroll, BorderLayout.CENTER);
        return inner;
    }

    private JPanel buildRuleCard() {
        RoundedPanel panel = new RoundedPanel(new BorderLayout(), Theme.PRIMARY_LIGHT, new Color(0xC8DCD3), 16);
        panel.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        JLabel title = new JLabel("会议规则速览");
        title.setFont(Theme.font(15, Font.BOLD));
        title.setForeground(Theme.PRIMARY);
        panel.add(title, BorderLayout.NORTH);
        JLabel body = new JLabel(HtmlUtil.wrapHtml(
                "• 你只代表所选角色；其余角色由 AI 扮演。<br>"
                        + "• AI 不串角、不替用户发言，立场稳定。<br>"
                        + "• 每场会议至少两个角色表达不同意见。<br>"
                        + "• 用户发言后 1-2 个 AI 回应：@ 优先，否则轮换。<br>"
                        + "• 默认 8 轮，可随时 /end 结束并生成纪要。<br>"
                        + "• 离线 Mock 也能完整跑完 8 轮并保存记录。", 292));
        body.setForeground(Theme.INK_SOFT);
        body.setFont(Theme.font(13, Font.PLAIN));
        body.setVerticalAlignment(JLabel.TOP);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildBottomBar() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setBackground(Theme.SURFACE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(14, 28, 14, 28)));
        selectedLabel.setFont(Theme.font(14, Font.BOLD));
        selectedLabel.setForeground(Theme.INK_SOFT);
        bar.add(selectedLabel, BorderLayout.CENTER);
        confirmButton.setEnabled(false);
        confirmButton.setPreferredSize(new Dimension(230, 42));
        confirmButton.addActionListener(e -> {
            if (selectedRole != null) {
                onRoleChosen.accept(selectedRole);
            }
        });
        bar.add(confirmButton, BorderLayout.EAST);
        return bar;
    }

    private void select(Role role) {
        this.selectedRole = role;
        for (RoleCard card : cards) {
            card.setSelectedRole(role != null && card.role.getId().equals(role.getId()));
        }
        selectedLabel.setText("已选择：" + role.getDisplayName() + "　—　其余 6 个角色将由 AI 扮演");
        selectedLabel.setForeground(Theme.PRIMARY);
        confirmButton.setEnabled(true);
    }

    private final class RoleCard extends RoundedPanel {
        private final Role role;
        private boolean selected;
        private boolean hovered;

        RoleCard(Role role) {
            super(new BorderLayout(0, 8), Theme.SURFACE, Theme.BORDER, 16);
            this.role = role;
            setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JPanel top = new JPanel(new BorderLayout(10, 0));
            top.setOpaque(false);
            AvatarLabel avatar = new AvatarLabel(role.getName(), Color.decode(role.getColorHex()), 42);
            top.add(avatar, BorderLayout.WEST);
            JPanel names = new JPanel();
            names.setOpaque(false);
            names.setLayout(new BoxLayout(names, BoxLayout.Y_AXIS));
            JPanel idRow = new JPanel();
            idRow.setOpaque(false);
            idRow.setLayout(new BoxLayout(idRow, BoxLayout.X_AXIS));
            idRow.add(new PillLabel(role.getId(), Theme.PRIMARY_LIGHT, Theme.PRIMARY, 11, true));
            idRow.add(Box.createHorizontalStrut(6));
            JLabel name = new JLabel(role.getName() + " · " + role.getTitle());
            name.setFont(Theme.font(16, Font.BOLD));
            name.setForeground(Theme.INK);
            idRow.add(name);
            idRow.add(Box.createHorizontalGlue());
            names.add(idRow);
            names.add(Box.createVerticalStrut(3));
            JLabel goal = new JLabel(HtmlUtil.wrapHtml(HtmlUtil.escape(role.getGoal()), 220, "#66746E"));
            goal.setFont(Theme.font(12, Font.PLAIN));
            names.add(goal);
            top.add(names, BorderLayout.CENTER);
            add(top, BorderLayout.NORTH);

            JLabel details = new JLabel(HtmlUtil.wrapHtml(
                    "<b>关注点：</b>" + HtmlUtil.escape(String.join("、", role.getConcerns())) + "<br>"
                            + "<b>说话风格：</b>" + HtmlUtil.escape(role.getSpeakingStyle()) + "<br>"
                            + "<b>盲区 / 冲突点：</b>" + HtmlUtil.escape(role.getBlindSpot()) + "<br>"
                            + "<font color='#66746E'>典型表达：</font>"
                            + HtmlUtil.escape(String.join(" / ", role.getTypicalPhrases())), 305, "#33423B"));
            details.setFont(Theme.font(12, Font.PLAIN));
            details.setVerticalAlignment(JLabel.TOP);
            add(details, BorderLayout.CENTER);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    select(role);
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    refreshStyle();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    refreshStyle();
                }
            });
        }

        void setSelectedRole(boolean selected) {
            this.selected = selected;
            refreshStyle();
        }

        private void refreshStyle() {
            if (selected) {
                setFillColor(new Color(0xF6FBF9));
                setBorderColor(Theme.PRIMARY);
                setBorderWidth(2f);
            } else if (hovered) {
                setFillColor(new Color(0xFCFCF9));
                setBorderColor(new Color(0xB7C9C0));
                setBorderWidth(1.4f);
            } else {
                setFillColor(Theme.SURFACE);
                setBorderColor(Theme.BORDER);
                setBorderWidth(1f);
            }
        }
    }
}
