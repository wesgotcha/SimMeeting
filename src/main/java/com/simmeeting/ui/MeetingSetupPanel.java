package com.simmeeting.ui;

import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.service.AppServices;
import com.simmeeting.ui.UiComponents.AppButton;
import com.simmeeting.ui.UiComponents.ButtonKind;
import com.simmeeting.ui.UiComponents.PillLabel;
import com.simmeeting.ui.UiComponents.RoundedPanel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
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
 * 新建会议页：3 类会议模板 + 议题/轮数设置。
 */
public class MeetingSetupPanel extends JPanel {
    public record StartRequest(MeetingTemplate template, String topic, int rounds, boolean voiceBroadcast,
                               boolean llmEnabled) {
    }

    private final List<TemplateCard> cards = new ArrayList<>();
    private final JTextField topicField = new JTextField();
    private final JComboBox<Integer> roundsBox = new JComboBox<>(new Integer[]{8, 9, 10});
    private final JCheckBox voiceBroadcastBox = new JCheckBox("AI 语音播报");
    private final JCheckBox llmEnabledBox = new JCheckBox("LLM 对话");
    private MeetingTemplate selected;

    public MeetingSetupPanel(AppServices services, Consumer<StartRequest> onStart) {
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        setBorder(BorderFactory.createEmptyBorder(20, 28, 16, 28));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("新建会议");
        title.setFont(Theme.font(25, Font.BOLD));
        title.setForeground(Theme.INK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel sub = new JLabel("<html>选择会议模板，围绕 CampusTrade v1.0 展开讨论。每轮包含 1 次用户发言和 1-2 个 AI 角色回应；<br>默认 8 轮，可提前输入 /end 结束并生成纪要。</html>");
        sub.setFont(Theme.font(13, Font.PLAIN));
        sub.setForeground(Theme.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.add(title);
        heading.add(Box.createVerticalStrut(6));
        heading.add(sub);
        heading.add(Box.createVerticalStrut(10));
        add(heading, BorderLayout.NORTH);

        JPanel cardRow = new JPanel(new GridLayout(1, 3, 16, 0));
        cardRow.setOpaque(false);
        for (MeetingTemplate template : MeetingTemplate.values()) {
            TemplateCard card = new TemplateCard(template);
            cards.add(card);
            cardRow.add(card);
        }
        add(cardRow, BorderLayout.CENTER);

        add(buildOptions(services, onStart), BorderLayout.SOUTH);
        selectTemplate(MeetingTemplate.REQUIREMENTS_REVIEW);
    }

    private JPanel buildOptions(AppServices services, Consumer<StartRequest> onStart) {
        RoundedPanel panel = new RoundedPanel(new BorderLayout(0, 10), Theme.SURFACE, Theme.BORDER, 16);
        panel.setBorder(BorderFactory.createEmptyBorder(14, 18, 12, 18));

        JPanel mainRow = new JPanel(new BorderLayout(18, 0));
        mainRow.setOpaque(false);

        JPanel topicGroup = new JPanel();
        topicGroup.setOpaque(false);
        topicGroup.setLayout(new BoxLayout(topicGroup, BoxLayout.Y_AXIS));
        JLabel topicLabel = new JLabel("会议议题（可修改）");
        topicLabel.setFont(Theme.font(13, Font.BOLD));
        topicLabel.setForeground(Theme.INK_SOFT);
        topicLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        RoundedPanel topicWrap = UiComponents.wrapInput(topicField, 42);
        topicWrap.setAlignmentX(Component.LEFT_ALIGNMENT);
        topicWrap.setPreferredSize(new Dimension(520, 42));
        topicWrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        topicGroup.add(topicLabel);
        topicGroup.add(Box.createVerticalStrut(6));
        topicGroup.add(topicWrap);
        mainRow.add(topicGroup, BorderLayout.CENTER);

        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.X_AXIS));

        JPanel roundsGroup = new JPanel();
        roundsGroup.setOpaque(false);
        roundsGroup.setLayout(new BoxLayout(roundsGroup, BoxLayout.Y_AXIS));
        JLabel roundsLabel = new JLabel("目标轮数");
        roundsLabel.setFont(Theme.font(13, Font.BOLD));
        roundsLabel.setForeground(Theme.INK_SOFT);
        roundsLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        roundsBox.setFont(Theme.font(14, Font.PLAIN));
        roundsBox.setBackground(Theme.SURFACE);
        roundsBox.setForeground(Theme.INK);
        roundsBox.setPreferredSize(new Dimension(92, 42));
        roundsBox.setMaximumSize(new Dimension(92, 42));
        roundsBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        roundsGroup.add(roundsLabel);
        roundsGroup.add(Box.createVerticalStrut(6));
        roundsGroup.add(roundsBox);
        right.add(roundsGroup);
        right.add(Box.createHorizontalStrut(16));

        AppButton start = new AppButton("开始会议", ButtonKind.PRIMARY);
        start.setPreferredSize(new Dimension(150, 44));
        start.setMaximumSize(new Dimension(150, 44));
        start.setAlignmentY(Component.BOTTOM_ALIGNMENT);
        start.addActionListener(e -> onStart.accept(new StartRequest(selected, topicField.getText(),
                roundsBox.getSelectedItem() instanceof Integer i ? i : 8, voiceBroadcastBox.isSelected(),
                llmEnabledBox.isSelected() && llmEnabledBox.isEnabled())));
        JPanel startHolder = new JPanel(new BorderLayout());
        startHolder.setOpaque(false);
        startHolder.setBorder(BorderFactory.createEmptyBorder(22, 0, 0, 0));
        startHolder.add(start, BorderLayout.CENTER);
        startHolder.setMaximumSize(new Dimension(150, 70));
        right.add(startHolder);
        mainRow.add(right, BorderLayout.EAST);
        panel.add(mainRow, BorderLayout.CENTER);

        JPanel toggles = new JPanel();
        toggles.setOpaque(false);
        toggles.setLayout(new BoxLayout(toggles, BoxLayout.Y_AXIS));

        boolean llmOnline = services.llmOnlineConfigured();
        llmEnabledBox.setOpaque(false);
        llmEnabledBox.setFont(Theme.font(13, Font.BOLD));
        llmEnabledBox.setForeground(Theme.PRIMARY);
        llmEnabledBox.setFocusPainted(false);
        llmEnabledBox.setSelected(llmOnline);
        llmEnabledBox.setEnabled(llmOnline);
        llmEnabledBox.setToolTipText(llmOnline
                ? "开启后由在线 LLM 生成开场白与 AI 回应（会消耗 API 额度）；取消勾选则本场使用 Mock 离线脚本。"
                : "尚未配置在线 LLM API Key，本场将使用 Mock 离线对话。");
        JLabel llmHint = new JLabel(llmOnline
                ? "开场白与 AI 回应由在线 LLM 生成（" + services.llmDisplayName() + "）；取消勾选则使用 Mock 离线脚本，不发起 LLM 请求。"
                : "未配置在线 LLM API Key，本场使用 Mock 离线对话；可在“会前自检”页录入 Key。");
        llmHint.setFont(Theme.font(12, Font.PLAIN));
        llmHint.setForeground(Theme.MUTED);
        JPanel llmRow = new JPanel(new BorderLayout(12, 0));
        llmRow.setOpaque(false);
        llmRow.add(llmEnabledBox, BorderLayout.WEST);
        llmRow.add(llmHint, BorderLayout.CENTER);
        llmRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel voiceRow = new JPanel(new BorderLayout(12, 0));
        voiceRow.setOpaque(false);
        voiceBroadcastBox.setOpaque(false);
        voiceBroadcastBox.setFont(Theme.font(13, Font.BOLD));
        voiceBroadcastBox.setForeground(Theme.PRIMARY);
        voiceBroadcastBox.setFocusPainted(false);
        voiceBroadcastBox.setSelected(services.voiceCloudActive());
        voiceBroadcastBox.setToolTipText("开启后，AI 开场白与回应会通过语音播放（" + services.voiceDisplayName()
                + "）；进入会议后仍可随时切换。");
        JLabel voiceHint = new JLabel(services.voiceCloudActive()
                ? "开场白与 AI 回应使用语音播报（" + services.voiceDisplayName() + "），取消勾选可节省合成额度。"
                : "当前未配置在线语音；勾选后将尝试使用本地语音播报，失败时自动保留文字。");
        voiceHint.setFont(Theme.font(12, Font.PLAIN));
        voiceHint.setForeground(Theme.MUTED);
        voiceRow.add(voiceBroadcastBox, BorderLayout.WEST);
        voiceRow.add(voiceHint, BorderLayout.CENTER);
        voiceRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        toggles.add(llmRow);
        toggles.add(Box.createVerticalStrut(4));
        toggles.add(voiceRow);
        panel.add(toggles, BorderLayout.SOUTH);
        return panel;
    }

