package com.simmeeting.ui;

import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingSummary;
import com.simmeeting.model.Message;
import com.simmeeting.model.TodoItem;

import java.nio.file.Path;
import java.util.List;

/**
 * Swing JLabel 使用的 HTML 片段构造：所有动态文本先转义，避免角色发言中的特殊字符破坏排版。
 */
public final class HtmlUtil {
    public static final String INK = "#17231E";
    public static final String MUTED = "#66746E";
    public static final String PRIMARY = "#1C5D4A";
    public static final String DANGER = "#B83A2E";

    private HtmlUtil() {
    }

    public static String escape(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\n' -> sb.append("<br>");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Swing 的 JLabel HTML 对 body 的 CSS width 支持不可靠（实测会忽略并导致右侧裁切），
     * 用固定宽度的单列表格才能稳定换行。
     */
    public static String wrapHtml(String innerHtml, int widthPx) {
        return "<html><body style='margin:0;'><table width='" + Math.max(40, widthPx)
                + "' cellpadding='0' cellspacing='0' border='0'><tr><td>" + innerHtml
                + "</td></tr></table></body></html>";
    }

    public static String wrapHtml(String innerHtml, int widthPx, String colorHex) {
        return wrapHtml("<font color='" + colorHex + "'>" + innerHtml + "</font>", widthPx);
    }

    public static String bubbleHtml(String content, int widthPx) {
        return wrapHtml(escape(content), Math.max(40, widthPx));
    }

    public static String detailHtml(Meeting meeting, Path jsonPath, Path textPath, int widthPx) {
        StringBuilder sb = new StringBuilder(8192);
        int width = Math.max(320, widthPx);
        sb.append("<div style='font-size:15px; font-weight:bold; color:").append(PRIMARY).append(";'>")
                .append(escape(meeting.getTemplate().getDisplayName())).append(" · ")
                .append(escape(meeting.getTopic())).append("</div>");
        sb.append("<div style='color:").append(MUTED).append("; margin-top:6px;'>开始：")
                .append(escape(meeting.getStartedAt())).append("　结束：")
                .append(escape(meeting.getEndedAt() == null ? "未结束" : meeting.getEndedAt()))
                .append("　完成轮数：").append(meeting.getCurrentRound()).append(" / ").append(meeting.getTargetRounds())
                .append("　会议状态：").append(meeting.isFinished() ? "已结束" : "进行中").append("</div>");
        if (meeting.getSavedFileBase() != null) {
            sb.append("<div style='color:").append(MUTED).append("; margin-top:4px;'>记录文件：")
                    .append(escape(meeting.getSavedFileBase())).append(".json / .txt</div>");
        } else if (jsonPath != null || textPath != null) {
            sb.append("<div style='color:").append(MUTED).append("; margin-top:4px;'>保存位置：")
                    .append(escape(jsonPath == null ? "" : jsonPath.toString())).append("</div>");
        }

        MeetingSummary summary = meeting.getSummary();
        if (summary != null) {
            section(sb, "参与角色", bulletList(summary.getParticipants(), false));
            section(sb, "讨论要点", bulletList(summary.getKeyPoints(), true));
            section(sb, "主要分歧（至少两个角色表达不同意见）", bulletList(summary.getDisagreements(), false));
            section(sb, "会议结论", bulletList(summary.getConclusions(), true));
            StringBuilder todos = new StringBuilder();
            List<TodoItem> items = summary.getTodos();
            if (items != null) {
                for (TodoItem todo : items) {
                    todos.append("□ ").append(escape(todo.getTask()))
                            .append("　<span style='color:").append(MUTED).append(";'>负责人：")
                            .append(escape(todo.getOwnerName())).append("；截止：")
                            .append(escape(todo.getDue())).append("</span><br>");
                }
            }
            section(sb, "待办事项", todos.toString());
        }

        section(sb, "完整对话", transcript(meeting));
        return wrapHtml(sb.toString(), width);
    }

    private static String transcript(Meeting meeting) {
        StringBuilder sb = new StringBuilder(4096);
        for (Message message : meeting.getMessages()) {
            if (message.isSystem()) {
                sb.append("<div style='color:").append(MUTED).append("; margin:3px 0;'>[")
                        .append(escape(message.getTimestamp())).append("] 【系统】")
                        .append(escape(message.getContent())).append("</div>");
            } else {
                String mode = message.getType() == null ? "TEXT" : message.getType().name();
                String modeLabel = "VOICE".equals(mode) ? "语音" : "文字";
                sb.append("<div style='margin:7px 0;'><span style='color:").append(PRIMARY).append("; font-weight:bold;'>[")
                        .append(escape(message.getTimestamp())).append("] ")
                        .append(escape(message.getSpeakerName())).append("（")
                        .append(escape(message.getSpeakerTitle())).append("）</span>")
                        .append("<span style='color:").append(MUTED).append(";'>[").append(modeLabel).append("]</span>：")
                        .append(escape(message.getContent())).append("</div>");
            }
        }
        return sb.toString();
    }

    private static void section(StringBuilder sb, String title, String bodyHtml) {
        sb.append("<div style='margin-top:16px; padding-top:10px; border-top:1px solid #E0E3DC;'>");
        sb.append("<div style='font-size:14px; font-weight:bold; color:").append(PRIMARY).append("; margin-bottom:6px;'>")
                .append(escape(title)).append("</div>");
        sb.append("<div style='font-size:13px; line-height:1.55;'>")
                .append(bodyHtml == null || bodyHtml.isBlank() ? "<span style='color:" + MUTED + ";'>无</span>" : bodyHtml)
                .append("</div></div>");
    }

    private static String bulletList(List<String> items, boolean numbered) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int index = 1;
        for (String item : items) {
            sb.append(numbered ? (index++ + ". ") : "• ").append(escape(item)).append("<br>");
        }
        return sb.toString();
    }
}
