package com.simmeeting.model;

import com.simmeeting.util.Ids;
import com.simmeeting.util.TimeUtil;

import java.util.ArrayList;
import java.util.List;

public class Meeting {
    public static final int MIN_ROUNDS = 8;

    private String id;
    private String userId;
    private String username;
    private MeetingTemplate template;
    private String topic;
    private String initialUserRoleId;
    private String userRoleId;
    private List<String> roleSwitchNotes = new ArrayList<>();
    private MeetingStatus status = MeetingStatus.ONGOING;
    private int targetRounds = MIN_ROUNDS;
    private int currentRound;
    private int nextResponderCursor;
    private boolean openingCompleted;
    private String startedAt;
    private String endedAt;
    private List<Message> messages = new ArrayList<>();
    private MeetingSummary summary;
    private String savedFileBase;

    public Meeting() {
    }

    public static Meeting create(User user, Role userRole, MeetingTemplate template, String topic, int targetRounds) {
        Meeting meeting = new Meeting();
        meeting.id = Ids.newId();
        meeting.userId = user.getId();
        meeting.username = user.getUsername();
        meeting.template = template;
        meeting.topic = topic;
        meeting.initialUserRoleId = userRole.getId();
        meeting.userRoleId = userRole.getId();
        meeting.targetRounds = Math.max(MIN_ROUNDS, targetRounds);
        meeting.startedAt = TimeUtil.nowText();
        meeting.status = MeetingStatus.ONGOING;
        return meeting;
    }

    public String getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public MeetingTemplate getTemplate() {
        return template;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public String getInitialUserRoleId() {
        return initialUserRoleId;
    }

    public String getUserRoleId() {
        return userRoleId;
    }

    public void setUserRoleId(String userRoleId) {
        this.userRoleId = userRoleId;
    }

    public List<String> getRoleSwitchNotes() {
        return roleSwitchNotes == null ? List.of() : List.copyOf(roleSwitchNotes);
    }

    public void addRoleSwitchNote(String note) {
        if (roleSwitchNotes == null) {
            roleSwitchNotes = new ArrayList<>();
        }
        roleSwitchNotes.add(note);
    }

    public MeetingStatus getStatus() {
        return status;
    }

    public void setStatus(MeetingStatus status) {
        this.status = status;
    }

    public boolean isFinished() {
        return status == MeetingStatus.FINISHED;
    }

    public int getTargetRounds() {
        return targetRounds;
    }

    public int getCurrentRound() {
        return currentRound;
    }

    public void setCurrentRound(int currentRound) {
        this.currentRound = currentRound;
    }

    public int getNextResponderCursor() {
        return nextResponderCursor;
    }

    public void setNextResponderCursor(int nextResponderCursor) {
        this.nextResponderCursor = nextResponderCursor;
    }

    public boolean isOpeningCompleted() {
        return openingCompleted;
    }

    public void setOpeningCompleted(boolean openingCompleted) {
        this.openingCompleted = openingCompleted;
    }

    public String getStartedAt() {
        return startedAt;
    }

    public String getEndedAt() {
        return endedAt;
    }

    public void setEndedAt(String endedAt) {
        this.endedAt = endedAt;
    }

    public List<Message> getMessages() {
        return messages == null ? List.of() : List.copyOf(messages);
    }

    public List<Message> mutableMessages() {
        if (messages == null) {
            messages = new ArrayList<>();
        }
        return messages;
    }

    public void addMessage(Message message) {
        mutableMessages().add(message);
    }

    public MeetingSummary getSummary() {
        return summary;
    }

    public void setSummary(MeetingSummary summary) {
        this.summary = summary;
    }

    public String getSavedFileBase() {
        return savedFileBase;
    }

    public void setSavedFileBase(String savedFileBase) {
        this.savedFileBase = savedFileBase;
    }
}
