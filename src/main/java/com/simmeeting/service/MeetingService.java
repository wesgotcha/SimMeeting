package com.simmeeting.service;

import com.simmeeting.exception.LlmException;
import com.simmeeting.exception.StorageException;
import com.simmeeting.exception.ValidationException;
import com.simmeeting.llm.LlmClient;
import com.simmeeting.llm.MockLlmClient;
import com.simmeeting.llm.OutputGuard;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingSummary;
import com.simmeeting.model.MeetingStatus;
import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.Message;
import com.simmeeting.model.MessageType;
import com.simmeeting.model.Role;
import com.simmeeting.model.User;
import com.simmeeting.repository.MeetingRepository;
import com.simmeeting.service.ResponderSelector.Plan;
import com.simmeeting.service.ResponderSelector.PlannedResponder;
import com.simmeeting.util.TimeUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 会议核心流程：开会 -> 用户发言 -> 选择 1-2 个 AI 角色回应 -> 8 轮推进 -> 生成纪要并保存。
 * 依赖 LlmClient（Strategy）、MeetingRepository（Repository）、ResponderSelector 与 SummaryService。
 */
public class MeetingService {
    private final LlmClient llmClient;
    private final RoleService roleService;
    private final MeetingRepository meetingRepository;
    private final ResponderSelector responderSelector;
    private final SummaryService summaryService;
    private final MockLlmClient emergencyMock = new MockLlmClient();

    public MeetingService(LlmClient llmClient, RoleService roleService, MeetingRepository meetingRepository) {
        this.llmClient = llmClient;
        this.roleService = roleService;
        this.meetingRepository = meetingRepository;
        this.responderSelector = new ResponderSelector(roleService);
        this.summaryService = new SummaryService(roleService);
    }

    public record TurnResult(Message userMessage, List<Message> aiMessages, int round, boolean reachedTarget,
                             List<String> notices) {
    }

    public record RoleSwitchResult(Role fromRole, Role toRole, Message systemMessage) {
    }

    public record OpeningResult(List<Message> aiMessages, List<String> notices) {
    }

    public Meeting startMeeting(User user, String roleId, MeetingTemplate template, String customTopic,
                                int targetRounds) throws ValidationException, StorageException {
        if (user == null) {
            throw new ValidationException("请先登录后再创建会议。");
        }
        Role userRole = roleService.requireById(roleId);
        if (template == null) {
            throw new ValidationException("请选择会议模板（需求评审会 / 设计评审会 / 迭代复盘会）。");
        }
        String topic = customTopic == null ? "" : customTopic.trim();
        if (topic.isEmpty()) {
            topic = template.getDefaultTopic();
        }
        if (topic.length() > 120) {
            topic = topic.substring(0, 120);
        }
        int rounds = Math.max(Meeting.MIN_ROUNDS, Math.min(12, targetRounds));
        Meeting meeting = Meeting.create(user, userRole, template, topic, rounds);
        List<Role> ordered = SpeakingOrder.rolesInOrder(template, roleService);
        int userIndex = SpeakingOrder.indexOfRole(ordered, userRole.getId());
        meeting.setNextResponderCursor(ordered.isEmpty() ? 0 : (Math.max(0, userIndex) + 1) % ordered.size());
        // 若预设顺序中用户排第一，则由用户开场；否则先由排在前面的 AI 角色逐位简短开场。
        meeting.setOpeningCompleted(userIndex <= 0);
        String openingHint = userIndex > 0
                ? "在你之前出场的 AI 角色将先按预设顺序做简短开场，随后轮到你发言。"
                : "按预设出场顺序，本轮由你开场发言。";
        meeting.addMessage(Message.system("会议开始：" + template.getDisplayName() + "，议题：“" + topic
                + "”。你的角色是 " + userRole.getDisplayName() + "，其余角色由 AI 扮演。预设出场顺序："
                + SpeakingOrder.describeShort(ordered, userRole.getId()) + "。" + openingHint, 0));
        meetingRepository.saveDraft(meeting);
        return meeting;
    }

