package com.simmeeting.ui;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.config.ConfigFileEditor;
import com.simmeeting.exception.TeamSimException;
import com.simmeeting.exception.VoiceException;
import com.simmeeting.model.Role;
import com.simmeeting.model.User;
import com.simmeeting.service.AppServices;
import com.simmeeting.ui.UiComponents.AppButton;
import com.simmeeting.ui.UiComponents.ButtonKind;
import com.simmeeting.ui.UiComponents.PillLabel;
import com.simmeeting.ui.UiComponents.RoundedPanel;
import com.simmeeting.voice.AudioDevices;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ItemEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * 会前自检页：展示 API Key 导入情况与导入方式、支持安全保存 Key，并选择/测试麦克风输入设备。
 * 位于“选择角色”之后、“新建会议”之前，也可从主界面侧栏再次进入。
 */
public class PreflightPanel extends JPanel {
    private static final int LEFT_WIDTH = 660;
    private static final int RIGHT_WIDTH = 430;
    private static final int LEFT_WRAP = 596;
    private static final int RIGHT_WRAP = 368;

    private final AppServices services;
    private final User user;
    private final Role role;
    private final Runnable onContinue;
    private final Runnable onChangeRole;
    private final Runnable onLogout;

    private final JPanel deepseekPillHolder = new JPanel(new BorderLayout());
    private final JPanel doubaoPillHolder = new JPanel(new BorderLayout());
    private final JLabel deepseekDetailLabel = new JLabel();
    private final JLabel doubaoDetailLabel = new JLabel();
    private final JLabel configPathLabel = new JLabel();
    private final JPasswordField deepseekKeyField = new JPasswordField();
    private final JPasswordField doubaoKeyField = new JPasswordField();
    private final JLabel keyMessageLabel = new JLabel(" ");
    private final JComboBox<String> deviceBox = new JComboBox<>();
    private final JLabel micModeLabel = new JLabel();
    private final JLabel deviceSavedLabel = new JLabel();
    private final JLabel testResultLabel = new JLabel(" ");
    private final AppButton testButton = new AppButton("测试输入", ButtonKind.SECONDARY).compact();
    private final AppButton refreshDevicesButton = new AppButton("刷新设备", ButtonKind.SECONDARY).compact();
    private final JLabel bottomSummaryLabel = new JLabel(" ");
    private final JLabel bottomMessageLabel = new JLabel(" ");
    private final List<RoundedPanel> sizedCards = new ArrayList<>();
    private final List<AudioDevices.InputDevice> devices = new ArrayList<>();
    private final List<String> deviceKeys = new ArrayList<>();
    private JPanel leftColumn;
    private JPanel rightColumn;
    private JPanel columnsPanel;
    private boolean updatingDevices;

