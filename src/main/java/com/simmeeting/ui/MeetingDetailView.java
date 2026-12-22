package com.simmeeting.ui;

import com.simmeeting.model.Meeting;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Font;
import java.nio.file.Path;

/**
 * 会议详情（纪要 + 完整对话）复用组件，供历史会议页与结束弹窗使用。
 */
public class MeetingDetailView extends JPanel {
    public MeetingDetailView(Meeting meeting, Path jsonPath, Path textPath, int widthPx) {
        setLayout(new BorderLayout());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        JLabel content = new JLabel(HtmlUtil.detailHtml(meeting, jsonPath, textPath, widthPx));
        content.setFont(Theme.font(13, Font.PLAIN));
        content.setForeground(Theme.INK);
        add(content, BorderLayout.CENTER);
    }
}