    /**
     * 按模板预设出场顺序，让排在用户角色之前的 AI 角色依次做简短开场。
     * 幂等：已完成开场时直接返回空结果；任何单次 LLM 失败都由 callLlmSafely 兜底，不中断开场。
     */
    public OpeningResult generateOpening(Meeting meeting, TurnListener listener) throws ValidationException {
        TurnListener events = listener == null ? TurnListener.NOOP : listener;
        if (meeting == null) {
            throw new ValidationException("当前没有进行中的会议。请先选择会议模板并开始会议。");
        }
        if (meeting.isFinished()) {
            throw new ValidationException("会议已结束，不能再生成开场。");
        }
        if (meeting.isOpeningCompleted()) {
            return new OpeningResult(List.of(), List.of());
        }
        Role userRole = roleService.requireById(meeting.getUserRoleId());
        MeetingTemplate template = meeting.getTemplate();
        List<Role> ordered = SpeakingOrder.rolesInOrder(template, roleService);
        int userIndex = SpeakingOrder.indexOfRole(ordered, userRole.getId());
        List<Role> aiParticipants = new ArrayList<>();
        for (Role role : roleService.list()) {
            if (!role.getId().equals(meeting.getUserRoleId())) {
                aiParticipants.add(role);
            }
        }
        List<String> notices = new ArrayList<>();
        Set<String> emittedNotices = new HashSet<>();
        List<Message> openingMessages = new ArrayList<>();
        String previousReply = null;
        String previousSpeakerName = null;
        int limit = userIndex < 0 ? 0 : userIndex;
        for (int i = 0; i < limit; i++) {
            Role aiRole = ordered.get(i);
            if (aiRole.getId().equals(userRole.getId())) {
                continue;
            }
            String directive = "这是会议开场环节，你在预设出场顺序中第 " + (i + 1) + " 位出场。请做 60-120 字简短开场："
                    + "说明你代表哪个岗位、对本议题最关注的一个问题或风险，以及你希望会议达成的目标；"
                    + "不要替用户角色发言，不要做会议主持串词，不要重复前面角色的观点。";
            LlmRequest request = new LlmRequest(aiRole, userRole, template, meeting.getTopic(), 1,
                    meeting.getTargetRounds(), new ArrayList<>(meeting.getMessages()), List.copyOf(aiParticipants),
                    "会议开始，请按预设出场顺序进行简短开场。", previousReply, previousSpeakerName,
                    false, false, directive);
            LlmReply reply = callLlmSafely(request);
            emitNotice(reply.notice(), notices, emittedNotices, events);
            String content = OutputGuard.clean(reply.content(), aiRole);
            if (content.isEmpty()) {
                reply = callLlmSafely(retryRequest(request, aiRole, directive));
                emitNotice(reply.notice(), notices, emittedNotices, events);
                content = OutputGuard.clean(reply.content(), aiRole);
            }
            if (content.isEmpty()) {
                content = "我先从" + aiRole.getTitle() + "角度提一个关注点：请先明确本议题的目标、边界与验收口径，再展开细节。";
            }
            MessageType delivery = MessageType.TEXT;
            try {
                MessageType chosen = events.chooseAiDeliveryType(aiRole, content, 0);
                if (chosen == MessageType.TEXT || chosen == MessageType.VOICE) {
                    delivery = chosen;
                }
            } catch (RuntimeException e) {
                String notice = "语音播报出现异常，已保留文字回复并继续会议。可检查音频设备或语音配置后重试。";
                emitNotice(notice, notices, emittedNotices, events);
            }
            Message message = Message.ai(aiRole, content, delivery, 0);
            meeting.addMessage(message);
            openingMessages.add(message);
            previousReply = content;
            previousSpeakerName = aiRole.getName();
            events.onAiMessage(message, aiRole);
            persistDraft(meeting, events, notices);
        }
        meeting.setOpeningCompleted(true);
        persistDraft(meeting, events, notices);
        return new OpeningResult(List.copyOf(openingMessages), List.copyOf(notices));
    }

    /**
     * 调用方（界面）必须先完成二次确认，再调用本方法写入角色切换记录。
     */
    public RoleSwitchResult applyRoleSwitch(Meeting meeting, String roleQuery)
            throws ValidationException, StorageException {
        if (meeting == null) {
            throw new ValidationException("当前没有进行中的会议。请先新建会议。");
        }
        if (meeting.isFinished()) {
            throw new ValidationException("会议已结束，不能再切换角色。请新建一场会议。");
        }
        Role newRole = roleService.requireResolved(roleQuery);
        Role oldRole = roleService.requireById(meeting.getUserRoleId());
        if (oldRole.getId().equals(newRole.getId())) {
            throw new ValidationException("你当前已经是 " + oldRole.getDisplayName() + "，无需重复切换。");
        }
        meeting.setUserRoleId(newRole.getId());
        String note = oldRole.getShortLabel() + " → " + newRole.getShortLabel();
        meeting.addRoleSwitchNote(note);
        Message message = Message.system("角色切换（已二次确认）：用户由 " + oldRole.getDisplayName()
                + " 切换为 " + newRole.getDisplayName() + "；后续 AI 将不再扮演 " + newRole.getName()
                + "，也不会替用户发言。", meeting.getCurrentRound());
        meeting.addMessage(message);
        meetingRepository.saveDraft(meeting);
        return new RoleSwitchResult(oldRole, newRole, message);
    }

