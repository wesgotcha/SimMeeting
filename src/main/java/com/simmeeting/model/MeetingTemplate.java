package com.simmeeting.model;

import java.util.List;
import java.util.Optional;

/**
 * 会议模板。除固定议题与流程外，还为离线 Mock 与会议纪要提供结构化素材。
 */
public enum MeetingTemplate {
    REQUIREMENTS_REVIEW(
            "requirements",
            "需求评审会",
            "锁定 CampusTrade v1.0 的范围与验收标准",
            "围绕校园二手交易平台 v1.0 的功能边界、用户价值与验收标准展开评审，确保首版可交付、可演示。",
            List.of(
                    "明确目标用户与核心痛点，确认 v1.0 做与不做",
                    "逐项评审发布、搜索、收藏、留言、举报审核、信用评价的优先级",
                    "讨论关键分歧：范围、排期、技术成本与验收门槛",
                    "确认验收场景、责任人与下一步行动项"
            ),
            List.of(
                    "范围与验收：v1.0 只做发布、搜索、收藏、留言、举报审核和信用评价，不做在线支付、物流和站内即时聊天。",
                    "验收口径：每个核心功能都要能现场演示正常流程，并覆盖加载、空态、失败等异常提示。"
            ),
            List.of("R01", "R07", "R03", "R04", "R05", "R06", "R02")
    ),
    DESIGN_REVIEW(
            "design",
            "设计评审会",
            "评审 CampusTrade v1.0 的架构、接口契约与质量底线",
            "对系统架构、数据模型、API 契约、安全并发与测试策略进行评审，识别技术风险并形成可执行的开发约束。",
            List.of(
                    "确定总体架构与模块边界，说明为何适合 7 人团队和 2 万元预算",
                    "评审核心数据模型与 API 契约，明确前后端联调方式",
                    "识别性能、安全、并发与异常处理风险，确认技术底线",
                    "确定测试策略、联调依赖与开发前必须冻结的产出"
            ),
            List.of(
                    "架构选择：采用模块化单体，按用户、商品、互动、审核划分边界，API 契约先行，前后端并行开发。",
                    "质量底线：服务端必须做输入校验、权限控制、幂等与操作留痕，图片上传限制类型和大小。"
            ),
            List.of("R03", "R04", "R05", "R06", "R02", "R01", "R07")
    ),
    RETROSPECTIVE(
            "retrospective",
            "迭代复盘会",
            "复盘 CampusTrade v1.0 迭代进展并形成下阶段行动项",
            "回顾迭代目标完成情况，分析联调、需求变更与质量风险，沉淀有效做法并明确带负责人和截止日期的改进项。",
            List.of(
                    "回顾本轮迭代目标、已完成项与未完成项",
                    "分析联调、需求变更、估算偏差与质量问题的根因",
                    "总结值得保留的做法，并确定需要调整的流程",
                    "形成下阶段行动项：负责人、截止日期与验收方式"
            ),
            List.of(
                    "进展与问题：核心功能按迭代推进，但联调依赖、需求变更和测试压缩是当前最主要的进度风险。",
                    "改进方向：需求冻结后再排期，接口契约和冒烟用例前置，回归窗口不得被开发延期占用。"
            ),
            List.of("R02", "R01", "R03", "R04", "R05", "R06", "R07")
    );

    private final String key;
    private final String displayName;
    private final String defaultTopic;
    private final String description;
    private final List<String> agenda;
    private final List<String> summaryInsights;
    private final List<String> speakingOrder;

    MeetingTemplate(String key, String displayName, String defaultTopic, String description,
                    List<String> agenda, List<String> summaryInsights, List<String> speakingOrder) {
        this.key = key;
        this.displayName = displayName;
        this.defaultTopic = defaultTopic;
        this.description = description;
        this.agenda = List.copyOf(agenda);
        this.summaryInsights = List.copyOf(summaryInsights);
        this.speakingOrder = List.copyOf(speakingOrder);
    }

    /**
     * 预设角色出场顺序（角色编号）。用户所选角色占据自己的位置；排在其前的 AI 角色先开场。
     */
    public List<String> getSpeakingOrder() {
        return speakingOrder;
    }

    public String getKey() {
        return key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDefaultTopic() {
        return defaultTopic;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getAgenda() {
        return agenda;
    }

    public List<String> getSummaryInsights() {
        return summaryInsights;
    }

    public String getRoundFocus(int round, int totalRounds) {
        int safeTotal = Math.max(1, totalRounds);
        int safeRound = Math.max(1, Math.min(round, safeTotal));
        if (safeRound == 1) {
            return "开场与目标对齐：" + agenda.get(0);
        }
        if (safeRound == safeTotal) {
            return "收口与确认：" + agenda.get(agenda.size() - 1);
        }
        int middleCount = agenda.size() - 2;
        if (middleCount <= 0) {
            return "深入讨论：" + agenda.get(0);
        }
        int span = Math.max(1, safeTotal - 2);
        int offset = Math.min(middleCount - 1, (safeRound - 2) * middleCount / span);
        return "深入讨论：" + agenda.get(1 + offset);
    }

    public String getStageName(int round, int totalRounds) {
        if (round <= 1) {
            return "开场";
        }
        if (round >= totalRounds) {
            return "收口";
        }
        return "深入讨论";
    }

    public static Optional<MeetingTemplate> fromKey(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String trimmed = value.trim();
        for (MeetingTemplate template : values()) {
            if (template.key.equalsIgnoreCase(trimmed)
                    || template.name().equalsIgnoreCase(trimmed)
                    || template.displayName.equals(trimmed)) {
                return Optional.of(template);
            }
        }
        return Optional.empty();
    }
}