    public PreflightPanel(AppServices services, User user, Role role, Runnable onContinue,
                          Runnable onChangeRole, Runnable onLogout) {
        this.services = services;
        this.user = user;
        this.role = role;
        this.onContinue = onContinue;
        this.onChangeRole = onChangeRole;
        this.onLogout = onLogout;
        setLayout(new BorderLayout());
        setBackground(Theme.BG);
        add(buildTopBar(), BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);
        add(buildBottomBar(), BorderLayout.SOUTH);
        refreshAll();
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
        JLabel account = new JLabel("已登录：" + user.getUsername() + "　当前角色：" + role.getDisplayName());
        account.setFont(Theme.font(13, Font.PLAIN));
        account.setForeground(Theme.MUTED);
        right.add(account);
        right.add(Box.createHorizontalStrut(12));
        AppButton changeRole = new AppButton("更换角色", ButtonKind.GHOST).compact();
        changeRole.addActionListener(e -> onChangeRole.run());
        right.add(changeRole);
        right.add(Box.createHorizontalStrut(6));
        AppButton logout = new AppButton("退出登录", ButtonKind.GHOST).compact();
        logout.addActionListener(e -> onLogout.run());
        right.add(logout);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private Component buildContent() {
        JPanel inner = new JPanel();
        inner.setLayout(new BoxLayout(inner, BoxLayout.Y_AXIS));
        inner.setBackground(Theme.BG);
        inner.setBorder(BorderFactory.createEmptyBorder(6, 28, 14, 28));

        JLabel title = new JLabel("会前自检");
        title.setFont(Theme.font(25, Font.BOLD));
        title.setForeground(Theme.INK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel sub = new JLabel("确认 API Key 的导入情况与导入方式，并选择语音发言使用的麦克风设备。未配置 Key 时仍可使用 Mock 对话与离线文件语音完整演示。");
        sub.setFont(Theme.font(13, Font.PLAIN));
        sub.setForeground(Theme.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        inner.add(title);
        inner.add(Box.createVerticalStrut(6));
        inner.add(sub);
        inner.add(Box.createVerticalStrut(16));

        JPanel columns = new JPanel(new BorderLayout(16, 0));
        columns.setOpaque(false);
        columns.setAlignmentX(Component.LEFT_ALIGNMENT);
        columnsPanel = columns;

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.setPreferredSize(new Dimension(LEFT_WIDTH, 10));
        leftColumn = left;
        left.add(buildApiStatusCard());
        left.add(Box.createVerticalStrut(14));
        left.add(buildImportCard());

        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        right.setPreferredSize(new Dimension(RIGHT_WIDTH, 10));
        rightColumn = right;
        right.add(buildMicCard());
        right.add(Box.createVerticalStrut(14));
        right.add(buildGuideCard());

        columns.add(left, BorderLayout.WEST);
        columns.add(right, BorderLayout.CENTER);
        inner.add(columns);
        inner.add(Box.createVerticalGlue());

        JScrollPane scroll = new JScrollPane(inner);
        Theme.styleScrollPane(scroll, Theme.BG);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    private RoundedPanel buildApiStatusCard() {
        RoundedPanel card = cardPanel();
        JLabel title = cardTitle("API Key 导入情况");
        card.add(title, BorderLayout.NORTH);
        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        JLabel hint = bodyLabel("仅展示是否已导入、来源与当前运行模式，不回显任何密钥内容。", LEFT_WRAP, Theme.MUTED);
        body.add(hint);
        body.add(Box.createVerticalStrut(10));

        RoundedPanel dsBlock = new RoundedPanel(new BorderLayout(0, 4), Theme.SURFACE_ALT, Theme.BORDER, 12);
        dsBlock.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        dsBlock.setAlignmentX(Component.LEFT_ALIGNMENT);
        dsBlock.setMaximumSize(new Dimension(Integer.MAX_VALUE, 150));
        JPanel dsTop = new JPanel(new BorderLayout());
        dsTop.setOpaque(false);
        JLabel dsName = new JLabel("DeepSeek 对话");
        dsName.setFont(Theme.font(14, Font.BOLD));
        dsName.setForeground(Theme.INK);
        dsTop.add(dsName, BorderLayout.WEST);
        deepseekPillHolder.setOpaque(false);
        dsTop.add(deepseekPillHolder, BorderLayout.EAST);
        dsBlock.add(dsTop, BorderLayout.NORTH);
        deepseekDetailLabel.setFont(Theme.font(12, Font.PLAIN));
        deepseekDetailLabel.setForeground(Theme.INK_SOFT);
        deepseekDetailLabel.setVerticalAlignment(JLabel.TOP);
        dsBlock.add(deepseekDetailLabel, BorderLayout.CENTER);
        body.add(dsBlock);
        body.add(Box.createVerticalStrut(10));

        RoundedPanel dbBlock = new RoundedPanel(new BorderLayout(0, 4), Theme.SURFACE_ALT, Theme.BORDER, 12);
        dbBlock.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        dbBlock.setAlignmentX(Component.LEFT_ALIGNMENT);
        dbBlock.setMaximumSize(new Dimension(Integer.MAX_VALUE, 180));
        JPanel dbTop = new JPanel(new BorderLayout());
        dbTop.setOpaque(false);
        JLabel dbName = new JLabel("豆包语音（流式 ASR / TTS）");
        dbName.setFont(Theme.font(14, Font.BOLD));
        dbName.setForeground(Theme.INK);
        dbTop.add(dbName, BorderLayout.WEST);
        doubaoPillHolder.setOpaque(false);
        dbTop.add(doubaoPillHolder, BorderLayout.EAST);
        dbBlock.add(dbTop, BorderLayout.NORTH);
        doubaoDetailLabel.setFont(Theme.font(12, Font.PLAIN));
        doubaoDetailLabel.setForeground(Theme.INK_SOFT);
        doubaoDetailLabel.setVerticalAlignment(JLabel.TOP);
        dbBlock.add(doubaoDetailLabel, BorderLayout.CENTER);
        body.add(dbBlock);
        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private RoundedPanel buildImportCard() {
        RoundedPanel card = cardPanel();
        card.add(cardTitle("导入方式与 Key 录入"), BorderLayout.NORTH);
        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        configPathLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        configPathLabel.setFont(Theme.font(12, Font.PLAIN));
        configPathLabel.setForeground(Theme.MUTED);
        body.add(configPathLabel);
        body.add(Box.createVerticalStrut(10));

        JLabel formHint = bodyLabel("方式 1：在下方录入 Key 并保存（仅写入本机 config.properties，密码框遮罩，不写日志、不回显）。"
                + "留空表示不修改已导入的 Key。", LEFT_WRAP, Theme.INK_SOFT);
        body.add(formHint);
        body.add(Box.createVerticalStrut(8));

        JLabel dsLabel = fieldLabel("DeepSeek API Key");
        body.add(dsLabel);
        body.add(Box.createVerticalStrut(4));
        deepseekKeyField.setToolTipText("留空表示不修改；保存后只显示导入状态，不回显 Key");
        body.add(inputRow(deepseekKeyField));
        body.add(Box.createVerticalStrut(8));

        JLabel dbLabel = fieldLabel("豆包语音 API Key（流式识别 2.0 + 语音合成 2.0）");
        body.add(dbLabel);
        body.add(Box.createVerticalStrut(4));
        doubaoKeyField.setToolTipText("留空表示不修改；保存后只显示导入状态，不回显 Key");
        body.add(inputRow(doubaoKeyField));
        body.add(Box.createVerticalStrut(10));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        AppButton saveButton = new AppButton("保存 Key 并重新检测", ButtonKind.PRIMARY).compact();
        saveButton.setPreferredSize(new Dimension(190, 34));
        saveButton.addActionListener(e -> saveAndReload(false));
        buttons.add(saveButton);
        buttons.add(Box.createHorizontalStrut(8));
        AppButton openConfig = new AppButton("打开配置位置", ButtonKind.SECONDARY).compact();
        openConfig.setPreferredSize(new Dimension(130, 34));
        openConfig.addActionListener(e -> openConfigFolder());
        buttons.add(openConfig);
        body.add(buttons);
        body.add(Box.createVerticalStrut(6));

        keyMessageLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        keyMessageLabel.setFont(Theme.font(12, Font.PLAIN));
        keyMessageLabel.setForeground(Theme.INK_SOFT);
        body.add(keyMessageLabel);
        body.add(Box.createVerticalStrut(8));

        String more = "<b>方式 2：手动编辑 config.properties</b><br>"
                + "DeepSeek：<font color='#1C5D4A'>deepseek.apiKey=你的Key</font><br>"
                + "豆包新版：<font color='#1C5D4A'>doubao.apiKey=你的Key</font>；旧版：<font color='#1C5D4A'>doubao.appId</font> + "
                + "<font color='#1C5D4A'>doubao.accessToken</font>，并设置 doubao.asr.mode=sauc、doubao.tts.mode=v1。<br>"
                + "<b>方式 3：环境变量</b>（优先级高于配置文件）<br>"
                + "DEEPSEEK_API_KEY、DOUBAO_API_KEY（旧版 DOUBAO_APP_ID、DOUBAO_ACCESS_TOKEN），重启或点击“重新检测”生效。";
        JLabel moreLabel = new JLabel(HtmlUtil.wrapHtml(more, LEFT_WRAP, "#33423B"));
        moreLabel.setFont(Theme.font(12, Font.PLAIN));
        moreLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(moreLabel);
        body.add(Box.createVerticalStrut(8));

        JLabel security = bodyLabel("安全提示：config.properties 已被 .gitignore 忽略；输入框为密码遮罩，保存后立即清空，程序日志不会记录 Key。"
                + "请不要截图、提交或把该文件发给他人；在公用电脑上请使用后退出登录并清理该文件。", LEFT_WRAP, Theme.WARN);
        body.add(security);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private RoundedPanel buildMicCard() {
        RoundedPanel card = cardPanel();
        card.add(cardTitle("麦克风输入设备"), BorderLayout.NORTH);
        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));

        JLabel desc = bodyLabel("选择“语音发言”使用的麦克风。选择结果会写入本机配置的 audio.inputDevice 项，下次启动继续生效。", RIGHT_WRAP, Theme.INK_SOFT);
        body.add(desc);
        body.add(Box.createVerticalStrut(8));

        deviceBox.setFont(Theme.font(13, Font.PLAIN));
        deviceBox.setBackground(Theme.SURFACE);
        deviceBox.setForeground(Theme.INK);
        deviceBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        deviceBox.setPreferredSize(new Dimension(RIGHT_WRAP, 36));
        deviceBox.setMaximumSize(new Dimension(RIGHT_WRAP, 36));
        deviceBox.addItemListener(e -> {
            if (e.getStateChange() == ItemEvent.SELECTED && !updatingDevices) {
                testResultLabel.setText(" ");
                updateMicLabels();
            }
        });
        body.add(deviceBox);
        body.add(Box.createVerticalStrut(6));

        micModeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        micModeLabel.setFont(Theme.font(12, Font.PLAIN));
        micModeLabel.setForeground(Theme.MUTED);
        body.add(micModeLabel);
        body.add(Box.createVerticalStrut(6));

        deviceSavedLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        deviceSavedLabel.setFont(Theme.font(12, Font.PLAIN));
        deviceSavedLabel.setForeground(Theme.MUTED);
        body.add(deviceSavedLabel);
        body.add(Box.createVerticalStrut(8));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        testButton.setText("测试输入（约 1.5 秒）");
        testButton.setPreferredSize(new Dimension(150, 34));
        testButton.setToolTipText("只读取音量电平，不发起语音识别请求，不消耗识别时长");
        testButton.addActionListener(e -> testMicrophone());
        buttons.add(testButton);
        buttons.add(Box.createHorizontalStrut(8));
        refreshDevicesButton.setPreferredSize(new Dimension(96, 34));
        refreshDevicesButton.addActionListener(e -> {
            refreshDevices();
            setInlineMessage("已刷新麦克风设备列表。", false);
        });
        buttons.add(refreshDevicesButton);
        body.add(buttons);
        body.add(Box.createVerticalStrut(6));

        testResultLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        testResultLabel.setFont(Theme.font(12, Font.PLAIN));
        testResultLabel.setForeground(Theme.INK_SOFT);
        body.add(testResultLabel);

        card.add(body, BorderLayout.CENTER);
        return card;
    }

    private RoundedPanel buildGuideCard() {
        RoundedPanel card = cardPanel();
        card.add(cardTitle("首次接入提示"), BorderLayout.NORTH);
        String guide = "1. DeepSeek：在 DeepSeek 开放平台创建 API Key，粘贴到本页“DeepSeek API Key”并保存。<br>"
                + "2. 豆包语音：在豆包语音控制台左上角选择与 API Key 相同的项目，进入“开通管理”开通"
                + "“流式语音识别 2.0”和“语音合成 2.0”（本程序默认 realtime + TTS 2.0）。<br>"
                + "3. 在“API Key 管理”创建 Key，粘贴到本页“豆包语音 API Key”并保存；保存后点击“测试输入”确认麦克风有声音。<br>"
                + "4. 未导入 Key 时仍可用 Mock 对话与离线文件语音完整演示，不会报错退出。";
        JLabel label = new JLabel(HtmlUtil.wrapHtml(guide, RIGHT_WRAP, "#33423B"));
        label.setFont(Theme.font(12, Font.PLAIN));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(label, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildBottomBar() {
        JPanel bar = new JPanel(new BorderLayout(14, 0));
        bar.setBackground(Theme.SURFACE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(12, 28, 12, 28)));

        JPanel leftText = new JPanel();
        leftText.setOpaque(false);
        leftText.setLayout(new BoxLayout(leftText, BoxLayout.Y_AXIS));
        bottomSummaryLabel.setFont(Theme.font(13, Font.BOLD));
        bottomSummaryLabel.setForeground(Theme.INK_SOFT);
        bottomSummaryLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottomMessageLabel.setFont(Theme.font(12, Font.PLAIN));
        bottomMessageLabel.setForeground(Theme.MUTED);
        bottomMessageLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        leftText.add(bottomSummaryLabel);
        leftText.add(Box.createVerticalStrut(2));
        leftText.add(bottomMessageLabel);
        bar.add(leftText, BorderLayout.CENTER);

        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.X_AXIS));
        AppButton reload = new AppButton("重新检测", ButtonKind.SECONDARY).compact();
        reload.setPreferredSize(new Dimension(104, 36));
        reload.addActionListener(e -> reloadOnly());
        buttons.add(reload);
        buttons.add(Box.createHorizontalStrut(10));
        AppButton enter = new AppButton("进入新建会议", ButtonKind.PRIMARY);
        enter.setPreferredSize(new Dimension(190, 42));
        enter.addActionListener(e -> saveAndReload(true));
        buttons.add(enter);
        bar.add(buttons, BorderLayout.EAST);
        return bar;
    }

    // --------------------------------------------------------------- helpers

    private RoundedPanel cardPanel() {
        RoundedPanel card = new RoundedPanel(new BorderLayout(0, 10), Theme.SURFACE, Theme.BORDER, 16);
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        sizedCards.add(card);
        return card;
    }

    private static JLabel cardTitle(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(16, Font.BOLD));
        label.setForeground(Theme.INK);
        return label;
    }

    private static JLabel bodyLabel(String text, int width, Color color) {
        String hex = String.format("#%06X", color.getRGB() & 0xFFFFFF);
        JLabel label = new JLabel(HtmlUtil.wrapHtml(HtmlUtil.escape(text), width, hex));
        label.setFont(Theme.font(12, Font.PLAIN));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(12, Font.BOLD));
        label.setForeground(Theme.INK_SOFT);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private JPanel inputRow(JPasswordField field) {
        RoundedPanel wrapper = UiComponents.wrapInput(field, 38);
        wrapper.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrapper.setPreferredSize(new Dimension(LEFT_WRAP, 38));
        wrapper.setMaximumSize(new Dimension(LEFT_WRAP, 38));
        field.setEchoChar('●');
        field.putClientProperty("JPasswordField.cutCopyAllowed", Boolean.FALSE);
        return wrapper;
    }

    private void setPill(JPanel holder, String text, int level) {
        Color fill;
        Color fg;
        if (level == 0) {
            fill = Theme.PRIMARY_LIGHT;
            fg = Theme.PRIMARY;
        } else if (level == 1) {
            fill = Theme.WARN_BG;
            fg = Theme.WARN;
        } else {
            fill = Theme.DANGER_BG;
            fg = Theme.DANGER;
        }
        holder.removeAll();
        holder.add(new PillLabel(text, fill, fg, 11, true), BorderLayout.CENTER);
        holder.revalidate();
        holder.repaint();
    }

    /**
     * 动态更新 HTML 换行标签时同步记录最大尺寸，避免 BoxLayout 沿用初始占位文本的窄宽度。
     */
    private static void setWrappedLabel(JLabel label, String text, int width, String colorHex) {
        label.setText(HtmlUtil.wrapHtml(HtmlUtil.escape(text), width, colorHex));
        Dimension pref = label.getPreferredSize();
        label.setMaximumSize(new Dimension(width + 4, Math.max(18, pref.height)));
        label.setPreferredSize(new Dimension(width, Math.max(18, pref.height)));
    }

    private static String sourceOf(boolean present, String source) {
        if (!present) {
            return "未导入";
        }
        return source == null || source.isBlank() ? "未知来源" : source;
    }

    private void refreshAll() {
        refreshStatus();
        refreshDevices();
        fixCardSizes();
        revalidate();
        repaint();
    }

    private void fixCardSizes() {
        for (RoundedPanel card : sizedCards) {
            Dimension pref = card.getPreferredSize();
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, pref.height));
        }
        if (leftColumn != null && rightColumn != null && columnsPanel != null) {
            int leftHeight = leftColumn.getLayout().preferredLayoutSize(leftColumn).height;
            int rightHeight = rightColumn.getLayout().preferredLayoutSize(rightColumn).height;
            leftColumn.setPreferredSize(new Dimension(LEFT_WIDTH, leftHeight));
            rightColumn.setPreferredSize(new Dimension(RIGHT_WIDTH, rightHeight));
            int height = Math.max(leftHeight, rightHeight);
            columnsPanel.setPreferredSize(new Dimension(LEFT_WIDTH + 16 + RIGHT_WIDTH, height));
            columnsPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
            columnsPanel.setMinimumSize(new Dimension(0, height));
        }
    }

