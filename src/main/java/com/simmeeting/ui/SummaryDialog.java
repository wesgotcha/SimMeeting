package com.simmeeting.ui;

import com.simmeeting.model.Meeting;
import com.simmeeting.ui.UiComponents.AppButton;
import com.simmeeting.ui.UiComponents.ButtonKind;
import com.simmeeting.ui.UiComponents.RoundedPanel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Window;
import java.nio.file.Path;

/**
 * 会议结束后的纪要弹窗：展示参与角色、讨论要点、主要分歧、结论、待办与保存位置。
 */
public class SummaryDialog extends JDialog {
    public SummaryDialog(Window owner, Meeting meeting, Path jsonPath, Path textPath) {
        super(owner, "会议纪要 · " + meeting.getTemplate().getDisplayName(), ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(820, 740);
        setMinimumSize(new Dimension(700, 580));
        setLocationRelativeTo(owner);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BG);
        setContentPane(root);

        JPanel header = new JPanel();
        header.setBackground(Theme.SIDEBAR);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setBorder(BorderFactory.createEmptyBorder(22, 26, 20, 26));
        JLabel badge = new JLabel("会议已结束 · 纪要已保存");
        badge.setFont(Theme.font(12, Font.BOLD));
        badge.setForeground(new Color(0xF0B68A));
        badge.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel title = new JLabel(meeting.getTemplate().getDisplayName() + " · " + meeting.getTopic());
        title.setFont(Theme.font(20, Font.BOLD));
        title.setForeground(Color.WHITE);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        long dialogueCount = meeting.getMessages().stream().filter(m -> !m.isSystem()).count();
        JLabel meta = new JLabel("完成 " + meeting.getCurrentRound() + " / " + meeting.getTargetRounds() + " 轮 · 共 "
                + dialogueCount + " 条发言 · 记录文件：" + meeting.getSavedFileBase() + ".json / .txt");
        meta.setFont(Theme.font(12, Font.PLAIN));
        meta.setForeground(new Color(0xB8D0C5));
        meta.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(badge);
        header.add(Box.createVerticalStrut(8));
        header.add(title);
        header.add(Box.createVerticalStrut(8));
        header.add(meta);
        root.add(header, BorderLayout.NORTH);

        RoundedPanel card = new RoundedPanel(new BorderLayout(), Theme.SURFACE, Theme.BORDER, 16);
        card.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        JScrollPane scroll = new JScrollPane(new MeetingDetailView(meeting, jsonPath, textPath, 640));
        Theme.styleScrollPane(scroll, Theme.SURFACE);
        card.add(scroll, BorderLayout.CENTER);
        JPanel center = new JPanel(new BorderLayout());
        center.setBackground(Theme.BG);
        center.setBorder(BorderFactory.createEmptyBorder(18, 22, 10, 22));
        center.add(card, BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setBackground(Theme.BG);
        footer.setBorder(BorderFactory.createEmptyBorder(6, 24, 18, 24));
        JLabel tip = new JLabel("完整对话与纪要将保留在“历史会议”中，程序重启后仍可查看。");
        tip.setFont(Theme.font(12, Font.PLAIN));
        tip.setForeground(Theme.MUTED);
        footer.add(tip, BorderLayout.CENTER);
        AppButton close = new AppButton("查看历史会议", ButtonKind.PRIMARY);
        close.setPreferredSize(new Dimension(150, 42));
        close.addActionListener(e -> dispose());
        footer.add(close, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);
    }
}