    private void selectTemplate(MeetingTemplate template) {
        if (template == null) {
            return;
        }
        this.selected = template;
        for (TemplateCard card : cards) {
            card.setSelectedTemplate(card.template == template);
        }
        topicField.setText(template.getDefaultTopic());
        topicField.setCaretPosition(0);
    }

    private final class TemplateCard extends RoundedPanel {
        private final MeetingTemplate template;
        private boolean selected;
        private boolean hovered;

        TemplateCard(MeetingTemplate template) {
            super(new BorderLayout(0, 10), Theme.SURFACE, Theme.BORDER, 16);
            this.template = template;
            setBorder(BorderFactory.createEmptyBorder(14, 16, 12, 16));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            top.add(new PillLabel(template.getDisplayName(), Theme.PRIMARY_LIGHT, Theme.PRIMARY, 12, true), BorderLayout.WEST);
            JLabel rounds = new JLabel("默认 8 轮");
            rounds.setFont(Theme.font(12, Font.PLAIN));
            rounds.setForeground(Theme.MUTED);
            top.add(rounds, BorderLayout.EAST);
            add(top, BorderLayout.NORTH);

            JPanel body = new JPanel();
            body.setOpaque(false);
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            JLabel topic = new JLabel(HtmlUtil.wrapHtml(HtmlUtil.escape(template.getDefaultTopic()), 238));
            topic.setForeground(Theme.INK);
            topic.setFont(Theme.font(16, Font.BOLD));
            topic.setForeground(Theme.INK);
            topic.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(topic);
            body.add(Box.createVerticalStrut(8));

            JLabel desc = new JLabel(HtmlUtil.wrapHtml(HtmlUtil.escape(template.getDescription()), 238, "#66746E"));
            desc.setFont(Theme.font(13, Font.PLAIN));
            desc.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(desc);
            body.add(Box.createVerticalStrut(8));

            JLabel agendaTitle = new JLabel("建议议程");
            agendaTitle.setFont(Theme.font(12, Font.BOLD));
            agendaTitle.setForeground(Theme.PRIMARY);
            agendaTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(agendaTitle);
            body.add(Box.createVerticalStrut(3));

            StringBuilder agenda = new StringBuilder();
            int idx = 1;
            for (String item : template.getAgenda()) {
                agenda.append(idx++).append(". ").append(HtmlUtil.escape(item)).append("<br>");
            }
            JLabel agendaLabel = new JLabel(HtmlUtil.wrapHtml(agenda.toString(), 238, "#33423B"));
            agendaLabel.setFont(Theme.font(12, Font.PLAIN));
            agendaLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
            body.add(agendaLabel);
            body.add(Box.createVerticalGlue());

            JLabel pick = new JLabel("点击选择此模板");
            pick.setFont(Theme.font(12, Font.BOLD));
            pick.setForeground(Theme.PRIMARY);
            pick.setAlignmentX(Component.LEFT_ALIGNMENT);
            pick.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            body.add(pick);
            add(body, BorderLayout.CENTER);

            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    selectTemplate(template);
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    hovered = true;
                    refresh();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = false;
                    refresh();
                }
            });
        }

        void setSelectedTemplate(boolean selected) {
            this.selected = selected;
            refresh();
        }

        private void refresh() {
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