    private void refreshStatus() {
        AppConfig cfg = services.config();
        AppPaths paths = services.paths();

        boolean ds = cfg.hasDeepSeekKey();
        setPill(deepseekPillHolder, ds ? "已导入" : "未导入", ds ? 0 : 1);
        String dsHtml = "模型：" + HtmlUtil.escape(cfg.deepseekModel())
                + "　来源：" + HtmlUtil.escape(sourceOf(ds, cfg.deepseekKeySource()))
                + "<br>当前运行：" + HtmlUtil.escape(services.llmDisplayName())
                + (services.llmOnlineConfigured() ? "" : "（未导入 Key 时不会发起网络请求）");
        deepseekDetailLabel.setText(HtmlUtil.wrapHtml(dsHtml, LEFT_WRAP - 24, "#33423B"));
        deepseekDetailLabel.setToolTipText(services.llmStatusNote());

        boolean dbKey = cfg.hasDoubaoRealtimeAuth();
        boolean dbLegacy = cfg.hasDoubaoLegacyAuth();
        boolean dbAny = dbKey || dbLegacy;
        boolean dbComplete = cfg.isDoubaoCredentialsComplete();
        if (dbComplete) {
            setPill(doubaoPillHolder, "已导入 · 可用", 0);
        } else if (dbAny) {
            setPill(doubaoPillHolder, "不完整", 1);
        } else {
            setPill(doubaoPillHolder, "未导入", 1);
        }
        StringBuilder db = new StringBuilder();
        db.append("API Key：").append(dbKey ? "已导入（来源：" + sourceOf(true, cfg.doubaoKeySource()) + "）" : "未导入");
        if (dbLegacy) {
            db.append("　旧版 AppID/Token：已导入（来源：").append(sourceOf(true, cfg.doubaoLegacySource())).append("）");
        }
        db.append("<br>运行模式：").append(HtmlUtil.escape(asrLabel(cfg))).append(" + ").append(HtmlUtil.escape(ttsLabel(cfg)))
                .append("　当前语音：").append(HtmlUtil.escape(services.voiceDisplayName()));
        if (!services.voiceCloudActive()) {
            db.append("（当前使用离线文件语音；补齐凭据并保存后启用豆包）");
        }
        doubaoDetailLabel.setText(HtmlUtil.wrapHtml(db.toString(), LEFT_WRAP - 24, "#33423B"));
        doubaoDetailLabel.setToolTipText(services.voiceStatusNote());

        Path configFile = paths.configFile();
        boolean exists = Files.isRegularFile(configFile);
        String pathText = "配置文件：" + configFile
                + (exists ? "（已存在，已加入 .gitignore，不会提交到 git）"
                : "（尚未创建；保存 Key 或麦克风选择后会自动从 config.example.properties 创建，且不会提交到 git）");
        configPathLabel.setText(HtmlUtil.wrapHtml(HtmlUtil.escape(pathText), LEFT_WRAP, "#66746E"));

        String micLabel = cfg.audioInputDevice().isBlank() ? "系统默认" : cfg.audioInputDevice();
        bottomSummaryLabel.setText("当前：DeepSeek " + (ds ? "已导入" : "未导入（Mock）")
                + " · 豆包语音 " + (dbComplete ? "已就绪" : "未就绪（文件语音）")
                + " · 麦克风 " + micLabel);
        bottomMessageLabel.setText(services.voiceCloudActive() || services.llmOnlineConfigured()
                ? "修改 Key 或麦克风后点击“重新检测”或“进入新建会议”，将热重载服务并立即生效。"
                : "当前离线模式也可完整演示；填写 Key 后无需重启即可热重载生效。");
    }

