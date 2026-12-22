package com.simmeeting.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 团队角色卡。字段私有，通过只读集合暴露，避免外部随意改动内置角色设定。
 */
public class Role {
    private String id;
    private String name;
    private String title;
    private String goal;
    private List<String> concerns = new ArrayList<>();
    private String speakingStyle;
    private String blindSpot;
    private List<String> typicalPhrases = new ArrayList<>();
    private String colorHex;
    private String v2VoiceId;
    private String v3VoiceId;
    private String v1VoiceId;

    public Role() {
    }

    public Role(String id, String name, String title, String goal, List<String> concerns,
                String speakingStyle, String blindSpot, List<String> typicalPhrases,
                String colorHex, String v2VoiceId, String v3VoiceId, String v1VoiceId) {
        this.id = id;
        this.name = name;
        this.title = title;
        this.goal = goal;
        this.concerns = new ArrayList<>(concerns);
        this.speakingStyle = speakingStyle;
        this.blindSpot = blindSpot;
        this.typicalPhrases = new ArrayList<>(typicalPhrases);
        this.colorHex = colorHex;
        this.v2VoiceId = v2VoiceId;
        this.v3VoiceId = v3VoiceId;
        this.v1VoiceId = v1VoiceId;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTitle() {
        return title;
    }

    public String getGoal() {
        return goal;
    }

    public List<String> getConcerns() {
        return List.copyOf(concerns == null ? List.of() : concerns);
    }

    public String getSpeakingStyle() {
        return speakingStyle;
    }

    public String getBlindSpot() {
        return blindSpot;
    }

    public List<String> getTypicalPhrases() {
        return List.copyOf(typicalPhrases == null ? List.of() : typicalPhrases);
    }

    public String getColorHex() {
        return colorHex;
    }

    public String getV2VoiceId() {
        return v2VoiceId;
    }

    public String getV3VoiceId() {
        return v3VoiceId;
    }

    public String getV1VoiceId() {
        return v1VoiceId;
    }

    public String getDisplayName() {
        return id + " " + name + " · " + title;
    }

    public String getShortLabel() {
        return name + "（" + title + "）";
    }

    @Override
    public String toString() {
        return getDisplayName();
    }
}
