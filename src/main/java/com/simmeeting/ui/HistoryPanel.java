package com.simmeeting.ui;

import com.simmeeting.exception.StorageException;
import com.simmeeting.model.Meeting;
import com.simmeeting.service.AppServices;
import com.simmeeting.ui.UiComponents.AppButton;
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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 历史会议页：左侧列表 + 右侧完整记录（纪要、对话、保存位置）。
 */
public class HistoryPanel extends JPanel {
    private final AppServices services;
    private final Runnable onNewMeeting;
    private final JPanel listPanel = new JPanel();
    private final JPanel detailHolder = new JPanel(new BorderLayout());
    private final JLabel countLabel = new JLabel(" ");
    private final List<MeetingRow> rows = new ArrayList<>();
    private Meeting selected;
    private int lastDetailWidth = -1;

    public HistoryPanel(AppServices services, Runnable onNewMeeting) {
        this.services = services;
        this.onNewMeeting = onNewMeeting;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        setBorder(BorderFactory.createEmptyBorder(24, 28, 22, 28));

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("历史会议");
        title.setFont(Theme.font(25, Font.BOLD));
        title.setForeground(Theme.INK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel sub = new JLabel("已保存到 data/meetings/ 的正式记录；程序重启后依然可以查看完整对话、结论和待办。");
        sub.setFont(Theme.font(13, Font.PLAIN));
        sub.setForeground(Theme.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        titles.add(title);
        titles.add(Box.createVerticalStrut(6));
        titles.add(sub);
        heading.add(titles, BorderLayout.WEST);

        JPanel actions = new JPanel();
        actions.setOpaque(false);
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        countLabel.setFont(Theme.font(12, Font.PLAIN));
        countLabel.setForeground(Theme.MUTED);
        actions.add(countLabel);
        actions.add(Box.createHorizontalStrut(12));
        AppButton refresh = new AppButton("刷新", ButtonKind.SECONDARY).compact();
        refresh.addActionListener(e -> refresh());
        actions.add(refresh);
        heading.add(actions, BorderLayout.EAST);
        heading.setBorder(BorderFactory.createEmptyBorder(0, 0, 16, 0));
        add(heading, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(16, 0));
        content.setOpaque(false);

        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setBackground(Theme.BG);
        JScrollPane listScroll = new JScrollPane(listPanel);
        Theme.styleScrollPane(listScroll, Theme.BG);
        listScroll.setPreferredSize(new Dimension(340, 500));
        listScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        content.add(listScroll, BorderLayout.WEST);

        detailHolder.setOpaque(false);
        detailHolder.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (selected != null) {
                    int width = detailHtmlWidth();
                    if (lastDetailWidth < 0 || Math.abs(width - lastDetailWidth) > 16) {
                        selectMeeting(selected);
                    }
                }
            }
        });
        content.add(detailHolder, BorderLayout.CENTER);
        add(content, BorderLayout.CENTER);
        refresh();
    }

    private int detailHtmlWidth() {
        int available = detailHolder.getWidth();
        if (available <= 200) {
            return 460;
        }
        return Math.max(280, Math.min(520, available - 80));
    }

    public void refresh() {
        List<Meeting> meetings;
        try {
            meetings = services.meetingRepository().findAll();
        } catch (StorageException e) {
            showError(e.getDisplayMessage());
            return;
        }
        rows.clear();
        listPanel.removeAll();
        countLabel.setText("共 " + meetings.size() + " 场已保存会议");
        if (meetings.isEmpty()) {
            listPanel.add(Box.createVerticalGlue());
            showEmpty();
            listPanel.revalidate();
            listPanel.repaint();
            return;
        }
        for (Meeting meeting : meetings) {
            MeetingRow row = new MeetingRow(meeting);
            rows.add(row);
            listPanel.add(row);
            listPanel.add(Box.createVerticalStrut(10));
        }
        listPanel.add(Box.createVerticalGlue());
        listPanel.revalidate();
        listPanel.repaint();
        selectMeeting(meetings.get(0));
    }

    private void selectMeeting(Meeting meeting) {
        this.selected = meeting;
        for (MeetingRow row : rows) {
            row.setSelectedMeeting(meeting != null && row.meeting.getId().equals(meeting.getId()));
        }
        Path json = services.meetingRepository().jsonPathOf(meeting);
        Path txt = services.meetingRepository().textPathOf(meeting);
        lastDetailWidth = detailHtmlWidth();
        showDetail(new MeetingDetailView(meeting, json, txt, lastDetailWidth));
    }

    private void showDetail(Component view) {
        detailHolder.removeAll();
        RoundedPanel card = new RoundedPanel(new BorderLayout(), Theme.SURFACE, Theme.BORDER, 16);
        card.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        JScrollPane scroll = new JScrollPane(view);
        Theme.styleScrollPane(scroll, Theme.SURFACE);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        card.add(scroll, BorderLayout.CENTER);
        detailHolder.add(card, BorderLayout.CENTER);
        detailHolder.revalidate();
        detailHolder.repaint();
    }

    private void showEmpty() {
        JPanel empty = new JPanel();
        empty.setOpaque(false);
        empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
        empty.setBorder(BorderFactory.createEmptyBorder(90, 30, 30, 30));
        JLabel title = new JLabel("还没有已保存的会议记录");
        title.setFont(Theme.font(19, Font.BOLD));
        title.setForeground(Theme.INK);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel desc = new JLabel(HtmlUtil.wrapHtml("<center>新建一场会议并完成讨论，点击“结束会议”后，系统会保存 "
                + "meeting_yyyyMMdd_HHmmss.json 与 .txt，包含参与角色、完整对话、结论和待办事项。</center>", 400, "#66746E"));
        desc.setFont(Theme.font(13, Font.PLAIN));
        desc.setAlignmentX(Component.CENTER_ALIGNMENT);
        AppButton create = new AppButton("去新建会议", ButtonKind.PRIMARY);
        create.setAlignmentX(Component.CENTER_ALIGNMENT);
        create.addActionListener(e -> onNewMeeting.run());
        empty.add(title);
        empty.add(Box.createVerticalStrut(10));
        empty.add(desc);
        empty.add(Box.createVerticalStrut(18));
        empty.add(create);
        detailHolder.removeAll();
        detailHolder.add(empty, BorderLayout.CENTER);
        detailHolder.revalidate();
        detailHolder.repaint();
    }

    private void showError(String message) {
        detailHolder.removeAll();
        listPanel.removeAll();
        countLabel.setText("读取失败");
        JLabel error = new JLabel(HtmlUtil.wrapHtml(HtmlUtil.escape(message), 420));
        error.setForeground(Theme.DANGER);
        error.setFont(Theme.font(13, Font.PLAIN));
        error.setBorder(BorderFactory.createEmptyBorder(40, 20, 20, 20));
        detailHolder.add(error, BorderLayout.NORTH);
        detailHolder.revalidate();
        detailHolder.repaint();
        listPanel.revalidate();
        listPanel.repaint();
    }

    private final class MeetingRow extends RoundedPanel {
        private final Meeting meeting;
        private boolean selectedRow;
        private boolean hovered;

        MeetingRow(Meeting meeting) {
            super(new BorderLayout(0, 8), Theme.SURFACE, Theme.BORDER, 14);
            this.meeting = meeting;
            setBorder(BorderFactory.createEmptyBorder(13, 14, 12, 14));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 122));
            setPreferredSize(new Dimension(320, 112));

            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.add(new PillLabel(meeting.getTemplate() == null ? "会议" : meeting.getTemplate().getDisplayName(),
                    Theme.PRIMARY_LIGHT, Theme.PRIMARY, 11, true), BorderLayout.WEST);
            JLabel status = new JLabel(meeting.isFinished() ? "已结束" : "进行中");
            status.setFont(Theme.font(11, Font.BOLD));
            status.setForeground(meeting.isFinished() ? Theme.SUCCESS : Theme.WARN);
            top.add(status, BorderLayout.EAST);
            add(top, BorderLayout.NORTH);

            JLabel topic = new JLabel(HtmlUtil.wrapHtml(HtmlUtil.escape(meeting.getTopic()), 286));
            topic.setForeground(Theme.INK);
            topic.setFont(Theme.font(13, Font.BOLD));
            add(topic, BorderLayout.CENTER);

            long dialogue = meeting.getMessages().stream().filter(m -> !m.isSystem()).count();
            JLabel meta = new JLabel(meeting.getStartedAt() + " · " + meeting.getCurrentRound() + "/"
                    + meeting.getTargetRounds() + " 轮 · " + dialogue + " 条发言");
            meta.setFont(Theme.font(11, Font.PLAIN));
            meta.setForeground(Theme.MUTED);
            add(meta, BorderLayout.SOUTH);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    selectMeeting(meeting);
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

        void setSelectedMeeting(boolean selected) {
            this.selectedRow = selected;
            refreshStyle();
        }

        private void refreshStyle() {
            if (selectedRow) {
                setFillColor(new Color(0xF6FBF9));
                setBorderColor(Theme.PRIMARY);
                setBorderWidth(2f);
            } else if (hovered) {
                setFillColor(new Color(0xFCFCF9));
                setBorderColor(new Color(0xB7C9C0));
                setBorderWidth(1.3f);
            } else {
                setFillColor(Theme.SURFACE);
                setBorderColor(Theme.BORDER);
                setBorderWidth(1f);
            }
        }
    }
}