    private static String asrLabel(AppConfig cfg) {
        return "sauc".equals(cfg.asrMode()) ? "SAUC 流式 ASR" : "实时 ASR 2.0";
    }

    private static String ttsLabel(AppConfig cfg) {
        String mode = cfg.ttsMode();
        return "v1".equals(mode) ? "TTS V1" : "v3".equals(mode) ? "TTS 3.0" : "TTS 2.0";
    }

    private void refreshDevices() {
        String configured = services.config().audioInputDevice();
        devices.clear();
        devices.addAll(AudioDevices.listInputDevices());
        updatingDevices = true;
        try {
            DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
            deviceKeys.clear();
            model.addElement("系统默认输入设备（由系统决定）");
            deviceKeys.add("");
            boolean configuredFound = configured.isBlank();
            for (AudioDevices.InputDevice device : devices) {
                model.addElement(device.name());
                deviceKeys.add(device.name());
                if (device.name().equals(configured)) {
                    configuredFound = true;
                }
            }
            if (!configuredFound) {
                model.addElement(configured + "（当前未检测到）");
                deviceKeys.add(configured);
            }
            deviceBox.setModel(model);
            int index = 0;
            for (int i = 0; i < deviceKeys.size(); i++) {
                if (deviceKeys.get(i).equals(configured)) {
                    index = i;
                    break;
                }
            }
            deviceBox.setSelectedIndex(index);
        } finally {
            updatingDevices = false;
        }
        testResultLabel.setText(" ");
        testResultLabel.setPreferredSize(null);
        testResultLabel.setMaximumSize(null);
        updateMicLabels();
    }

