package com.simmeeting.model;

import com.simmeeting.util.Ids;
import com.simmeeting.util.TimeUtil;

public class Message {
    private String id;
    private String timestamp;
    private String speakerRoleId;
    private String speakerName;
    private String speakerTitle;
    private String content;
    private MessageType type;
    private boolean ai;
    private int round;

    public Message() {
    }

    public Message(String id, String timestamp, String speakerRoleId, String speakerName, String speakerTitle,
                   String content, MessageType type, boolean ai, int round) {
        this.id = id;
        this.timestamp = timestamp;
        this.speakerRoleId = speakerRoleId;
        this.speakerName = speakerName;
        this.speakerTitle = speakerTitle;
        this.content = content;
        this.type = type;
        this.ai = ai;
        this.round = round;
    }

    public static Message user(Role role, String content, MessageType type, int round) {
        return new Message(Ids.newId(), TimeUtil.nowText(), role.getId(), role.getName(), role.getTitle(),
                content, type, false, round);
    }

    public static Message ai(Role role, String content, MessageType type, int round) {
        return new Message(Ids.newId(), TimeUtil.nowText(), role.getId(), role.getName(), role.getTitle(),
                content, type, true, round);
    }

    public static Message system(String content, int round) {
        return new Message(Ids.newId(), TimeUtil.nowText(), "SYSTEM", "系统", "会议助手",
                content, MessageType.SYSTEM, false, round);
    }

    public String getId() {
        return id;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public String getSpeakerRoleId() {
        return speakerRoleId;
    }

    public String getSpeakerName() {
        return speakerName;
    }

    public String getSpeakerTitle() {
        return speakerTitle;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public MessageType getType() {
        return type;
    }

    public void setType(MessageType type) {
        this.type = type;
    }

    public boolean isAi() {
        return ai;
    }

    public int getRound() {
        return round;
    }

    public boolean isSystem() {
        return type == MessageType.SYSTEM;
    }

    public boolean isVoice() {
        return type == MessageType.VOICE;
    }
}
