package com.simmeeting.model;

import java.util.ArrayList;
import java.util.List;

public class MeetingSummary {
    private List<String> participants = new ArrayList<>();
    private List<String> keyPoints = new ArrayList<>();
    private List<String> disagreements = new ArrayList<>();
    private List<String> conclusions = new ArrayList<>();
    private List<TodoItem> todos = new ArrayList<>();

    public MeetingSummary() {
    }

    public List<String> getParticipants() {
        return participants;
    }

    public void setParticipants(List<String> participants) {
        this.participants = participants;
    }

    public List<String> getKeyPoints() {
        return keyPoints;
    }

    public void setKeyPoints(List<String> keyPoints) {
        this.keyPoints = keyPoints;
    }

    public List<String> getDisagreements() {
        return disagreements;
    }

    public void setDisagreements(List<String> disagreements) {
        this.disagreements = disagreements;
    }

    public List<String> getConclusions() {
        return conclusions;
    }

    public void setConclusions(List<String> conclusions) {
        this.conclusions = conclusions;
    }

    public List<TodoItem> getTodos() {
        return todos;
    }

    public void setTodos(List<TodoItem> todos) {
        this.todos = todos;
    }
}