    private String selectedDeviceKey() {
        int index = deviceBox.getSelectedIndex();
        if (index < 0 || index >= deviceKeys.size()) {
            return "";
        }
        String key = deviceKeys.get(index);
        return key == null ? "" : key;
    }

    private void updateMicLabels() {
        AppConfig cfg = services.config();
        String configured = cfg.audioInputDevice();
        String selected = selectedDeviceKey();
        String selectedLabel = selected.isBlank() ? "系统默认输入设备" : selected;
        String modeText;
        if (services.voiceCloudActive()) {
            modeText = "语音模式：豆包在线（" + services.voiceService().providerName()
                    + "）；语音发言将使用所选设备：" + selectedLabel + "。";
        } else {
            modeText = "语音模式：离线文件语音（不采集麦克风）；保存所选设备后，配置豆包 API Key 即生效。当前选择："
                    + selectedLabel + "。";
        }
        setWrappedLabel(micModeLabel, modeText, RIGHT_WRAP, "#66746E");

        String savedText;
        String savedColor;
        if (configured.isBlank()) {
            savedText = "已保存的设备：系统默认输入设备";
            savedColor = "#66746E";
        } else if (!AudioDevices.isDeviceAvailable(configured)) {
            savedText = "已保存的设备：" + configured + "（当前未检测到，请重新选择并保存，或恢复系统默认）";
            savedColor = "#9A5B13";
        } else {
            savedText = "已保存的设备：" + configured + "　检测到 " + devices.size() + " 个可用输入设备";
            savedColor = "#66746E";
        }
        setWrappedLabel(deviceSavedLabel, savedText, RIGHT_WRAP, savedColor);
    }

