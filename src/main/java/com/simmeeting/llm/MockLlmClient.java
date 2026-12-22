package com.simmeeting.llm;

import com.simmeeting.exception.LlmException;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;
import com.simmeeting.model.Role;

import java.util.Map;

/**
 * 离线 Mock LLM：不发起任何网络请求，按角色卡 + 会议阶段 + 是否必须提出分歧生成差异化发言。
 * 每个角色有独立的表达库，且分歧发言一定包含明确的不同意见标记，保证离线也能完成 8 轮会议。
 */
public class MockLlmClient implements LlmClient {
    private static final Map<String, String[]> NORMAL = Map.of(
            "R01", new String[]{
                    "我先回到用户价值：{focus}。针对“{excerpt}”，我建议把验收标准写成可演示的 3 个场景——发布一件商品、搜到并收藏、留言后被卖家回复；做不到这三件事的功能一律不进 v1.0。",
                    "从产品范围看，{focus}必须服务于“让学生更快完成一次可信的二手交易”。对“{excerpt}”我先追问：解决的是谁的什么问题？如果只是锦上添花，就放进 v1.1，12 周内先保住核心闭环。",
                    "我倾向先定验收口径再谈方案。围绕{focus}，每个需求都要有可观察的结果：页面能操作、数据能保存、异常有提示。对“{excerpt}”我可以在今天内给出优先级，但不能无限加需求。",
                    "我先把{focus}收敛成一个决定：v1.0 只做发布、搜索、收藏、留言、举报审核和信用评价。用户刚才说“{excerpt}”，可以讨论，但任何新增项都要说明替换掉哪个现有范围。"
            },
            "R02", new String[]{
                    "我把{focus}落成计划：本周完成需求冻结，2 周出接口契约和原型，第 9 周完成联调，第 10-11 周回归，第 12 周上线。针对“{excerpt}”，我按 7 人团队估 18 人日，下周三前给出里程碑表。",
                    "从进度看，{focus}最大的依赖是接口冻结和测试数据。我建议把“{excerpt}”拆成 3 个可交付项，负责人和截止日期今天确认，每天站会只跟踪阻塞项，避免最后两周集中返工。",
                    "我按 12 周倒排：需求评审后第 2 周冻结范围，第 4 周完成开发自测，第 7 周功能冻结，第 9 周联调完成。围绕{focus}，我会把风险登记表更新到共享文档，本周五前确认联调环境。",
                    "量化一下：7 个人的有效开发时间大约 60 人日，{focus}至少占 6 人日。对“{excerpt}”我建议给 2 天缓冲，但需要产品确认优先级，否则计划只能靠加班兜底。"
            },
            "R03", new String[]{
                    "先说约束：2 万元预算、7 人团队、12 周周期，决定了{focus}不能用重架构。我建议单体应用加清晰分层，接口契约先行；对“{excerpt}”先明确数据一致性和权限边界，再谈实现。",
                    "从架构角度，{focus}要守住三条底线：接口幂等、输入校验、敏感操作留痕。围绕“{excerpt}”，我建议收藏、留言、举报审核都做服务端校验，图片上传限制类型和大小，避免把风险留到上线后。",
                    "我先给结论：v1.0 采用模块化单体，模块边界按用户、商品、互动、审核划分。{focus}的关键是依赖方向单一，禁止跨层直接访问数据；对“{excerpt}”我要求先出一页接口契约再排开发。",
                    "技术上可行，但要有条件。{focus}涉及搜索与列表分页，我建议先做数据库索引和缓存预案，不做过度设计；对“{excerpt}”我需要看到峰值估算，否则无法保证性能与稳定的平衡。"
            },
            "R04", new String[]{
                    "后端先定契约：{focus}对应 4 组接口——商品 CRUD、搜索分页、收藏与留言、举报与评价。针对“{excerpt}”，我建议统一返回结构和错误码，本周三前给出 OpenAPI 草案，所有人按契约联调。",
                    "实现上，{focus}我关注三件事：数据库索引、并发写入和幂等。围绕“{excerpt}”，我的建议是留言与举报用事务保证一致，搜索先做关键词加分页，所有外部输入都做白名单校验。",
                    "从接口角度，{focus}需要把边界情况写进契约：空结果、无权限、重复收藏、分页越界、图片超限。对“{excerpt}”我可以先出可联调的 Mock 接口，但字段一旦冻结，中途变更要同步评估返工量。",
                    "我这边可以落地，但依赖先明确：{focus}需要用户、商品、审核三张核心表及状态字段。对“{excerpt}”我建议按 2 天一个增量交付，先打通发布到搜索的主链路，再接留言和评价。"
            },
            "R05", new String[]{
                    "我站在用户操作路径看{focus}：发布商品最好 3 步内完成，搜索要有空态和加载态，收藏要即时反馈。对“{excerpt}”我建议先画关键页面原型，并列出不同屏幕宽度下的边界场景。",
                    "前端这边，{focus}我会先确认接口字段和错误提示文案。围绕“{excerpt}”我提两个反例：弱网下重复点击提交、图片过大导致发布失败；这两种情况必须有明确提示和重试入口。",
                    "从体验看，{focus}不能只考虑正常流程：未登录点收藏、搜索无结果、留言含敏感词、分页到底，都要有对应界面。对“{excerpt}”我建议把交互稿和接口 Mock 对齐后并行开发，减少联调等待。",
                    "我可以先做可点击原型。{focus}涉及发布表单、搜索筛选和留言列表，建议统一组件风格和提示语；对“{excerpt}”我需要后端尽早给字段和错误码，否则只能先用假数据占位。"
            },
            "R06", new String[]{
                    "我先问预期结果：{focus}的验收标准要可执行。针对“{excerpt}”，我建议每条需求配 1 个正常用例和 2 个异常用例，例如未登录收藏、重复举报、超长留言；本周四前我出测试清单。",
                    "按质量门禁，{focus}至少要覆盖边界、权限和回归。围绕“{excerpt}”，我会重点验证：搜索特殊字符、分页越界、重复提交、越权编辑；冒烟用例不通过就不允许进入联调。",
                    "从可测性看，{focus}需要明确输入限制和错误码，否则无法判断通过还是失败。对“{excerpt}”我建议把验收数据提前准备好，并定义回归范围：发布、搜索、收藏、留言、举报、评价六条主链路。",
                    "我建议把{focus}写进质量门禁：开发自测通过、接口契约一致、冒烟用例全绿才允许合入。对“{excerpt}”我需要负责人确认边界值，尤其是留言长度、图片大小和评价次数。"
            },
            "R07", new String[]{
                    "我只看结果：预算 2 万元、12 周上线，{focus}必须能向师生演示出价值。针对“{excerpt}”，我关心发布、搜索、收藏、留言、举报和评价能不能顺畅走通，别把时间花在看不见的地方。",
                    "从业务角度，{focus}要回答一个问题：学生为什么愿意用、学校为什么放心。围绕“{excerpt}”，我建议把举报审核和信用评价做出可见效果，同时明确 v1.0 不做在线支付、物流和站内即时聊天。",
                    "我关心上线后的口碑。{focus}如果出现虚假信息或违规商品却处理不了，功能再多也没用。对“{excerpt}”我希望看到审核流程和响应时限，别等技术细节都完美了才让我看演示。",
                    "预算就这么多，{focus}要算投入产出。对“{excerpt}”我的意见是：核心流程先上线，能演示、能审核、能评价；锦上添花的功能放到后续版本，不要影响第 12 周交付。"
            }
    );

