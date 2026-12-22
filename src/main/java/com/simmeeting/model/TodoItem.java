package com.simmeeting.model;

public class TodoItem {
    private String task;
    private String ownerRoleId;
    private String ownerName;
    private String due;

    public TodoItem() {
    }

    public TodoItem(String task, String ownerRoleId, String ownerName, String due) {
        this.task = task;
        this.ownerRoleId = ownerRoleId;
        this.ownerName = ownerName;
        this.due = due;
    }

    public String getTask() {
        return task;
    }

    public String getOwnerRoleId() {
        return ownerRoleId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getDue() {
        return due;
    }
}