    private void setInlineMessage(String message, boolean error) {
        String color = error ? "#B83A2E" : "#1F7A5A";
        setWrappedLabel(keyMessageLabel, message, LEFT_WRAP, color);
        keyMessageLabel.setForeground(error ? Theme.DANGER : Theme.SUCCESS);
        fixCardSizes();
        revalidate();
        repaint();
    }

    private void setBottomMessage(String message, boolean error) {
        String color = error ? "#B83A2E" : "#66746E";
        setWrappedLabel(bottomMessageLabel, message, 560, color);
        bottomMessageLabel.setForeground(error ? Theme.DANGER : Theme.MUTED);
        revalidate();
        repaint();
    }

    private boolean saveAndReload(boolean continueAfter) {
        char[] dsChars = deepseekKeyField.getPassword();
        char[] dbChars = doubaoKeyField.getPassword();
        String dsKey;
        String dbKey;
        try {
            dsKey = new String(dsChars).trim();
            dbKey = new String(dbChars).trim();
        } finally {
            Arrays.fill(dsChars, '\0');
            Arrays.fill(dbChars, '\0');
        }
        Map<String, String> updates = new LinkedHashMap<>();
        if (!dsKey.isEmpty()) {
            updates.put("deepseek.apiKey", dsKey);
        }
        if (!dbKey.isEmpty()) {
            updates.put("doubao.apiKey", dbKey);
        }
        String selected = selectedDeviceKey();
        if (!selected.equals(services.config().audioInputDevice())) {
            updates.put("audio.inputDevice", selected);
        }
        try {
            if (!updates.isEmpty()) {
                ConfigFileEditor.update(services.paths().configFile(),
                        services.paths().home().resolve("config.example.properties"), updates);
            }
            services.reloadFromConfig();
            deepseekKeyField.setText("");
            doubaoKeyField.setText("");
            refreshAll();
            boolean keyChanged = updates.containsKey("deepseek.apiKey") || updates.containsKey("doubao.apiKey");
            String message = keyChanged ? "Key 已保存到本机 config.properties，并已重新检测。"
                    : updates.isEmpty() ? "未检测到需要保存的改动，已重新检测配置。" : "配置已保存并重新检测。";
            setInlineMessage(message, false);
            setBottomMessage(message, false);
            if (continueAfter) {
                onContinue.run();
            }
            return true;
        } catch (TeamSimException e) {
            setInlineMessage(e.getDisplayMessage(), true);
            setBottomMessage(e.getDisplayMessage(), true);
            return false;
        } catch (RuntimeException e) {
            String message = "保存或重新检测失败：" + e.getClass().getSimpleName()
                    + "。请检查 config.properties 与项目目录权限后重试。";
            setInlineMessage(message, true);
            setBottomMessage(message, true);
            return false;
        }
    }