    private static final Map<String, String> OPENING = Map.of(
            "R01", "大家好，我是产品负责人张岚。开场我先定个调：本次会议要把 CampusTrade v1.0 的范围和验收口径说清楚，只保留能现场演示的核心闭环，新增需求都要说明替换关系。",
            "R02", "大家好，我是项目经理陈诚。开场先对齐节奏：本次会议要确认范围、责任人和关键节点，我会按 12 周倒排里程碑，今天需要把分歧收敛成带截止日期的行动项。",
            "R03", "大家好，我是架构师王工。开场先提醒一句：接口契约、输入校验和权限边界必须在开发前定清楚，否则联调阶段一定返工；技术上可行，但要先明确底线和约束。",
            "R04", "大家好，我是后端开发赵磊。开场我先关注接口契约和错误码能否尽早冻结，前后端按同一套返回结构联调；范围一旦确认，我会给出分阶段可联调的接口计划。",
            "R05", "大家好，我是前端开发周敏。开场我想确认关键页面的主流程和异常态：发布、搜索、收藏、留言都要有空态、加载态和错误提示，原型和字段需要尽早对齐。",
            "R06", "大家好，我是测试工程师孙悦。开场我先问验收标准：每条核心需求都需要明确的预期结果和异常用例，回归窗口和冒烟门禁要提前写进计划，不能最后再压缩。",
            "R07", "大家好，我是客户代表何总，先表个态：预算和 12 周上线窗口是硬约束。我最关心核心流程能不能按期演示、能不能审核和评价，别把时间花在看不见的功能上。"
    );

