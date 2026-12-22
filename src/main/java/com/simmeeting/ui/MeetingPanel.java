package com.simmeeting.ui;

import com.simmeeting.exception.TeamSimException;
import com.simmeeting.exception.VoiceException;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.Message;
import com.simmeeting.model.MessageType;
import com.simmeeting.model.Role;
import com.simmeeting.service.AppServices;
import com.simmeeting.service.MeetingService;
import com.simmeeting.service.MeetingService.OpeningResult;
import com.simmeeting.service.MeetingService.RoleSwitchResult;
import com.simmeeting.service.MeetingService.TurnResult;
import com.simmeeting.service.TurnListener;
import com.simmeeting.ui.UiComponents.AppButton;
import com.simmeeting.ui.UiComponents.AvatarLabel;
import com.simmeeting.ui.UiComponents.ButtonKind;
import com.simmeeting.ui.UiComponents.PillLabel;
import com.simmeeting.ui.UiComponents.RoundedPanel;
import com.simmeeting.ui.UiComponents.RoundedProgressBar;
import com.simmeeting.voice.VoiceInputSession;
import com.simmeeting.util.TimeUtil;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 会议主界面：消息气泡、@ 指定、/switch 二次确认、/end 生成纪要、语音发言与 AI 语音播报。
 * 网络/语音/文件等耗时操作全部放入 SwingWorker，不阻塞 EDT。
 */
public class MeetingPanel extends JPanel {
    public interface Listener {
        void onRoleChanged(Role newRole);

        void onLeaveToHistory();
    }

    private static final int EV_USER = 1;
    private static final int EV_AI = 2;
    private static final int EV_NOTICE = 3;
    private static final int AI_SPEAKER_DELAY_MS = 1100;

    private record UiEvent(int kind, Message message, Role role, String notice) {
    }

    private final AppServices services;
    private final Meeting meeting;
    private final Listener listener;

    private final JPanel chatList = new JPanel();
    private final JScrollPane chatScroll;
    private final Box.Filler chatGlue = (Box.Filler) Box.createVerticalGlue();
    private final JLabel roundLabel = new JLabel();
    private final RoundedProgressBar progressBar = new RoundedProgressBar();
    private final JLabel roleLabel = new JLabel();
    private final JTextArea inputArea = new JTextArea(2, 30);
    private final AppButton sendButton = new AppButton("发送", ButtonKind.PRIMARY);
    private final AppButton voiceButton = new AppButton("语音发言", ButtonKind.SECONDARY);
    private final AppButton endButton = new AppButton("结束会议", ButtonKind.DANGER);
    private final JCheckBox autoSpeakBox = new JCheckBox("AI 语音播报");
    private final boolean initialVoiceBroadcast;
    private final boolean useOnlineLlm;
    private final JLabel hintLabel = new JLabel();
    private final RoundedPanel voiceBanner = new RoundedPanel(new BorderLayout(), Theme.PRIMARY_LIGHT, null, 12);
    private final JLabel voiceBannerLabel = new JLabel();

    private Role currentRole;
    private JPanel pendingPanel;
    private boolean busy;
    private boolean recording;
    private boolean disposed;
    private VoiceInputSession activeSession;
    private Timer playbackWaitTimer;
    private Timer aiDisplayTimer;
    private final java.util.ArrayDeque<UiEvent> pendingAiEvents = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<UiEvent> pendingVoiceBubbles = new java.util.ArrayDeque<>();
    private int voiceStartTokens;
    private long lastAiDisplayAt;

    public MeetingPanel(AppServices services, Meeting meeting, Listener listener) {
        this(services, meeting, services.voiceCloudActive(), services.llmOnlineConfigured(), listener);
    }

    public MeetingPanel(AppServices services, Meeting meeting, boolean voiceBroadcast, Listener listener) {
        this(services, meeting, voiceBroadcast, services.llmOnlineConfigured(), listener);
    }

