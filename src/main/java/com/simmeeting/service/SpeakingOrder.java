package com.simmeeting.service;

import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.Role;

import java.util.ArrayList;
import java.util.List;

/**
 * 会议预设出场顺序：来自会议模板，用户所选角色占据自己的位置，而不是永远由用户开场。
 */
public final class SpeakingOrder {
    private SpeakingOrder() {
    }

    public static List<Role> rolesInOrder(MeetingTemplate template, RoleService roleService) {
        List<Role> ordered = new ArrayList<>();
        if (template != null) {
            for (String roleId : template.getSpeakingOrder()) {
                roleService.findById(roleId).ifPresent(role -> {
                    if (!containsId(ordered, role.getId())) {
                        ordered.add(role);
                    }
                });
            }
        }
        for (Role role : roleService.list()) {
            if (!containsId(ordered, role.getId())) {
                ordered.add(role);
            }
        }
        return List.copyOf(ordered);
    }

    public static int indexOfRole(List<Role> ordered, String roleId) {
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).getId().equals(roleId)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 形如 “R01 张岚（产品负责人）→ R07 何总（客户代表）→ … →”，并把用户角色标注为“你”。
     */
    public static String describe(List<Role> ordered, String userRoleId) {
        List<String> parts = new ArrayList<>();
        for (Role role : ordered) {
            parts.add(role.getId() + " " + role.getName() + "（" + role.getTitle()
                    + (role.getId().equals(userRoleId) ? "，你" : "") + "）");
        }
        return String.join(" → ", parts);
    }

    public static String describeShort(List<Role> ordered, String userRoleId) {
        List<String> parts = new ArrayList<>();
        for (Role role : ordered) {
            parts.add(role.getId() + " " + role.getName() + (role.getId().equals(userRoleId) ? "（你）" : ""));
        }
        return String.join(" → ", parts);
    }

    private static boolean containsId(List<Role> roles, String id) {
        for (Role role : roles) {
            if (role.getId().equals(id)) {
                return true;
            }
        }
        return false;
    }
}