    private static final Map<String, String[]> DISAGREE = Map.of(
            "R01", new String[]{
                    "我有不同意见：{prev}的方案容易把范围越做越大。回到{focus}，v1.0 的成功标准是学生能完成一次可信交易闭环，不是功能数量；我建议把非核心项明确放到 v1.1，并写进验收清单。",
                    "我不完全同意{prev}。{focus}首先要回答用户价值，而不是先堆技术方案或排期承诺。我的底线是：在线支付、物流、站内即时聊天都不进 v1.0，验收场景必须能现场演示。",
                    "我有不同意见：我理解{prev}的担心，但{focus}不能为了赶进度牺牲核心体验。对“{excerpt}”，我要求补齐可衡量的验收标准；如果排期不够，宁可砍范围，也不降低发布、搜索和留言的可用性。"
            },
            "R02", new String[]{
                    "我和{prev}看法不同：{focus}如果不在本周冻结，后面的联调会被挤压。我的方案是设两个硬节点：接口契约第 3 周冻结、功能第 7 周冻结；逾期就砍低优先级需求，而不是无限顺延。",
                    "我要提醒{prev}：计划不能只靠口头承诺。围绕{focus}，我建议把每项工作拆到 1-2 人日，并明确依赖和截止日期；否则风险会在第 9 周联调时集中爆发。",
                    "我不同意现在把话说得太满。{focus}涉及前后端和测试的串行依赖，按经验联调至少预留 5 人日；如果{prev}坚持压缩，我需要同步调整范围或上线日期，请现在拍板。"
            },
            "R03", new String[]{
                    "我不同意{prev}的乐观估计。{focus}里接口契约、权限校验和异常码定义至少要 3 人日，否则前后端会在联调阶段互相返工；先把契约和验收用例定下来，再压缩排期。",
                    "我要给{prev}提个反例：{focus}如果先做界面再补接口，安全校验和分页边界很容易漏。我的立场是先定 API 契约和数据模型，前端用 Mock 并行开发，测试按契约做回归。",
                    "从技术风险看，{prev}把问题想简单了。{focus}需要明确失败重试、并发写入和举报审核的权限控制；预算有限可以简化实现，但不能省掉输入校验、日志和备份这三项底线。"
            },
            "R04", new String[]{
                    "我不同意{prev}先做后改的做法。{focus}必须先把接口契约和错误码定死，否则前后端联调会反复返工；我建议本周三前评审 OpenAPI，字段变更走书面确认。",
                    "从后端实现看，我不同意{prev}低估了边界情况。{focus}至少要处理并发收藏、重复提交和越权修改；我主张先在契约里写清校验规则，再开始写业务代码。",
                    "我有不同看法：{prev}关注的范围可以讨论，但不能压掉服务端校验。围绕{focus}，我要求保留事务、幂等和审计日志，否则举报审核和信用评价出了问题无法追溯。"
            },
            "R05", new String[]{
                    "我不同意{prev}只从后端或进度角度看问题。{focus}如果忽略界面边界，用户会直接卡在发布和留言流程；比如图片上传失败、重复点击提交，都需要前端状态机和清晰提示，这些要计入工作量。",
                    "我提个反例：{prev}说按契约联调就行，但{focus}里字段含义、时间格式、空值约定不统一，前端照样要返工。我建议在契约评审时拉上前端和测试一起确认。",
                    "我的看法不同：{prev}把{focus}估得太轻了。空态、加载态、错误态和兼容性都要设计，前后端联调至少还要预留 1 人日；如果时间不够，应先保证发布、搜索、收藏三条主路径。"
            },
            "R06", new String[]{
                    "我不同意{prev}压缩测试时间的安排。{focus}如果没有回归窗口，前面省下的 1 天会在上线后加倍偿还；我的底线是第 10-11 周保留完整回归，并提前在第 6 周做第一次冒烟。",
                    "我要对{prev}的方案提个问题：预期结果是什么？{focus}只说“可用”无法验收。我要求补充明确的输入边界和失败提示，并在联调前冻结测试用例，否则质量门禁无法执行。",
                    "从质量风险看，我不能同意跳过回归。{focus}涉及搜索、收藏、留言、举报多个入口，改一处可能影响多处；我建议按影响面做自动化冒烟，至少保留 2 天集中回归。"
            },
            "R07", new String[]{
                    "我不同意{prev}把节奏拖得太慢。{focus}如果为了技术完美错过 12 周窗口，预算和口碑都受不了；可以分阶段上线，但发布、搜索、留言、举报、评价这条主线必须按期演示。",
                    "我有不同意见：站在客户角度，{prev}的担心可以理解，但别把问题复杂化。{focus}先保证学生能发商品、能搜到、能留言、能举报，验收时我只看真实流程，不接受“还差联调”这种理由。",
                    "我有不同意见：{prev}只盯着风险，却没给我上线后的业务结果。围绕{focus}，我要求给出可演示的验收场景和明确上线日期；只要守住合规和审核底线，就应该往前推，而不是继续加需求。"
            }
    );