    public TurnResult processTurn(Meeting meeting, String rawInput, TurnListener listener)
            throws ValidationException {
        return processTurn(meeting, rawInput, listener, false);
    }

    /**
     * @param fromVoice 为 true 时把用户这条发言记录为 VOICE（语音输入），否则为 TEXT。
     */
    public TurnResult processTurn(Meeting meeting, String rawInput, TurnListener listener, boolean fromVoice)
            throws ValidationException {
        TurnListener events = listener == null ? TurnListener.NOOP : listener;
        if (meeting == null) {
            throw new ValidationException("当前没有进行中的会议。请先选择会议模板并开始会议。");
        }
        if (meeting.isFinished()) {
            throw new ValidationException("会议已结束。请返回历史会议查看纪要，或新建一场会议继续讨论。");
        }
        if (!meeting.isOpeningCompleted()) {
            throw new ValidationException("会议还在按预设出场顺序进行 AI 开场，请等开场发言结束后再发言。");
        }
        String input = rawInput == null ? "" : rawInput.trim();
        if (input.isEmpty()) {
            throw new ValidationException("发言内容为空。请输入要讨论的文字，或使用 /help 查看可用命令。");
        }
        if (input.length() > 1000) {
            throw new ValidationException("单次发言最多 1000 字，当前为 " + input.length()
                    + " 字。请精简后分次发送，或先整理成要点再讨论。");
        }
        if (meeting.getCurrentRound() >= meeting.getTargetRounds()) {
            throw new ValidationException("已完成目标轮数（" + meeting.getTargetRounds()
                    + " 轮）。请点击“结束会议”或输入 /end 生成纪要并保存记录。");
        }

        Role userRole = roleService.requireById(meeting.getUserRoleId());
        int round = meeting.getCurrentRound() + 1;
        MessageType userDelivery = fromVoice ? MessageType.VOICE : MessageType.TEXT;
        Message userMessage = Message.user(userRole, input, userDelivery, round);
        meeting.addMessage(userMessage);
        meeting.setCurrentRound(round);
        events.onUserMessage(userMessage);
        List<String> notices = new ArrayList<>();
        persistDraft(meeting, events, notices);

        Plan plan = responderSelector.plan(meeting, input);
        for (String notice : plan.notices()) {
            notices.add(notice);
            events.onNotice(notice);
        }

        List<Role> aiParticipants = new ArrayList<>();
        for (Role role : roleService.list()) {
            if (!role.getId().equals(userRole.getId())) {
                aiParticipants.add(role);
            }
        }

        List<Message> aiMessages = new ArrayList<>();
        String previousReply = null;
        String previousSpeakerName = userRole.getName();
        Set<String> emittedNotices = new HashSet<>();

        for (PlannedResponder planned : plan.responders()) {
            Role aiRole = planned.role();
            String directive = planned.directive();
            LlmRequest request = new LlmRequest(
                    aiRole, userRole, meeting.getTemplate(), meeting.getTopic(), round, meeting.getTargetRounds(),
                    new ArrayList<>(meeting.getMessages()), List.copyOf(aiParticipants), input,
                    previousReply, previousSpeakerName, planned.mustDisagree(), planned.mentioned(), directive);

            LlmReply reply = callLlmSafely(request);
            emitNotice(reply.notice(), notices, emittedNotices, events);
            String content = OutputGuard.clean(reply.content(), aiRole);
            if (content.isEmpty()) {
                reply = callLlmSafely(retryRequest(request, aiRole, "请给出你对本轮议题的一段具体发言。"));
                emitNotice(reply.notice(), notices, emittedNotices, events);
                content = OutputGuard.clean(reply.content(), aiRole);
            }
            if (content.isEmpty()) {
                content = "我需要更多信息才能继续判断，请补充一下这个问题的背景和预期结果。";
            }

            if (planned.mustDisagree() && !SummaryService.containsDisagreement(content)) {
                LlmRequest retry = retryRequest(request, aiRole,
                        "你刚才的发言没有明确表达不同意见。请只输出一段发言，明确说出你不同意"
                                + previousSpeakerName + "的哪一点，并给出理由；不要简单附和。");
                try {
                    LlmReply second = callLlmSafely(retry);
                    emitNotice(second.notice(), notices, emittedNotices, events);
                    String secondContent = OutputGuard.clean(second.content(), aiRole);
                    if (!secondContent.isEmpty()) {
                        content = secondContent;
                    }
                } catch (RuntimeException ignored) {
                    // 保留第一次回复，继续会议
                }
                if (!SummaryService.containsDisagreement(content)) {
                    content = "我有不同看法：" + content;
                }
            }

            MessageType delivery = MessageType.TEXT;
            try {
                MessageType chosen = events.chooseAiDeliveryType(aiRole, content, round);
                if (chosen == MessageType.TEXT || chosen == MessageType.VOICE) {
                    delivery = chosen;
                }
            } catch (RuntimeException e) {
                String notice = "语音播报出现异常，已保留文字回复并继续会议。可检查音频设备或语音配置后重试。";
                if (emittedNotices.add(notice)) {
                    notices.add(notice);
                    events.onNotice(notice);
                }
            }

            Message aiMessage = Message.ai(aiRole, content, delivery, round);
            meeting.addMessage(aiMessage);
            aiMessages.add(aiMessage);
            previousReply = content;
            previousSpeakerName = aiRole.getName();
            events.onAiMessage(aiMessage, aiRole);
            persistDraft(meeting, events, notices);
        }

        boolean reached = meeting.getCurrentRound() >= meeting.getTargetRounds();
        return new TurnResult(userMessage, List.copyOf(aiMessages), round, reached, List.copyOf(notices));
    }