    private void reloadOnly() {
        try {
            services.reloadFromConfig();
            refreshAll();
            setInlineMessage("已重新检测配置与导入状态。", false);
            setBottomMessage("已重新检测配置与导入状态。", false);
        } catch (TeamSimException e) {
            setInlineMessage(e.getDisplayMessage(), true);
            setBottomMessage(e.getDisplayMessage(), true);
        } catch (RuntimeException e) {
            String message = "重新检测失败：" + e.getClass().getSimpleName() + "。请检查 config.properties 后重试。";
            setInlineMessage(message, true);
            setBottomMessage(message, true);
        }
    }

    private void openConfigFolder() {
        Path configFile = services.paths().configFile();
        Path folder = configFile.getParent();
        try {
            if (folder == null) {
                throw new IllegalStateException("no parent");
            }
            Files.createDirectories(folder);
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                Desktop.getDesktop().open(folder.toFile());
                setInlineMessage("已在文件管理器中打开配置目录：" + folder, false);
            } else {
                setInlineMessage("请手动打开配置目录：" + folder, false);
            }
        } catch (Exception e) {
            setInlineMessage("无法自动打开目录，请手动前往：" + configFile
                    + "（可复制 config.example.properties 为 config.properties 后编辑）", true);
        }
    }

    private void testMicrophone() {
        String key = selectedDeviceKey();
        testButton.setEnabled(false);
        refreshDevicesButton.setEnabled(false);
        testResultLabel.setForeground(Theme.INK_SOFT);
        setWrappedLabel(testResultLabel, "正在测试输入设备（约 1.5 秒），请保持正常音量说话…", RIGHT_WRAP, "#33423B");
        fixCardSizes();
        revalidate();
        repaint();
        new SwingWorker<AudioDevices.InputTestResult, Void>() {
            @Override
            protected AudioDevices.InputTestResult doInBackground() throws Exception {
                return AudioDevices.testInput(key, 1500);
            }

            @Override
            protected void done() {
                testButton.setEnabled(true);
                refreshDevicesButton.setEnabled(true);
                try {
                    AudioDevices.InputTestResult result = get();
                    double peak = result.peak() * 100.0;
                    double rms = result.rms() * 100.0;
                    String verdict;
                    String color;
                    if (peak < 0.5) {
                        verdict = "音量很低：请确认麦克风未被静音、系统已授权，并靠近麦克风重试。";
                        color = "#9A5B13";
                    } else if (peak > 97.0) {
                        verdict = "接近满幅，可能过载，请稍微远离麦克风。";
                        color = "#9A5B13";
                    } else {
                        verdict = "输入正常，可以用于语音发言。";
                        color = "#1F7A5A";
                    }
                    String text = String.format(Locale.ROOT, "测试完成：峰值 %.1f%%，平均 %.1f%%。%s", peak, rms, verdict);
                    testResultLabel.setForeground(color.startsWith("#9A") ? Theme.WARN : Theme.SUCCESS);
                    setWrappedLabel(testResultLabel, text, RIGHT_WRAP, color);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String message = cause instanceof VoiceException ve ? ve.getDisplayMessage()
                            : "麦克风测试失败：" + (cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage())
                            + "。请检查设备与系统麦克风权限后重试。";
                    testResultLabel.setForeground(Theme.DANGER);
                    setWrappedLabel(testResultLabel, message, RIGHT_WRAP, "#B83A2E");
                }
                fixCardSizes();
                revalidate();
                repaint();
            }
        }.execute();
    }
}