    @Override
    public LlmReply complete(LlmRequest request) throws LlmException {
        Role role = request.aiRole();
        if (request.round() == 1 && request.directive() != null && request.directive().contains("会议开场环节")) {
            String opening = OPENING.get(role.getId());
            if (opening != null) {
                return new LlmReply(OutputGuard.clean(opening, role), "Mock 离线", false, null);
            }
        }
        String[] bank = request.mustDisagree() ? DISAGREE.get(role.getId()) : NORMAL.get(role.getId());
        if (bank == null || bank.length == 0) {
            throw new LlmException(LlmException.Kind.CONFIG, "未知角色 " + role.getId(),
                    "Mock 模式缺少角色 " + role.getId() + " 的发言脚本。请检查角色编号是否为 R01-R07，或重启程序重试。");
        }
        String focus = request.template().getRoundFocus(request.round(), request.targetRounds());
        String excerpt = safeExcerpt(request.userInput());
        String prev = request.previousSpeakerName() == null || request.previousSpeakerName().isBlank()
                ? "上一位" : request.previousSpeakerName();
        int ordinal = request.previousReply() == null || request.previousReply().isBlank() ? 0 : 1;
        int idx = Math.floorMod(request.round() * 7 + ordinal * 3 + request.template().ordinal() * 2
                + role.getId().hashCode(), bank.length);
        String text = bank[idx]
                .replace("{focus}", focus)
                .replace("{excerpt}", excerpt)
                .replace("{prev}", prev);
        if (request.mentioned() && !request.mustDisagree() && !text.startsWith("你点到我")) {
            text = "你点到我，我就直说。" + text;
        }
        return new LlmReply(OutputGuard.clean(text, role), "Mock 离线", false, null);
    }

    @Override
    public String engineName() {
        return "Mock 离线";
    }

    private static String safeExcerpt(String input) {
        if (input == null || input.isBlank()) {
            return "刚才的提议";
        }
        String text = input.replaceAll("@\\S+", " ")
                .replaceAll("[\\r\\n\\t\"]+", " ")
                .replaceAll("[“”]", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (text.isEmpty()) {
            return "刚才的提议";
        }
        return text.length() <= 24 ? text : text.substring(0, 24) + "…";
    }
}