    public MeetingPanel(AppServices services, Meeting meeting, boolean voiceBroadcast, boolean useOnlineLlm,
                        Listener listener) {
        this.services = services;
        this.meeting = meeting;
        this.listener = listener;
        this.initialVoiceBroadcast = voiceBroadcast;
        this.useOnlineLlm = useOnlineLlm && services.llmOnlineConfigured();
        this.currentRole = services.roleService().findById(meeting.getUserRoleId())
                .orElse(services.roleService().list().get(0));

        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        setBorder(BorderFactory.createEmptyBorder(14, 22, 12, 22));

        add(buildHeader(), BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout());
        center.setOpaque(false);
        center.setBorder(BorderFactory.createEmptyBorder(12, 0, 10, 0));
        chatList.setLayout(new BoxLayout(chatList, BoxLayout.Y_AXIS));
        chatList.setBackground(Theme.CHAT_BG);
        chatList.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        chatList.add(chatGlue);
        chatScroll = new JScrollPane(chatList);
        Theme.styleScrollPane(chatScroll, Theme.CHAT_BG);
        chatScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        RoundedPanel chatCard = new RoundedPanel(new BorderLayout(), Theme.CHAT_BG, Theme.BORDER, 16);
        chatCard.add(chatScroll, BorderLayout.CENTER);
        center.add(chatCard, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        add(buildComposer(), BorderLayout.SOUTH);

        autoSpeakBox.setSelected(initialVoiceBroadcast);
        renderExistingMessages();
        updateHeader();
        updateControls();
        if (!meeting.isFinished() && !meeting.isOpeningCompleted()) {
            startOpening();
        }
    }

    /**
     * 按模板预设出场顺序，让排在用户角色之前的 AI 角色异步完成开场发言；开启语音播报时同样串行播报。
     * 期间禁用输入，直到所有开场语音播报完毕才提示轮到用户。
     */
    private void startOpening() {
        final boolean speakEnabled = autoSpeakBox.isSelected();
        busy = true;
        updateControls();
        showPending(speakEnabled ? "正在按预设出场顺序邀请 AI 角色开场（含语音合成）…"
                : "正在按预设出场顺序邀请 AI 角色开场…");
        new SwingWorker<OpeningResult, UiEvent>() {
            @Override
            protected OpeningResult doInBackground() throws Exception {
                return meetingService().generateOpening(meeting, new TurnListener() {
                    @Override
                    public void onUserMessage(Message message) {
                    }

                    @Override
                    public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                        return chooseAiDelivery(aiRole, content, speakEnabled,
                                notice -> publish(new UiEvent(EV_NOTICE, null, null, notice)));
                    }

                    @Override
                    public void onAiMessage(Message message, Role aiRole) {
                        publish(new UiEvent(EV_AI, message, aiRole, null));
                    }

                    @Override
                    public void onNotice(String notice) {
                        publish(new UiEvent(EV_NOTICE, null, null, notice));
                    }
                });
            }

            @Override
            protected void process(List<UiEvent> chunks) {
                for (UiEvent event : chunks) {
                    switch (event.kind()) {
                        case EV_AI -> {
                            if (event.message().getType() == MessageType.VOICE) {
                                enqueueVoiceBubble(event);
                            } else {
                                enqueueAiEvent(event);
                            }
                        }
                        case EV_NOTICE -> appendSystemPill(event.notice());
                        default -> {
                        }
                    }
                }
            }

            @Override
            protected void done() {
                try {
                    get();
                    updateHeader();
                    Runnable finish = () -> {
                        if (disposed) {
                            return;
                        }
                        clearPending();
                        busy = false;
                        updateHeader();
                        updateControls();
                        scrollToBottom();
                        if (!meeting.isFinished()) {
                            appendSystemPill("按预设出场顺序，现在轮到你（" + currentRole.getShortLabel()
                                    + "）发言。");
                        }
                    };
                    if (services.voiceService().isSpeaking()) {
                        showPending("AI 正在语音播报，请稍候…");
                        waitUntilIdleThen(finish);
                    } else if (hasPendingAiEvents()) {
                        waitUntilIdleThen(finish);
                    } else {
                        finish.run();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    if (!disposed) {
                        clearPending();
                        busy = false;
                        appendSystemPill("开场生成被中断。请重新新建会议，或稍后重试。");
                        updateControls();
                    }
                } catch (ExecutionException e) {
                    if (!disposed) {
                        clearPending();
                        busy = false;
                        Throwable cause = e.getCause() == null ? e : e.getCause();
                        appendSystemPill(cause instanceof TeamSimException ts ? ts.getDisplayMessage()
                                : "生成开场白失败：发生了未预期错误（" + cause.getClass().getSimpleName()
                                + "）。可以结束会议重新新建，或改用文字继续。");
                        updateControls();
                    }
                }
            }
        }.execute();
    }

    private MeetingService meetingService() {
        return services.meetingService(useOnlineLlm);
    }

    /**
     * 语音合成/播报开关在 EDT 上预先捕获后传入工作线程；
     * 开启播报时只有 TTS 合成成功并进入播放队列后才返回 VOICE，失败则回退 TEXT 并给出提示。
     */
    private MessageType chooseAiDelivery(Role aiRole, String content, boolean speakEnabled, Consumer<String> noticeSink) {
        if (!speakEnabled) {
            return MessageType.TEXT;
        }
        try {
            services.voiceService().speak(content, aiRole,
                    () -> SwingUtilities.invokeLater(this::onVoiceClipStarted));
            return MessageType.VOICE;
        } catch (VoiceException e) {
            noticeSink.accept("语音播报失败：" + e.getDisplayMessage());
            return MessageType.TEXT;
        } catch (RuntimeException e) {
            noticeSink.accept("语音播报出现未预期异常（" + e.getClass().getSimpleName()
                    + "），已保留文字回复并继续会议。");
            return MessageType.TEXT;
        }
    }

    private void waitUntilIdleThen(Runnable after) {
        if (disposed) {
            return;
        }
        if (playbackWaitTimer != null) {
            playbackWaitTimer.stop();
            playbackWaitTimer = null;
        }
        if (!services.voiceService().isSpeaking() && !hasPendingAiEvents()) {
            after.run();
            return;
        }
        Timer timer = new Timer(120, null);
        playbackWaitTimer = timer;
        timer.addActionListener(e -> {
            if (disposed) {
                timer.stop();
                return;
            }
            if (!services.voiceService().isSpeaking() && !hasPendingAiEvents()) {
                timer.stop();
                if (playbackWaitTimer == timer) {
                    playbackWaitTimer = null;
                }
                if (busy) {
                    after.run();
                }
            }
        });
        timer.setRepeats(true);
        timer.start();
    }

    // ------------------------------------------------------ AI bubble pacing

    private void enqueueAiEvent(UiEvent event) {
        if (disposed) {
            return;
        }
        pendingAiEvents.addLast(event);
        scheduleNextAiEvent();
    }

    /**
     * VOICE 气泡必须等到对应音频真正开始播放时才显示，避免 LLM/TTS 预取快于播放导致下一位文字抢跑。
     */
    private void enqueueVoiceBubble(UiEvent event) {
        if (disposed) {
            return;
        }
        pendingVoiceBubbles.addLast(event);
        if (voiceStartTokens > 0) {
            voiceStartTokens--;
            showVoiceBubble(pendingVoiceBubbles.pollFirst());
        }
    }

    private void onVoiceClipStarted() {
        if (disposed) {
            return;
        }
        if (!pendingVoiceBubbles.isEmpty()) {
            showVoiceBubble(pendingVoiceBubbles.pollFirst());
        } else {
            voiceStartTokens++;
        }
    }

    private void showVoiceBubble(UiEvent event) {
        if (disposed || event == null) {
            return;
        }
        clearPending();
        lastAiDisplayAt = System.currentTimeMillis();
        appendBubble(event.message());
        updateHeader();
    }

    private void scheduleNextAiEvent() {
        if (disposed || pendingAiEvents.isEmpty() || aiDisplayTimer != null) {
            return;
        }
        if (services.voiceService().isSpeaking()) {
            aiDisplayTimer = new Timer(150, e -> {
                aiDisplayTimer = null;
                scheduleNextAiEvent();
            });
            aiDisplayTimer.setRepeats(false);
            aiDisplayTimer.start();
            return;
        }
        long elapsed = lastAiDisplayAt == 0 ? Long.MAX_VALUE : System.currentTimeMillis() - lastAiDisplayAt;
        long wait = lastAiDisplayAt == 0 ? 0 : Math.max(0, AI_SPEAKER_DELAY_MS - elapsed);
        if (wait <= 0) {
            showNextAiEvent();
            return;
        }
        aiDisplayTimer = new Timer((int) wait, e -> {
            aiDisplayTimer = null;
            showNextAiEvent();
        });
        aiDisplayTimer.setRepeats(false);
        aiDisplayTimer.start();
    }

    private void showNextAiEvent() {
        if (disposed) {
            return;
        }
        UiEvent event = pendingAiEvents.pollFirst();
        if (event == null) {
            return;
        }
        clearPending();
        lastAiDisplayAt = System.currentTimeMillis();
        appendBubble(event.message());
        updateHeader();
        if (!pendingAiEvents.isEmpty()) {
            scheduleNextAiEvent();
        }
    }

    private boolean hasPendingAiEvents() {
        return !pendingAiEvents.isEmpty() || !pendingVoiceBubbles.isEmpty() || aiDisplayTimer != null;
    }

    // ------------------------------------------------------------------ header

    private JComponent buildHeader() {
        RoundedPanel header = new RoundedPanel(new BorderLayout(0, 10), Theme.SURFACE, Theme.BORDER, 16);
        header.setBorder(BorderFactory.createEmptyBorder(14, 18, 12, 18));

        JPanel topRow = new JPanel(new BorderLayout(12, 0));
        topRow.setOpaque(false);
        JPanel titleGroup = new JPanel();
        titleGroup.setOpaque(false);
        titleGroup.setLayout(new BoxLayout(titleGroup, BoxLayout.X_AXIS));
        PillLabel type = new PillLabel(meeting.getTemplate().getDisplayName(), Theme.PRIMARY_LIGHT, Theme.PRIMARY, 12, true);
        titleGroup.add(type);
        titleGroup.add(Box.createHorizontalStrut(10));
        String topic = meeting.getTopic();
        String shorter = topic.length() > 52 ? topic.substring(0, 52) + "…" : topic;
        JLabel title = new JLabel(shorter);
        title.setFont(Theme.font(17, Font.BOLD));
        title.setForeground(Theme.INK);
        title.setToolTipText(topic);
        titleGroup.add(title);
        titleGroup.add(Box.createHorizontalGlue());
        topRow.add(titleGroup, BorderLayout.CENTER);

        endButton.setPreferredSize(new Dimension(118, 36));
        endButton.setFont(Theme.font(13, Font.BOLD));
        endButton.addActionListener(e -> {
            if (meeting.isFinished()) {
                listener.onLeaveToHistory();
            } else {
                confirmEndMeeting();
            }
        });
        topRow.add(endButton, BorderLayout.EAST);
        header.add(topRow, BorderLayout.NORTH);

        JPanel bottomRow = new JPanel(new BorderLayout(12, 0));
        bottomRow.setOpaque(false);
        roleLabel.setFont(Theme.font(13, Font.BOLD));
        roleLabel.setForeground(Theme.PRIMARY);
        bottomRow.add(roleLabel, BorderLayout.WEST);

        JPanel progressGroup = new JPanel();
        progressGroup.setOpaque(false);
        progressGroup.setLayout(new BoxLayout(progressGroup, BoxLayout.X_AXIS));
        roundLabel.setFont(Theme.font(12, Font.BOLD));
        roundLabel.setForeground(Theme.INK_SOFT);
        progressGroup.add(roundLabel);
        progressGroup.add(Box.createHorizontalStrut(10));
        progressGroup.add(progressBar);
        JPanel progressHolder = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        progressHolder.setOpaque(false);
        progressHolder.add(progressGroup);
        bottomRow.add(progressHolder, BorderLayout.CENTER);

        autoSpeakBox.setOpaque(false);
        autoSpeakBox.setFont(Theme.font(12, Font.PLAIN));
        autoSpeakBox.setForeground(Theme.INK_SOFT);
        autoSpeakBox.setFocusPainted(false);
        autoSpeakBox.setToolTipText("开启后，AI 角色回复会通过语音播放（" + services.voiceService().providerName()
                + "）；合成或音频设备失败时自动保留文字回复。语音发言时会自动开启。");
        bottomRow.add(autoSpeakBox, BorderLayout.EAST);
        header.add(bottomRow, BorderLayout.SOUTH);
        return header;
    }

    // ---------------------------------------------------------------- composer

    private JComponent buildComposer() {
        JPanel outer = new JPanel(new BorderLayout(0, 8));
        outer.setOpaque(false);

        voiceBanner.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        voiceBannerLabel.setFont(Theme.font(13, Font.BOLD));
        voiceBannerLabel.setForeground(Theme.PRIMARY);
        voiceBanner.add(voiceBannerLabel, BorderLayout.CENTER);
        voiceBanner.setVisible(false);
        outer.add(voiceBanner, BorderLayout.NORTH);

        RoundedPanel composer = new RoundedPanel(new BorderLayout(10, 6), Theme.SURFACE, Theme.BORDER, 16);
        composer.setBorder(BorderFactory.createEmptyBorder(10, 14, 8, 14));

        inputArea.setLineWrap(true);
        inputArea.setWrapStyleWord(true);
        inputArea.setFont(Theme.font(15, Font.PLAIN));
        inputArea.setForeground(Theme.INK);
        inputArea.setCaretColor(Theme.PRIMARY);
        inputArea.setOpaque(false);
        inputArea.setBorder(BorderFactory.createEmptyBorder(4, 2, 4, 2));
        JScrollPane inputScroll = new JScrollPane(inputArea);
        Theme.styleScrollPane(inputScroll, Theme.SURFACE);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.setPreferredSize(new Dimension(200, 62));
        inputScroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        composer.add(inputScroll, BorderLayout.CENTER);

        inputArea.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "simmeeting-send");
        inputArea.getActionMap().put("simmeeting-send", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onSendClicked();
            }
        });
        inputArea.getInputMap(JComponent.WHEN_FOCUSED).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "insert-break");

        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.Y_AXIS));
        sendButton.setPreferredSize(new Dimension(108, 34));
        sendButton.setMaximumSize(new Dimension(108, 34));
        sendButton.setFont(Theme.font(13, Font.BOLD));
        sendButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        sendButton.addActionListener(e -> onSendClicked());
        voiceButton.setPreferredSize(new Dimension(108, 34));
        voiceButton.setMaximumSize(new Dimension(108, 34));
        voiceButton.setFont(Theme.font(13, Font.BOLD));
        voiceButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        voiceButton.addActionListener(e -> onVoiceClicked());
        buttons.add(sendButton);
        buttons.add(Box.createVerticalStrut(6));
        buttons.add(voiceButton);
        composer.add(buttons, BorderLayout.EAST);

        hintLabel.setFont(Theme.font(12, Font.PLAIN));
        hintLabel.setForeground(Theme.MUTED);
        hintLabel.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        composer.add(hintLabel, BorderLayout.SOUTH);
        outer.add(composer, BorderLayout.CENTER);
        return outer;
    }

    // ------------------------------------------------------------- chat bubbles

    private void renderExistingMessages() {
        for (Message message : meeting.getMessages()) {
            addMessageComponent(message, false);
        }
        scrollToBottom();
    }

    private void addChatComponent(Component component) {
        if (component instanceof JComponent jc) {
            Dimension pref = jc.getPreferredSize();
            jc.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
        }
        int insertAt = Math.max(0, chatList.getComponentCount() - 1);
        chatList.add(component, insertAt);
        scrollToBottom();
    }

    private void scrollToBottom() {
        Runnable scroll = () -> {
            chatList.revalidate();
            // 同步触发布局，让滚动条最大值按新气泡高度更新后再滚到底；
            // 再排一次 invokeLater 兜底处理延迟布局（高 DPI/大字体下尤其需要）。
            chatScroll.validate();
            JScrollBar bar = chatScroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
            chatScroll.getViewport().repaint();
        };
        if (SwingUtilities.isEventDispatchThread()) {
            scroll.run();
            SwingUtilities.invokeLater(scroll);
        } else {
            SwingUtilities.invokeLater(() -> {
                scroll.run();
                SwingUtilities.invokeLater(scroll);
            });
        }
    }

    private void addMessageComponent(Message message, boolean scroll) {
        if (message.isSystem()) {
            appendPill(message.getContent(), new Color(0xE6E4DC), Theme.MUTED);
        } else {
            appendBubble(message);
        }
        if (scroll) {
            scrollToBottom();
        }
    }

    private void appendBubble(Message message) {
        boolean user = !message.isAi();
        Role role = services.roleService().findById(message.getSpeakerRoleId()).orElse(null);
        Color color = role == null ? Theme.PRIMARY : Color.decode(role.getColorHex());
        String modeLabel = message.getType() == MessageType.VOICE ? "语音" : "文字";
        String time = TimeUtil.shortTime(message.getTimestamp());
        String header = user
                ? "你 · " + message.getSpeakerRoleId() + " " + message.getSpeakerName() + " · " + time + " · " + modeLabel
                : message.getSpeakerName() + " · " + message.getSpeakerTitle() + " · " + time + " · " + modeLabel;

        Font contentFont = Theme.font(14, Font.PLAIN);
        FontMetrics fm = getFontMetrics(contentFont);
        int maxLine = 0;
        for (String line : message.getContent().split("\\n")) {
            maxLine = Math.max(maxLine, fm.stringWidth(line));
        }
        int htmlWidth = Math.max(44, Math.min(430, maxLine + 6));

        RoundedPanel bubble = new RoundedPanel(new BorderLayout(), user ? Theme.USER_BUBBLE : Theme.SURFACE,
                user ? null : Theme.BORDER, 16);
        bubble.setBorder(BorderFactory.createEmptyBorder(9, 13, 11, 13));
        JLabel headerLabel = new JLabel(header);
        headerLabel.setFont(Theme.font(12, Font.BOLD));
        headerLabel.setForeground(user ? new Color(0xCDE4DA) : color);
        headerLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        bubble.add(headerLabel, BorderLayout.NORTH);
        JLabel content = new JLabel(HtmlUtil.bubbleHtml(message.getContent(), htmlWidth));
        content.setFont(contentFont);
        content.setForeground(user ? Color.WHITE : Theme.INK);
        content.setVerticalAlignment(JLabel.TOP);
        bubble.add(content, BorderLayout.CENTER);
        bubble.setAlignmentY(Component.TOP_ALIGNMENT);
        Dimension bubbleSize = bubble.getPreferredSize();
        bubble.setPreferredSize(bubbleSize);
        bubble.setMaximumSize(bubbleSize);

        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
        AvatarLabel avatar = new AvatarLabel(message.getSpeakerName(), color, 34);
        avatar.setAlignmentY(Component.TOP_ALIGNMENT);
        if (user) {
            row.add(Box.createHorizontalGlue());
            row.add(bubble);
            row.add(Box.createHorizontalStrut(9));
            row.add(avatar);
        } else {
            row.add(avatar);
            row.add(Box.createHorizontalStrut(9));
            row.add(bubble);
            row.add(Box.createHorizontalGlue());
        }
        addChatComponent(row);
    }

    private JPanel appendPill(String text, Color fill, Color fg) {
        Font font = Theme.font(12, Font.PLAIN);
        FontMetrics fm = getFontMetrics(font);
        int estimated = fm.stringWidth(text == null ? "" : text) + 4;
        int width = Math.max(60, Math.min(620, estimated));
        RoundedPanel pill = new RoundedPanel(new BorderLayout(), fill, null, 14);
        pill.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        JLabel label = new JLabel(HtmlUtil.bubbleHtml(text, width));
        label.setFont(font);
        label.setForeground(fg);
        pill.add(label, BorderLayout.CENTER);
        JPanel wrapper = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 3));
        wrapper.setOpaque(false);
        wrapper.add(pill);
        addChatComponent(wrapper);
        return wrapper;
    }

    private void appendSystemPill(String text) {
        appendPill(text, new Color(0xE6E4DC), Theme.MUTED);
        scrollToBottom();
    }

    private void showPending(String text) {
        clearPending();
        pendingPanel = appendPill(text, Theme.PRIMARY_LIGHT, Theme.PRIMARY);
    }

    private void clearPending() {
        if (pendingPanel != null) {
            chatList.remove(pendingPanel);
            pendingPanel = null;
            chatList.revalidate();
            chatList.repaint();
        }
    }

    // --------------------------------------------------------------- send flow

    private void onSendClicked() {
        if (busy || recording) {
            return;
        }
        String raw = inputArea.getText();
        inputArea.setText("");
        handleInput(raw);
    }

    private void handleInput(String raw) {
        handleInput(raw, false);
    }

    private void handleInput(String raw, boolean fromVoice) {
        String input = raw == null ? "" : raw.trim();
        if (input.isEmpty()) {
            appendSystemPill("发言内容为空。请输入要讨论的内容，或输入 /help 查看可用命令。");
            return;
        }
        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.equals("/help")) {
            appendSystemPill("可用命令：@姓名 指定回应（如 @王工，最多 2 位）；/switch 角色编号 切换角色（如 /switch R03，需二次确认并写入记录）；"
                    + "/end 结束会议并生成纪要；/help 查看帮助。Enter 发送，Shift+Enter 换行。");
            return;
        }
        if (lower.equals("/end")) {
            confirmEndMeeting();
            return;
        }
        if (lower.startsWith("/switch")) {
            handleSwitchCommand(input.length() > 7 ? input.substring(7).trim() : "");
            return;
        }
        if (input.startsWith("/")) {
            String command = input.split("\\s+")[0];
            appendSystemPill("未知命令“" + command + "”。可用命令：/switch 角色编号、/end、/help。输入 /help 查看完整说明。");
            return;
        }
        sendInput(input, fromVoice);
    }

    private void sendInput(String input, boolean fromVoice) {
        if (meeting.isFinished()) {
            appendSystemPill("会议已结束，不能再发言。请点击“查看历史会议”或新建一场会议。");
            return;
        }
        final boolean speakEnabled = autoSpeakBox.isSelected();
        showPending(speakEnabled ? "AI 正在思考并合成语音，请稍候…" : "正在邀请 AI 角色回应…");
        busy = true;
        updateControls();
        new SwingWorker<TurnResult, UiEvent>() {
            @Override
            protected TurnResult doInBackground() throws Exception {
                return meetingService().processTurn(meeting, input, new TurnListener() {
                    @Override
                    public void onUserMessage(Message message) {
                        publish(new UiEvent(EV_USER, message, null, null));
                    }

                    @Override
                    public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                        return chooseAiDelivery(aiRole, content, speakEnabled,
                                notice -> publish(new UiEvent(EV_NOTICE, null, null, notice)));
                    }

                    @Override
                    public void onAiMessage(Message message, Role aiRole) {
                        publish(new UiEvent(EV_AI, message, aiRole, null));
                    }

                    @Override
                    public void onNotice(String notice) {
                        publish(new UiEvent(EV_NOTICE, null, null, notice));
                    }
                }, fromVoice);
            }

            @Override
            protected void process(List<UiEvent> chunks) {
                for (UiEvent event : chunks) {
                    switch (event.kind()) {
                        case EV_USER -> {
                            clearPending();
                            appendBubble(event.message());
                        }
                        case EV_AI -> {
                            if (event.message().getType() == MessageType.VOICE) {
                                enqueueVoiceBubble(event);
                            } else {
                                enqueueAiEvent(event);
                            }
                        }
                        case EV_NOTICE -> appendSystemPill(event.notice());
                        default -> {
                        }
                    }
                }
            }

            @Override
            protected void done() {
                try {
                    TurnResult result = get();
                    updateHeader();
                    Runnable finish = () -> {
                        if (disposed) {
                            return;
                        }
                        clearPending();
                        busy = false;
                        updateHeader();
                        updateControls();
                        scrollToBottom();
                        if (result.reachedTarget()) {
                            appendSystemPill("已完成目标轮数（" + result.round() + " / " + meeting.getTargetRounds()
                                    + "）。请点击“结束会议”或输入 /end 生成纪要并保存记录。");
                        }
                    };
                    if (services.voiceService().isSpeaking()) {
                        showPending("AI 正在语音播报，请稍候…");
                        waitUntilIdleThen(finish);
                    } else if (hasPendingAiEvents()) {
                        waitUntilIdleThen(finish);
                    } else {
                        finish.run();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    if (!disposed) {
                        clearPending();
                        busy = false;
                        appendSystemPill("发送被中断。请重新发送一次；如仍失败，请重启程序后继续。");
                        updateControls();
                    }
                } catch (ExecutionException e) {
                    if (!disposed) {
                        clearPending();
                        busy = false;
                        Throwable cause = e.getCause() == null ? e : e.getCause();
                        appendSystemPill(cause instanceof TeamSimException ts ? ts.getDisplayMessage()
                                : "发送失败：发生了未预期错误（" + cause.getClass().getSimpleName()
                                + "）。请重试一次；若仍失败，请重启程序，会议草稿已保存在 data/meetings/drafts/。");
                        updateControls();
                    }
                }
            }
        }.execute();
    }

    // ----------------------------------------------------------- role switching

    private void handleSwitchCommand(String query) {
        if (query.isEmpty()) {
            appendSystemPill("用法：/switch 角色编号，例如 /switch R03 或 /switch 3。切换前会二次确认，并写入会议记录。可用角色："
                    + roleSummary() + "。");
            return;
        }
        Optional<Role> resolved = services.roleService().resolve(query);
        if (resolved.isEmpty()) {
            appendSystemPill("未找到角色“" + query + "”。请使用编号 R01-R07（或 1-7），例如 /switch R03。可用角色："
                    + roleSummary() + "。");
            return;
        }
        Role target = resolved.get();
        if (target.getId().equals(currentRole.getId())) {
            appendSystemPill("你当前已经是 " + currentRole.getDisplayName() + "，无需重复切换。");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "确认将你的角色从 " + currentRole.getDisplayName() + " 切换为 " + target.getDisplayName() + "？\n\n"
                        + "切换后：\n"
                        + "· AI 将不再扮演 " + target.getName() + "，也不会替你发言；\n"
                        + "· 本次切换会写入会议记录，并保留在最终纪要中。",
                "二次确认：切换角色", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            appendSystemPill("已取消角色切换，当前角色仍为 " + currentRole.getDisplayName() + "。");
            return;
        }
        try {
            RoleSwitchResult result = meetingService().applyRoleSwitch(meeting, target.getId());
            currentRole = result.toRole();
            updateHeader();
            updateControls();
            listener.onRoleChanged(currentRole);
            appendSystemPill(result.systemMessage().getContent());
            appendSystemPill("已切换为 " + currentRole.getDisplayName() + "。后续由你代表该角色发言，其他 AI 角色不会替你发言。");
        } catch (TeamSimException e) {
            appendSystemPill(e.getDisplayMessage());
        } catch (RuntimeException e) {
            appendSystemPill("角色切换失败：发生了未预期错误（" + e.getClass().getSimpleName()
                    + "）。当前角色未改变，请重试；若仍失败，请重启程序。");
        }
    }

    private String roleSummary() {
        return services.roleService().list().stream()
                .map(r -> r.getId() + " " + r.getName() + "（" + r.getTitle() + "）")
                .collect(Collectors.joining("、"));
    }

    // -------------------------------------------------------------- finish flow

    private void confirmEndMeeting() {
        if (meeting.isFinished()) {
            listener.onLeaveToHistory();
            return;
        }
        if (busy || recording) {
            appendSystemPill("当前正在生成回复、连接语音或录音中，请等待本轮完成后再结束会议。");
            return;
        }
        if (meeting.getCurrentRound() < 1) {
            appendSystemPill("会议还没有任何发言，无法生成纪要。请先完成至少一轮讨论，再结束会议。");
            return;
        }
        String message = meeting.getCurrentRound() < meeting.getTargetRounds()
                ? "当前完成 " + meeting.getCurrentRound() + " / " + meeting.getTargetRounds()
                + " 轮，尚未达到目标轮数。\n提前结束仍会走完纪要流程：生成讨论要点、结论和待办事项并保存记录。\n\n确认结束会议？"
                : "已完成 " + meeting.getCurrentRound() + " / " + meeting.getTargetRounds()
                + " 轮讨论。\n确认结束会议并生成纪要、保存记录？";
        int choice = JOptionPane.showConfirmDialog(this, message, "结束会议",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.YES_OPTION) {
            finishMeetingInBackground();
        }
    }

    private void finishMeetingInBackground() {
        busy = true;
        updateControls();
        showPending("正在生成会议纪要并保存记录…");
        new SwingWorker<Meeting, Void>() {
            @Override
            protected Meeting doInBackground() throws Exception {
                return meetingService().finishMeeting(meeting);
            }

            @Override
            protected void done() {
                clearPending();
                busy = false;
                try {
                    Meeting finished = get();
                    updateHeader();
                    updateControls();
                    SummaryDialog dialog = new SummaryDialog(SwingUtilities.getWindowAncestor(MeetingPanel.this),
                            finished, services.meetingRepository().jsonPathOf(finished),
                            services.meetingRepository().textPathOf(finished));
                    dialog.setVisible(true);
                    listener.onLeaveToHistory();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    appendSystemPill("结束会议被中断。请重试一次；若仍失败，请重启程序后重新结束会议。");
                    updateControls();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    appendSystemPill(cause instanceof TeamSimException ts ? ts.getDisplayMessage()
                            : "结束会议失败：发生了未预期错误（" + cause.getClass().getSimpleName()
                            + "）。会议仍保持进行中，请重试；若仍失败，请检查 data 目录权限。");
                    updateControls();
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------- voice

    private void onVoiceClicked() {
        if (busy) {
            return;
        }
        if (meeting.isFinished()) {
            appendSystemPill("会议已结束，不能再语音发言。请新建会议或查看历史记录。");
            return;
        }
        if (recording) {
            stopVoiceAndSend();
        } else {
            startVoiceCapture();
        }
    }

    private void startVoiceCapture() {
        busy = true;
        updateControls();
        showVoiceBanner("正在连接语音服务（" + services.voiceService().providerName() + "）…");
        new SwingWorker<VoiceInputSession, String>() {
            @Override
            protected VoiceInputSession doInBackground() throws Exception {
                return services.voiceService().startInput(partial -> publish(partial));
            }

            @Override
            protected void process(List<String> chunks) {
                if (chunks.isEmpty()) {
                    return;
                }
                String partial = chunks.get(chunks.size() - 1);
                if (recording) {
                    showVoiceBanner("正在聆听：" + partial);
                } else if (busy) {
                    showVoiceBanner("正在连接语音服务… " + partial);
                }
            }

            @Override
            protected void done() {
                busy = false;
                try {
                    activeSession = get();
                    recording = true;
                    autoSpeakBox.setSelected(true);
                    showVoiceBanner("正在聆听，请说话… 说完后点击“结束并发送”。");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    hideVoiceBanner();
                    appendSystemPill("语音连接被中断。请重试一次；若仍失败，请直接用文字发言继续会议。");
                } catch (ExecutionException e) {
                    hideVoiceBanner();
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    appendSystemPill(cause instanceof TeamSimException ts ? ts.getDisplayMessage()
                            : "语音输入启动失败：发生了未预期错误（" + cause.getClass().getSimpleName()
                            + "）。请重试；若仍失败，请直接用文字发言继续会议。");
                }
                updateControls();
            }
        }.execute();
    }

    private void stopVoiceAndSend() {
        if (!recording || activeSession == null || busy) {
            return;
        }
        final VoiceInputSession session = activeSession;
        activeSession = null;
        recording = false;
        busy = true;
        updateControls();
        showVoiceBanner("正在识别语音…");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return session.finish();
            }

            @Override
            protected void done() {
                busy = false;
                try {
                    String text = get();
                    hideVoiceBanner();
                    updateControls();
                    if (text == null || text.trim().isEmpty()) {
                        appendSystemPill("没有识别到语音内容。请靠近麦克风后重试，或直接用文字输入。");
                        return;
                    }
                    handleInput(text, true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    hideVoiceBanner();
                    appendSystemPill("语音识别被中断。请重试一次；若仍失败，请直接用文字发言继续会议。");
                    updateControls();
                } catch (ExecutionException e) {
                    hideVoiceBanner();
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    appendSystemPill(cause instanceof TeamSimException ts ? ts.getDisplayMessage()
                            : "语音识别失败：发生了未预期错误（" + cause.getClass().getSimpleName()
                            + "）。请重试；若仍失败，请直接用文字发言继续会议。");
                    updateControls();
                }
            }
        }.execute();
    }

    private void showVoiceBanner(String text) {
        voiceBannerLabel.setText("<html>" + HtmlUtil.escape(text) + "</html>");
        voiceBanner.setVisible(true);
        voiceBanner.revalidate();
        voiceBanner.repaint();
    }

    private void hideVoiceBanner() {
        voiceBanner.setVisible(false);
    }

    // ------------------------------------------------------------------ states

    private void updateHeader() {
        roundLabel.setText("第 " + meeting.getCurrentRound() + " / " + meeting.getTargetRounds() + " 轮");
        int target = Math.max(1, meeting.getTargetRounds());
        progressBar.setProgress((double) meeting.getCurrentRound() / target);
        roleLabel.setText("你的角色：" + currentRole.getDisplayName());
    }

    private void updateControls() {
        boolean finished = meeting.isFinished();
        boolean inputEnabled = !busy && !recording && !finished;
        inputArea.setEnabled(inputEnabled);
        sendButton.setEnabled(inputEnabled);
        endButton.setEnabled(!busy && !recording);
        endButton.setText(finished ? "查看历史会议" : "结束会议");
        autoSpeakBox.setEnabled(!finished && !busy && !recording);
        voiceButton.setEnabled(!busy && !finished);
        voiceButton.setText(recording ? "结束并发送" : "语音发言");
        voiceButton.setToolTipText(recording ? "点击结束录音，识别完成后自动发送"
                : "点击开始语音发言（" + services.voiceService().providerName() + "）；失败时会提示，可继续用文字发言");

        if (finished) {
            hintLabel.setText("会议已结束，记录已保存到 data/meetings/；可在“历史会议”中查看完整对话、结论和待办。");
        } else if (recording) {
            hintLabel.setText("正在语音发言：请说话，说完点击“结束并发送”。识别失败时会提示，可直接改用文字。");
        } else if (busy) {
            hintLabel.setText("AI 正在思考或处理中，请稍候…（网络超时会重试 1 次，仍失败自动降级 Mock 继续会议）");
        } else {
            hintLabel.setText("<html>@姓名 指定回应（如 @王工） · /switch R03 切换角色（需确认） · /end 结束会议 · "
                    + "Enter 发送，Shift+Enter 换行</html>");
        }
    }

    public boolean isMeetingFinished() {
        return meeting.isFinished();
    }

    /**
     * 离开会议页面前调用：取消未完成的录音并停止播放。
     */
    public void cleanup() {
        disposed = true;
        if (playbackWaitTimer != null) {
            playbackWaitTimer.stop();
            playbackWaitTimer = null;
        }
        if (aiDisplayTimer != null) {
            aiDisplayTimer.stop();
            aiDisplayTimer = null;
        }
        pendingAiEvents.clear();
        pendingVoiceBubbles.clear();
        voiceStartTokens = 0;
        busy = false;
        VoiceInputSession session = activeSession;
        activeSession = null;
        recording = false;
        if (session != null) {
            session.cancel();
        }
        services.voiceService().stopPlayback();
    }
}
