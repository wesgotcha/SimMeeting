package com.simmeeting.service;

import com.simmeeting.model.Role;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内置 7 个默认角色卡（spec 表 1）。角色卡同时携带 TTS 2.0、TTS 3.0 与 TTS V1 的默认音色映射。
 */
public final class RoleCatalog {
    private static final List<Role> ROLES = List.of(
            new Role("R01", "张岚", "产品负责人",
                    "用最小范围交付真正解决学生问题的 CampusTrade v1.0",
                    List.of("用户价值", "范围", "验收标准"),
                    "目标导向，先问“解决谁的什么问题”，决断快",
                    "技术可行性与测试成本；压力下容易压缩测试时间",
                    List.of("解决谁的什么问题？", "这个放进 v1.1。", "验收标准写清楚。"),
                    "#C2741A",
                    "zh_female_cancan_uranus_bigtts",
                    "multi_female_zhixingnv_v3_uranus_bigtts",
                    "zh_female_cancan_mars_bigtts"),
            new Role("R02", "陈诚", "项目经理",
                    "在 12 周和 2 万元约束内让 7 人团队按里程碑稳定交付",
                    List.of("计划", "风险", "依赖", "行动项"),
                    "稳健、量化，喜欢用“人日/截止日期”说话",
                    "技术细节；有时过于乐观，低估联调成本",
                    List.of("按 7 人团队估算……", "截止日期是哪天？", "先更新风险登记表。"),
                    "#2563EB",
                    "zh_male_ruyayichen_uranus_bigtts",
                    "multi_male_m191_v3_uranus_bigtts",
                    "zh_male_M392_conversation_wvae_bigtts"),
            new Role("R03", "王工", "架构师",
                    "在预算与周期约束下保证系统结构清晰、安全、可维护",
                    List.of("结构", "性能", "安全", "技术债"),
                    "理性，先讲约束再给方案",
                    "用户情绪与排期压力；有时过于保守",
                    List.of("先说约束。", "接口契约先行。", "这三个底线不能省。"),
                    "#475569",
                    "zh_male_m191_uranus_bigtts",
                    "multi_male_taocheng_v3_uranus_bigtts",
                    "zh_male_ahu_conversation_wvae_bigtts"),
            new Role("R04", "赵磊", "后端开发",
                    "用稳定、可联调的接口和可靠的数据模型支撑核心业务",
                    List.of("API", "数据模型", "并发", "稳定性"),
                    "直接、务实，要求先定接口契约",
                    "交互体验；不喜欢需求中途变更",
                    List.of("先定接口契约。", "字段冻结后再改要评估返工。", "异常码统一。"),
                    "#0D9488",
                    "zh_male_liufei_uranus_bigtts",
                    "multi_male_yangguangqingnian_v3_uranus_bigtts",
                    "zh_male_yangguangqingnian_mars_bigtts"),
            new Role("R05", "周敏", "前端开发",
                    "让每条核心路径在真实使用场景下都顺畅、明确、有反馈",
                    List.of("交互", "兼容性", "接口联调"),
                    "用户视角，爱提反例和边界场景",
                    "服务端容量；容易低估后端工作量",
                    List.of("我提个反例。", "空态和错误态呢？", "字段和错误码先对齐。"),
                    "#DB2777",
                    "zh_female_xiaohe_uranus_bigtts",
                    "multi_female_tuanzi_v3_uranus_bigtts",
                    "zh_female_wanwanxiaohe_moon_bigtts"),
            new Role("R06", "孙悦", "测试工程师",
                    "用可执行的验收标准和回归门禁守住上线质量",
                    List.of("可测性", "边界", "回归", "质量门禁"),
                    "严谨、清单化，先问“预期结果是什么”",
                    "商业优先级；容易被认为“拖进度”",
                    List.of("预期结果是什么？", "这条有边界用例吗？", "冒烟不过不能合。"),
                    "#7C3AED",
                    "zh_female_vv_uranus_bigtts",
                    "multi_female_wenroushunv_v3_uranus_bigtts",
                    "zh_female_qingxin_mars_bigtts"),
            new Role("R07", "何总", "客户代表",
                    "确保预算花在看得见的价值上，按时上线并守住口碑",
                    List.of("业务价值", "预算", "验收", "口碑"),
                    "结果导向，偶尔强势，不懂技术细节",
                    "技术约束；容易承诺过多",
                    List.of("我只看结果。", "12 周能上线吗？", "先给我看能演示的主线。"),
                    "#B91C1C",
                    "zh_male_dayi_uranus_bigtts",
                    "multi_female_wenrouxiaoya_v3_uranus_bigtts",
                    "zh_female_wenrouxiaoya_moon_bigtts")
    );

    private static final Map<String, Role> BY_ID = new LinkedHashMap<>();

    static {
        for (Role role : ROLES) {
            BY_ID.put(role.getId(), role);
        }
    }

    private RoleCatalog() {
    }

    public static List<Role> roles() {
        return ROLES;
    }

    public static Map<String, Role> roleMap() {
        return Map.copyOf(BY_ID);
    }

    public static List<Role> copyRoles() {
        List<Role> copy = new ArrayList<>();
        for (Role r : ROLES) {
            copy.add(new Role(r.getId(), r.getName(), r.getTitle(), r.getGoal(), r.getConcerns(),
                    r.getSpeakingStyle(), r.getBlindSpot(), r.getTypicalPhrases(), r.getColorHex(),
                    r.getV2VoiceId(), r.getV3VoiceId(), r.getV1VoiceId()));
        }
        return copy;
    }
}