    private LlmRequest retryRequest(LlmRequest original, Role aiRole, String directive) {
        return new LlmRequest(aiRole, original.userRole(), original.template(), original.topic(), original.round(),
                original.targetRounds(), original.recentMessages(), original.aiParticipants(), original.userInput(),
                original.previousReply(), original.previousSpeakerName(), original.mustDisagree(),
                original.mentioned(), directive);
    }

    /**
     * 无论配置如何，LLM 失败都不让会议崩溃：优先使用调用方传入的客户端（其内部可能已经降级），
     * 若异常仍向外抛出，则本轮临时改用 Mock 并在界面提示。
     */
    private LlmReply callLlmSafely(LlmRequest request) {
        try {
            LlmReply reply = llmClient.complete(request);
            if (reply == null || reply.content() == null) {
                throw new LlmException(LlmException.Kind.BAD_RESPONSE, "返回为空",
                        "LLM 没有返回有效内容。请重试；若持续出现，可切换到 Mock 离线模式。");
            }
            return reply;
        } catch (LlmException e) {
            try {
                LlmReply mock = emergencyMock.complete(request);
                String notice = "LLM 调用失败（" + e.getBriefReason() + "）。已临时改用 Mock 离线模式完成本次发言，"
                        + "会议可继续；请检查网络、API Key 或账户额度，下一轮会重新尝试在线服务。";
                return new LlmReply(mock.content(), mock.engine(), true, notice);
            } catch (LlmException impossible) {
                return new LlmReply("我需要更多信息才能继续判断，请补充背景和预期结果。", "兜底回复", true, null);
            }
        }
    }

    private static void emitNotice(String notice, List<String> notices, Set<String> emitted, TurnListener events) {
        if (notice == null || notice.isBlank() || !emitted.add(notice)) {
            return;
        }
        notices.add(notice);
        events.onNotice(notice);
    }

    private void persistDraft(Meeting meeting, TurnListener events, List<String> notices) {
        try {
            meetingRepository.saveDraft(meeting);
        } catch (StorageException e) {
            String notice = "会议草稿保存失败：" + e.getMessage() + " 当前会议仍可继续，请尽快修复目录写权限，否则结束后无法保存纪要。";
            if (notices.stream().noneMatch(n -> n.startsWith("会议草稿保存失败"))) {
                notices.add(notice);
                events.onNotice(notice);
            }
        }
    }

    public Meeting finishMeeting(Meeting meeting) throws ValidationException, StorageException {
        if (meeting == null) {
            throw new ValidationException("当前没有可结束的会议。请先新建会议并完成讨论。");
        }
        if (meeting.isFinished()) {
            throw new ValidationException("本次会议已经结束并生成纪要，可在“历史会议”中查看。");
        }
        if (meeting.getCurrentRound() < 1) {
            throw new ValidationException("会议还没有任何发言，无法生成纪要。请先完成至少一轮讨论，再结束会议。");
        }
        MeetingStatus oldStatus = meeting.getStatus();
        String oldEndedAt = meeting.getEndedAt();
        MeetingSummary oldSummary = meeting.getSummary();
        meeting.setEndedAt(TimeUtil.nowText());
        meeting.setStatus(MeetingStatus.FINISHED);
        meeting.setSummary(summaryService.generate(meeting));
        try {
            meetingRepository.saveFinal(meeting);
        } catch (StorageException e) {
            meeting.setStatus(oldStatus);
            meeting.setEndedAt(oldEndedAt);
            meeting.setSummary(oldSummary);
            throw e;
        }
        return meeting;
    }

    public RoleService roleService() {
        return roleService;
    }

    public MeetingRepository repository() {
        return meetingRepository;
    }
}
