package com.simmeeting.service;

import com.simmeeting.model.Meeting;
import com.simmeeting.model.Role;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 决定用户发言后由哪些 AI 角色回应：被 @ 的角色优先，否则按会议模板预设出场顺序轮换；
 * 未点名时第二位回应者来自“冲突搭档”，并要求其提出不同意见，保证会议出现真实分歧。
 */
public class ResponderSelector {
    private static final Pattern MENTION = Pattern.compile("@([\\p{IsHan}A-Za-z0-9_]+)");
    private static final Map<String, String> CONFLICT_PARTNERS = Map.of(
            "R01", "R03",
            "R02", "R04",
            "R03", "R01",
            "R04", "R05",
            "R05", "R04",
            "R06", "R02",
            "R07", "R03"
    );

    private final RoleService roleService;

    public ResponderSelector(RoleService roleService) {
        this.roleService = roleService;
    }

    public record PlannedResponder(Role role, boolean mentioned, boolean mustDisagree, String directive) {
    }

    public record Plan(List<PlannedResponder> responders, List<String> notices) {
    }

    public Plan plan(Meeting meeting, String userInput) {
        List<Role> all = SpeakingOrder.rolesInOrder(meeting.getTemplate(), roleService);
        String userRoleId = meeting.getUserRoleId();
        List<String> notices = new ArrayList<>();
        String focus = meeting.getTemplate().getRoundFocus(
                Math.max(1, meeting.getCurrentRound()), meeting.getTargetRounds());

        List<Role> mentioned = new ArrayList<>();
        Set<String> mentionedIds = new LinkedHashSet<>();
        boolean selfMentioned = false;
        int rawMentionCount = 0;
        Matcher matcher = MENTION.matcher(userInput == null ? "" : userInput);
        while (matcher.find()) {
            rawMentionCount++;
            Optional<Role> resolved = matchMention(matcher.group(1));
            if (resolved.isEmpty()) {
                continue;
            }
            Role role = resolved.get();
            if (role.getId().equals(userRoleId)) {
                selfMentioned = true;
                continue;
            }
            if (mentionedIds.add(role.getId())) {
                mentioned.add(role);
            }
        }

        if (mentioned.size() > 2) {
            notices.add("一次最多点名两位角色，已优先安排 " + mentioned.get(0).getName() + " 和 "
                    + mentioned.get(1).getName() + " 回应；其余角色会在后续轮换中发言。");
            mentioned = new ArrayList<>(mentioned.subList(0, 2));
        }
        if (selfMentioned) {
            notices.add("你当前扮演 " + roleService.findById(userRoleId).map(Role::getShortLabel).orElse(userRoleId)
                    + "，不能 @ 自己让 AI 代发；系统只会安排其他角色回应。");
        }

        if (!mentioned.isEmpty()) {
            Map<String, PlannedResponder> map = new LinkedHashMap<>();
            Role first = mentioned.get(0);
            map.put(first.getId(), new PlannedResponder(first, true, false,
                    "用户点名你回应，请先直接回应用户刚才的发言，并围绕“" + focus + "”给出你岗位视角的明确观点和理由。"));
            if (mentioned.size() >= 2) {
                Role second = mentioned.get(1);
                map.put(second.getId(), new PlannedResponder(second, true, true,
                        "用户也点名了你。请先回应用户，同时明确对 " + first.getName()
                                + " 刚才的观点提出至少一个不同意见或风险提醒，并说明理由，不要简单附和。"));
            }
            return new Plan(List.copyOf(map.values()), List.copyOf(notices));
        }

        if (rawMentionCount > 0 && !selfMentioned) {
            notices.add("没有匹配到被 @ 的角色，已按顺序轮换安排其他角色回应。可用 @姓名 指定，例如 @王工。");
        }

        int n = all.size();
        int cursor = Math.floorMod(meeting.getNextResponderCursor(), n);
        int primaryIndex = -1;
        for (int step = 0; step < n; step++) {
            int idx = (cursor + step) % n;
            if (!all.get(idx).getId().equals(userRoleId)) {
                primaryIndex = idx;
                break;
            }
        }
        if (primaryIndex < 0) {
            return new Plan(List.of(), List.copyOf(notices));
        }
        Role primary = all.get(primaryIndex);
        String partnerId = CONFLICT_PARTNERS.get(primary.getId());
        Role secondary = (partnerId == null || partnerId.equals(userRoleId) || partnerId.equals(primary.getId()))
                ? null : roleService.findById(partnerId).orElse(null);
        if (secondary == null || secondary.getId().equals(userRoleId) || secondary.getId().equals(primary.getId())) {
            for (int step = 1; step < n; step++) {
                Role candidate = all.get((primaryIndex + step) % n);
                if (!candidate.getId().equals(userRoleId) && !candidate.getId().equals(primary.getId())) {
                    secondary = candidate;
                    break;
                }
            }
        }
        if (secondary == null) {
            return new Plan(List.of(new PlannedResponder(primary, false, false,
                    "回应用户刚才的发言，围绕“" + focus + "”给出你岗位视角的明确观点、理由或行动建议。")),
                    List.copyOf(notices));
        }

        meeting.setNextResponderCursor((primaryIndex + 1) % n);
        List<PlannedResponder> responders = new ArrayList<>();
        responders.add(new PlannedResponder(primary, false, false,
                "回应用户刚才的发言，围绕“" + focus + "”给出你岗位视角的明确观点、理由或行动建议。"));
        responders.add(new PlannedResponder(secondary, false, true,
                "你紧接着 " + primary.getName() + " 发言。请回应用户，同时明确对 " + primary.getName()
                        + " 的观点提出至少一个不同意见或风险提醒，并说明理由，不要简单附和。"));
        return new Plan(List.copyOf(responders), List.copyOf(notices));
    }

    private Optional<Role> matchMention(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String t = token.trim();
        for (Role role : roleService.list()) {
            if (t.equalsIgnoreCase(role.getId())
                    || t.equals(role.getName())
                    || t.equals(role.getTitle())
                    || t.startsWith(role.getName())
                    || t.startsWith(role.getTitle())) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }
}
