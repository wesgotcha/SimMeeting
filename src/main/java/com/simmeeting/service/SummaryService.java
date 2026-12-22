package com.simmeeting.service;

import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingSummary;
import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.Message;
import com.simmeeting.model.Role;
import com.simmeeting.model.TodoItem;
import com.simmeeting.util.TimeUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 会议结束时在本地生成讨论要点、主要分歧、结论和带负责人/截止日期的待办事项。
 * 不依赖 LLM，因此即使离线或在线服务不可用也能稳定产出完整纪要。
 */
public class SummaryService {
    public static final List<String> DISAGREEMENT_MARKERS = List.of(
            "不同意", "不赞成", "反对", "不认同", "有不同", "看法不同", "不能同意", "不完全同意",
            "但是", "不过", "然而", "需要提醒", "提个反例", "提个问题", "风险", "质疑", "隐患"
    );

    private final RoleService roleService;

    public SummaryService(RoleService roleService) {
        this.roleService = roleService;
    }

    public static boolean containsDisagreement(String text) {
        if (text == null) {
            return false;
        }
        for (String marker : DISAGREEMENT_MARKERS) {
            if (text.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    public MeetingSummary generate(Meeting meeting) {
        MeetingSummary summary = new MeetingSummary();
        MeetingTemplate template = meeting.getTemplate();
        summary.setParticipants(buildParticipants(meeting));

        List<String> disagreements = extractDisagreements(meeting, template);
        summary.setDisagreements(disagreements);

        List<String> keyPoints = new ArrayList<>();
        keyPoints.add("会议目标：" + template.getDefaultTopic() + "。");
        keyPoints.addAll(template.getSummaryInsights());
        keyPoints.add("讨论规模：完成 " + meeting.getCurrentRound() + " / " + meeting.getTargetRounds()
                + " 轮，共 " + meeting.getMessages().stream().filter(m -> !m.isSystem()).count()
                + " 条有效发言；AI 与用户在同一场会议中可混合使用文字和语音。");
        List<String> userFocus = userFocus(meeting);
        if (!userFocus.isEmpty()) {
            keyPoints.add("用户关注：" + String.join("；", userFocus));
        }
        keyPoints.add("主要分歧：" + disagreements.get(0) + "；" + disagreements.get(1));
        summary.setKeyPoints(keyPoints);

        summary.setConclusions(buildConclusions(meeting, template));
        summary.setTodos(buildTodos(meeting, template));
        return summary;
    }

    private List<String> buildParticipants(Meeting meeting) {
        List<String> participants = new ArrayList<>();
        String currentUserRole = meeting.getUserRoleId();
        String initialRole = meeting.getInitialUserRoleId();
        for (Role role : roleService.list()) {
            String label;
            if (role.getId().equals(currentUserRole)) {
                label = "用户当前角色";
            } else if (role.getId().equals(initialRole)) {
                label = "AI（用户切换角色后）";
            } else {
                label = "AI";
            }
            participants.add(role.getDisplayName() + " — " + label);
        }
        if (!meeting.getRoleSwitchNotes().isEmpty()) {
            participants.add("角色切换记录：" + String.join("；", meeting.getRoleSwitchNotes()));
        }
        return participants;
    }

    private List<String> extractDisagreements(Meeting meeting, MeetingTemplate template) {
        List<String> result = new ArrayList<>();
        Set<String> speakers = new HashSet<>();
        for (Message message : meeting.getMessages()) {
            if (message.isSystem() || !message.isAi() || message.getRound() <= 0) {
                continue;
            }
            if (!containsDisagreement(message.getContent())) {
                continue;
            }
            if (!speakers.add(message.getSpeakerName())) {
                continue;
            }
            result.add(message.getSpeakerName() + "（" + message.getSpeakerTitle() + "）："
                    + firstSentenceWithMarker(message.getContent(), 84));
            if (result.size() >= 3) {
                break;
            }
        }
        if (result.size() < 2) {
            for (String fallback : fallbackDisagreements(template)) {
                String speaker = fallback.substring(0, Math.max(0, fallback.indexOf('（')));
                if (speakers.add(speaker)) {
                    result.add(fallback);
                }
                if (result.size() >= 2) {
                    break;
                }
            }
        }
        while (result.size() < 2) {
            result.add(result.isEmpty()
                    ? "产品负责人张岚：坚持 v1.0 先保住核心闭环与验收标准，非核心需求放到后续版本。"
                    : "架构师王工：提醒不能为赶进度压缩接口契约、安全校验与回归窗口，应先定边界再排开发。");
        }
        return result;
    }

    private static List<String> fallbackDisagreements(MeetingTemplate template) {
        return switch (template) {
            case REQUIREMENTS_REVIEW -> List.of(
                    "产品负责人张岚：v1.0 必须守住六大核心功能与验收标准，新增需求要说明替换掉哪项范围。",
                    "架构师王工：范围扩展会抬高接口与安全校验成本，必须先确认技术约束再承诺排期。",
                    "客户代表何总：不能为了技术完美错过 12 周上线窗口，主线功能要按期可演示。"
            );
            case DESIGN_REVIEW -> List.of(
                    "后端开发赵磊：接口契约和错误码必须先冻结，否则前后端联调会反复返工。",
                    "前端开发周敏：只按后端契约联调不够，空态、错误态和字段格式需要一起评审并计入工作量。",
                    "测试工程师孙悦：设计评审必须给出可执行的验收标准和回归窗口，不能压缩冒烟门禁。"
            );
            case RETROSPECTIVE -> List.of(
                    "测试工程师孙悦：回归窗口不能再被开发延期挤占，质量门禁必须前置到每次合入。",
                    "项目经理陈诚：联调依赖和估算偏差要在排期里显式预留缓冲，不能靠加班兜底。",
                    "客户代表何总：改进动作不能拖慢第 12 周上线，应聚焦能直接改善交付结果的事项。"
            );
        };
    }

    private static List<String> userFocus(Meeting meeting) {
        List<Message> userMessages = new ArrayList<>();
        for (Message message : meeting.getMessages()) {
            if (!message.isSystem() && !message.isAi()) {
                userMessages.add(message);
            }
        }
        List<String> focus = new ArrayList<>();
        int from = Math.max(0, userMessages.size() - 2);
        for (Message message : userMessages.subList(from, userMessages.size())) {
            String content = message.getContent() == null ? "" : message.getContent().replaceAll("\\s+", " ").trim();
            if (!content.isEmpty()) {
                String brief = content.length() <= 42 ? content : content.substring(0, 42) + "…";
                focus.add("第" + message.getRound() + "轮“" + brief + "”");
            }
        }
        return focus;
    }

    private List<String> buildConclusions(Meeting meeting, MeetingTemplate template) {
        List<String> conclusions = new ArrayList<>();
        switch (template) {
            case REQUIREMENTS_REVIEW -> {
                conclusions.add("v1.0 范围冻结为发布、搜索、收藏、留言、举报审核、信用评价六项核心功能；在线支付、物流和站内即时聊天明确不做。");
                conclusions.add("验收以可演示的用户场景为准：发布商品、搜索并收藏、留言互动、举报审核、信用评价均可现场走通，并覆盖必要的异常提示。");
                conclusions.add("新增需求必须说明替换关系并评估对 12 周排期与测试回归的影响，接口契约和验收用例在开发前确认。");
            }
            case DESIGN_REVIEW -> {
                conclusions.add("采用模块化单体架构，按用户、商品、互动、审核划分边界；先冻结 API 契约与统一错误码，前后端按契约并行开发与联调。");
                conclusions.add("服务端必须落实输入校验、权限控制、幂等与操作留痕；图片上传限制类型和大小，搜索列表预留索引与分页方案。");
                conclusions.add("测试按契约覆盖正常、异常与边界场景，第 6 周做首次冒烟，第 10-11 周保留完整回归窗口。");
            }
            case RETROSPECTIVE -> {
                conclusions.add("本轮迭代主链路总体推进，但联调依赖、需求变更和测试窗口被压缩是影响交付节奏的主要问题。");
                conclusions.add("下阶段坚持需求冻结后再排期、接口契约与冒烟用例前置、回归窗口不被开发延期占用。");
                conclusions.add("改进项要落到负责人和具体日期，并在下一次站会逐项检查关闭情况。");
            }
        }
        if (!meeting.getRoleSwitchNotes().isEmpty()) {
            conclusions.add("会议过程中用户完成角色切换（" + String.join("；", meeting.getRoleSwitchNotes())
                    + "），记录已保留，后续讨论按新角色视角继续。");
        }
        return conclusions;
    }

    private List<TodoItem> buildTodos(Meeting meeting, MeetingTemplate template) {
        List<TodoItem> todos = new ArrayList<>();
        todos.add(todo("R01", "冻结 CampusTrade v1.0 需求范围与验收场景清单", 2));
        todos.add(todo("R02", "更新 12 周里程碑、依赖关系与风险登记表", 3));
        switch (template) {
            case REQUIREMENTS_REVIEW -> todos.add(todo("R03", "评估 v1.0 范围边界的技术可行性与成本", 3));
            case DESIGN_REVIEW -> todos.add(todo("R03", "完成架构评审记录，固化安全、幂等与留痕底线", 3));
            case RETROSPECTIVE -> {
                todos.add(todo("R03", "梳理技术债与稳定性改进项，纳入下阶段计划", 4));
                todos.add(todo("R02", "按复盘结论修订下阶段排期与回归窗口", 4));
            }
        }
        todos.add(todo("R04", "输出核心模块 API 契约与数据模型（含统一错误码）", 3));
        todos.add(todo("R05", "完成发布/搜索/留言关键页面原型与联调问题清单", 4));
        todos.add(todo("R06", "补充正常、异常与边界测试用例并设置冒烟门禁", 3));
        todos.add(todo("R07", "确认预算使用计划、验收口径与上线演示安排", 2));
        return todos;
    }

    private TodoItem todo(String roleId, String task, int days) {
        Role role = roleService.findById(roleId).orElse(null);
        String name = role == null ? roleId : role.getShortLabel();
        String due = TimeUtil.shortDate(LocalDate.now().plusDays(days).atStartOfDay()) + "（" + days + " 天内）";
        return new TodoItem(task, roleId, name, due);
    }

    private static String firstSentenceWithMarker(String content, int max) {
        String clean = content == null ? "" : content.replaceAll("\\s+", " ").trim();
        String[] sentences = clean.split("(?<=[。！？!?])");
        String chosen = clean;
        for (String sentence : sentences) {
            if (containsDisagreement(sentence)) {
                chosen = sentence.trim();
                break;
            }
        }
        return chosen.length() <= max ? chosen : chosen.substring(0, max) + "…";
    }
}
