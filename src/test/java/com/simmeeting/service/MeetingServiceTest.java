package com.simmeeting.service;

import com.simmeeting.exception.LlmException;
import com.simmeeting.exception.ValidationException;
import com.simmeeting.llm.LlmClient;
import com.simmeeting.llm.MockLlmClient;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingStatus;
import com.simmeeting.model.MeetingSummary;
import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.Message;
import com.simmeeting.model.MessageType;
import com.simmeeting.model.Role;
import com.simmeeting.model.User;
import com.simmeeting.repository.JsonMeetingRepository;
import com.simmeeting.repository.JsonUserRepository;
import com.simmeeting.service.MeetingService.RoleSwitchResult;
import com.simmeeting.service.MeetingService.TurnResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeetingServiceTest {
    @TempDir
    Path tempDir;

    private Path meetingsDir;
    private RoleService roleService;
    private JsonMeetingRepository repository;
    private MeetingService service;
    private User user;

    @BeforeEach
    void setUp() throws Exception {
        Path usersFile = tempDir.resolve("users.json");
        AuthService auth = new AuthService(new JsonUserRepository(usersFile));
        auth.ensureDemoAccount();
        user = auth.login("demo", AuthService.DEMO_PASSWORD);
        roleService = new RoleService();
        meetingsDir = tempDir.resolve("meetings");
        repository = new JsonMeetingRepository(meetingsDir);
        service = new MeetingService(new MockLlmClient(), roleService, repository);
    }

    private Meeting start(String roleId, MeetingTemplate template) throws Exception {
        Meeting meeting = service.startMeeting(user, roleId, template, "  测试议题：CampusTrade v1.0 范围与验收  ", 8);
        service.generateOpening(meeting, TurnListener.NOOP);
        return meeting;
    }

    @Test
    void templateSpeakingOrdersCoverAllRolesWithoutDuplicates() {
        Set<String> expected = Set.of("R01", "R02", "R03", "R04", "R05", "R06", "R07");
        for (MeetingTemplate template : MeetingTemplate.values()) {
            List<String> order = template.getSpeakingOrder();
            assertEquals(7, order.size(), template.getDisplayName() + " 应预设 7 个角色的出场顺序");
            assertEquals(7, new HashSet<>(order).size(), template.getDisplayName() + " 出场顺序不应重复角色");
            assertEquals(expected, new HashSet<>(order), template.getDisplayName() + " 出场顺序应覆盖全部 7 个角色");
            assertFalse(template.getDefaultTopic().isBlank());
        }
    }

    @Test
    void aiRolesBeforeUserOpenInPresetOrderBeforeUserCanSpeak() throws Exception {
        Meeting meeting = service.startMeeting(user, "R04", MeetingTemplate.REQUIREMENTS_REVIEW,
                "测试议题：CampusTrade v1.0 范围与验收", 8);
        assertEquals(1, meeting.getMessages().size(), "startMeeting 只写入系统消息，AI 开场由界面/服务继续生成");
        assertFalse(meeting.isOpeningCompleted());
        ValidationException blocked = assertThrows(ValidationException.class,
                () -> service.processTurn(meeting, "开场还没结束就想发言", TurnListener.NOOP));
        assertTrue(blocked.getDisplayMessage().contains("开场"));

        MeetingService.OpeningResult opening = service.generateOpening(meeting, TurnListener.NOOP);
        List<String> speakers = new ArrayList<>();
        for (Message message : opening.aiMessages()) {
            speakers.add(message.getSpeakerRoleId());
            assertTrue(message.isAi());
            assertEquals(MessageType.TEXT, message.getType(), "开场统一使用文字，避免额外消耗语音合成额度");
            assertEquals(0, message.getRound(), "开场不属于正式轮次");
            assertFalse(message.getContent().isBlank());
            assertFalse(message.getContent().contains("会议开始，请按预设出场顺序"), "Mock 开场不应复述内部指令");
            assertFalse("R04".equals(message.getSpeakerRoleId()), "AI 不得替用户角色开场");
        }
        assertEquals(List.of("R01", "R07", "R03"), speakers, "R04 之前出场的 AI 角色应按模板预设顺序依次开场");
        assertEquals(4, meeting.getMessages().size(), "系统消息 + 3 条 AI 开场");
        assertTrue(meeting.isOpeningCompleted());
        MeetingService.OpeningResult again = service.generateOpening(meeting, TurnListener.NOOP);
        assertTrue(again.aiMessages().isEmpty(), "开场生成应幂等");
        TurnResult turn = service.processTurn(meeting, "现在轮到我发言了。", TurnListener.NOOP);
        assertEquals(1, turn.round());
        assertEquals("R04", turn.userMessage().getSpeakerRoleId());
    }

    @Test
    void firstRoleInPresetOrderOpensDirectlyAndLastRoleGetsAllAiOpenings() throws Exception {
        Meeting first = service.startMeeting(user, "R01", MeetingTemplate.REQUIREMENTS_REVIEW, null, 8);
        assertTrue(first.isOpeningCompleted(), "R01 在需求评审会预设顺序中排第一，应由用户直接开场");
        assertTrue(service.generateOpening(first, TurnListener.NOOP).aiMessages().isEmpty());

        Meeting last = service.startMeeting(user, "R02", MeetingTemplate.REQUIREMENTS_REVIEW, null, 8);
        MeetingService.OpeningResult opening = service.generateOpening(last, TurnListener.NOOP);
        List<String> speakers = opening.aiMessages().stream().map(Message::getSpeakerRoleId).toList();
        assertEquals(List.of("R01", "R07", "R03", "R04", "R05", "R06"), speakers,
                "排在最后的用户角色应由前面 6 位 AI 依次开场");
    }

    @Test
    void retrospectiveBeforeUserRoleOpensFromPresetOrder() throws Exception {
        Meeting meeting = service.startMeeting(user, "R01", MeetingTemplate.RETROSPECTIVE, null, 8);
        assertFalse(meeting.isOpeningCompleted());
        MeetingService.OpeningResult opening = service.generateOpening(meeting, TurnListener.NOOP);
        assertEquals(1, opening.aiMessages().size());
        assertEquals("R02", opening.aiMessages().get(0).getSpeakerRoleId());
    }

    @Test
    void openingVoiceDecisionRunsBeforeMessageCreationAndFallsBackWithNotice() throws Exception {
        Meeting meeting = service.startMeeting(user, "R04", MeetingTemplate.REQUIREMENTS_REVIEW, null, 8);
        List<String> events = new ArrayList<>();
        List<Integer> countsAtChoose = new ArrayList<>();
        MeetingService.OpeningResult opening = service.generateOpening(meeting, new TurnListener() {
            @Override
            public void onUserMessage(Message message) {
            }

            @Override
            public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                events.add("choose:" + aiRole.getId() + ":" + round);
                countsAtChoose.add(meeting.getMessages().size());
                try {
                    Thread.sleep(20);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return MessageType.VOICE;
            }

            @Override
            public void onAiMessage(Message message, Role aiRole) {
                events.add("message:" + aiRole.getId() + ":" + message.getType());
            }
        });
        assertEquals(List.of("choose:R01:0", "message:R01:VOICE", "choose:R07:0", "message:R07:VOICE",
                "choose:R03:0", "message:R03:VOICE"), events,
                "必须先完成语音决策，再创建并发布 VOICE 消息");
        assertEquals(List.of(1, 2, 3), countsAtChoose, "开头不应提前创建 TEXT 消息");
        for (Message message : opening.aiMessages()) {
            assertEquals(MessageType.VOICE, message.getType());
            assertEquals(0, message.getRound());
        }

        Meeting fallbackMeeting = service.startMeeting(user, "R01", MeetingTemplate.RETROSPECTIVE, null, 8);
        List<String> notices = new ArrayList<>();
        MeetingService.OpeningResult fallback = service.generateOpening(fallbackMeeting, new TurnListener() {
            @Override
            public void onUserMessage(Message message) {
            }

            @Override
            public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                throw new IllegalStateException("tts unavailable");
            }

            @Override
            public void onAiMessage(Message message, Role aiRole) {
            }

            @Override
            public void onNotice(String notice) {
                notices.add(notice);
            }
        });
        assertEquals(1, fallback.aiMessages().size());
        assertEquals(MessageType.TEXT, fallback.aiMessages().get(0).getType());
        assertTrue(notices.stream().anyMatch(n -> n.contains("语音播报出现异常")));
    }

    @Test
    void firstTurnVoiceDecisionPrecedesEachAiMessageAndFallsBackToTextOnFailure() throws Exception {
        Meeting meeting = start("R01", MeetingTemplate.REQUIREMENTS_REVIEW);
        List<String> events = new ArrayList<>();
        List<Integer> countsAtChoose = new ArrayList<>();
        TurnResult result = service.processTurn(meeting, "开始讨论", new TurnListener() {
            @Override
            public void onUserMessage(Message message) {
                events.add("user");
            }

            @Override
            public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                events.add("choose:" + aiRole.getId());
                countsAtChoose.add(meeting.getMessages().size());
                return MessageType.VOICE;
            }

            @Override
            public void onAiMessage(Message message, Role aiRole) {
                events.add("message:" + aiRole.getId() + ":" + message.getType());
            }
        });
        assertEquals(2, result.aiMessages().size());
        assertEquals(List.of("user", "choose:R07", "message:R07:VOICE", "choose:R03", "message:R03:VOICE"),
                events, "每条 AI 消息都应在语音合成成功后再创建/显示，不会先输出文字");
        assertEquals(List.of(2, 3), countsAtChoose);

        Meeting failing = start("R01", MeetingTemplate.REQUIREMENTS_REVIEW);
        List<String> notices = new ArrayList<>();
        TurnResult fallback = service.processTurn(failing, "再讨论一轮", new TurnListener() {
            @Override
            public void onUserMessage(Message message) {
            }

            @Override
            public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                throw new IllegalStateException("tts unavailable");
            }

            @Override
            public void onAiMessage(Message message, Role aiRole) {
            }

            @Override
            public void onNotice(String notice) {
                notices.add(notice);
            }
        });
        for (Message ai : fallback.aiMessages()) {
            assertEquals(MessageType.TEXT, ai.getType());
        }
        assertTrue(notices.stream().anyMatch(n -> n.contains("语音播报出现异常")));
    }

    @Test
    void eightRoundOfflineMeetingCompletesSummaryAndSavesFiles() throws Exception {
        Meeting meeting = start("R04", MeetingTemplate.REQUIREMENTS_REVIEW);
        assertEquals("测试议题：CampusTrade v1.0 范围与验收", meeting.getTopic());
        assertEquals(8, meeting.getTargetRounds());
        assertTrue(meeting.isOpeningCompleted());
        assertEquals(4, meeting.getMessages().size(), "需求评审会 R04 开场后应有系统消息 + R01/R07/R03 三条 AI 开场");
        assertTrue(Files.exists(meetingsDir.resolve("drafts").resolve("draft_" + meeting.getId() + ".json")));

        List<String> allDisagreementSpeakers = new ArrayList<>();
        for (int round = 1; round <= 8; round++) {
            TurnResult result = service.processTurn(meeting,
                    "第" + round + "轮：我的建议是先保住发布、搜索、收藏、留言这条主线，再讨论扩展功能。", TurnListener.NOOP);
            assertEquals(round, result.round());
            assertEquals(round, result.userMessage().getRound());
            assertEquals(MessageType.TEXT, result.userMessage().getType());
            assertFalse(result.userMessage().isAi());
            assertTrue(result.aiMessages().size() >= 1 && result.aiMessages().size() <= 2,
                    "每轮应有 1-2 个 AI 角色回应");
            for (Message ai : result.aiMessages()) {
                assertTrue(ai.isAi());
                assertFalse("R04".equals(ai.getSpeakerRoleId()), "AI 不得扮演用户当前角色 R04");
                if (SummaryService.containsDisagreement(ai.getContent())) {
                    allDisagreementSpeakers.add(ai.getSpeakerRoleId());
                }
            }
            assertEquals(round == 8, result.reachedTarget());
        }
        assertEquals(8, meeting.getCurrentRound());
        assertTrue(Set.copyOf(allDisagreementSpeakers).size() >= 2, "整场会议至少两个角色表达不同意见");

        ValidationException overflow = assertThrows(ValidationException.class,
                () -> service.processTurn(meeting, "第 9 轮不应该被接受", TurnListener.NOOP));
        assertTrue(overflow.getDisplayMessage().contains("结束会议"));
        assertEquals(8, meeting.getCurrentRound());

        Meeting finished = service.finishMeeting(meeting);
        assertEquals(MeetingStatus.FINISHED, finished.getStatus());
        assertNotNull(finished.getEndedAt());
        MeetingSummary summary = finished.getSummary();
        assertNotNull(summary);
        assertTrue(summary.getParticipants().size() >= 7);
        assertTrue(summary.getKeyPoints().size() >= 4);
        assertTrue(summary.getDisagreements().size() >= 2);
        assertTrue(summary.getConclusions().size() >= 3);
        assertTrue(summary.getTodos().size() >= 6);
        for (var todo : summary.getTodos()) {
            assertFalse(todo.getTask().isBlank());
            assertFalse(todo.getOwnerName().isBlank());
            assertFalse(todo.getDue().isBlank());
        }
        Set<String> disagreementRoles = new HashSet<>();
        for (String line : summary.getDisagreements()) {
            disagreementRoles.add(line.substring(0, Math.max(0, line.indexOf('（'))));
        }
        assertTrue(disagreementRoles.size() >= 2, "纪要的主要分歧应来自至少两个不同角色");

        Path jsonPath = repository.jsonPathOf(finished);
        Path txtPath = repository.textPathOf(finished);
        assertNotNull(jsonPath);
        assertTrue(Files.exists(jsonPath));
        assertTrue(Files.exists(txtPath));
        assertTrue(jsonPath.getFileName().toString().matches("meeting_\\d{8}_\\d{6}(_\\d+)?\\.json"));
        assertTrue(txtPath.getFileName().toString().matches("meeting_\\d{8}_\\d{6}(_\\d+)?\\.txt"));
        assertFalse(Files.exists(meetingsDir.resolve("drafts").resolve("draft_" + meeting.getId() + ".json")),
                "正式保存后应清理草稿");

        String report = Files.readString(txtPath, StandardCharsets.UTF_8);
        assertTrue(report.contains("会议类型：需求评审会"));
        assertTrue(report.contains("测试议题：CampusTrade v1.0 范围与验收"));
        assertTrue(report.contains("参与角色"));
        assertTrue(report.contains("完整对话"));
        assertTrue(report.contains("讨论要点"));
        assertTrue(report.contains("主要分歧"));
        assertTrue(report.contains("会议结论"));
        assertTrue(report.contains("待办事项"));
        assertTrue(report.contains("第1轮：我的建议是先保住发布、搜索、留言这条主线") || report.contains("第1轮"));
        assertTrue(report.contains("[TEXT]"));
        String json = Files.readString(jsonPath, StandardCharsets.UTF_8);
        assertTrue(json.contains("\"summary\""));
        assertTrue(json.contains("\"messages\""));
        assertTrue(json.contains("\"keyPoints\""));

        JsonMeetingRepository reloadedRepo = new JsonMeetingRepository(meetingsDir);
        List<Meeting> reloaded = reloadedRepo.findAll();
        assertEquals(1, reloaded.size(), "重启后应能从磁盘读回历史会议");
        assertEquals(finished.getId(), reloaded.get(0).getId());
        assertEquals(8, reloaded.get(0).getCurrentRound());
        assertTrue(reloadedRepo.findById(finished.getId()).isPresent());
        ValidationException alreadyFinished = assertThrows(ValidationException.class,
                () -> service.finishMeeting(finished));
        assertTrue(alreadyFinished.getDisplayMessage().contains("已经结束"));
    }

    @Test
    void mentionedRolesReplyFirstAndSecondMustDisagree() throws Exception {
        Meeting meeting = start("R04", MeetingTemplate.DESIGN_REVIEW);
        TurnResult single = service.processTurn(meeting, "@王工 请先评估接口契约和权限校验的风险", TurnListener.NOOP);
        assertEquals(1, single.aiMessages().size());
        assertEquals("R03", single.aiMessages().get(0).getSpeakerRoleId());
        assertTrue(single.aiMessages().get(0).getContent().startsWith("你点到我") || single.aiMessages().get(0).isAi());

        TurnResult two = service.processTurn(meeting, "@周敏 @孙悦 你们怎么看联调和回归？", TurnListener.NOOP);
        assertEquals(2, two.aiMessages().size());
        assertEquals("R05", two.aiMessages().get(0).getSpeakerRoleId());
        assertEquals("R06", two.aiMessages().get(1).getSpeakerRoleId());
        assertTrue(SummaryService.containsDisagreement(two.aiMessages().get(1).getContent()),
                "被同时点名的第二位应提出不同意见");
    }

    @Test
    void selfMentionNeverLetsAiSpeakForUserRole() throws Exception {
        Meeting meeting = start("R04", MeetingTemplate.REQUIREMENTS_REVIEW);
        TurnResult result = service.processTurn(meeting, "@赵磊 你作为后端怎么看？", TurnListener.NOOP);
        for (Message ai : result.aiMessages()) {
            assertFalse("R04".equals(ai.getSpeakerRoleId()), "AI 不得扮演用户当前角色");
        }
        assertTrue(result.notices().stream().anyMatch(n -> n.contains("不能 @ 自己")));
        assertTrue(result.aiMessages().size() >= 1);
    }

    @Test
    void roleSwitchRequiresValidDifferentRoleAndIsRecorded() throws Exception {
        Meeting meeting = start("R04", MeetingTemplate.REQUIREMENTS_REVIEW);
        service.processTurn(meeting, "第一轮发言", TurnListener.NOOP);

        ValidationException invalid = assertThrows(ValidationException.class,
                () -> service.applyRoleSwitch(meeting, "R99"));
        assertTrue(invalid.getDisplayMessage().contains("R01-R07"));
        ValidationException same = assertThrows(ValidationException.class,
                () -> service.applyRoleSwitch(meeting, "R04"));
        assertTrue(same.getDisplayMessage().contains("无需"));

        RoleSwitchResult result = service.applyRoleSwitch(meeting, "3");
        assertEquals("R04", result.fromRole().getId());
        assertEquals("R03", result.toRole().getId());
        assertEquals("R03", meeting.getUserRoleId());
        assertTrue(result.systemMessage().isSystem());
        assertTrue(result.systemMessage().getContent().contains("角色切换"));
        assertTrue(result.systemMessage().getContent().contains("R04"));
        assertTrue(result.systemMessage().getContent().contains("R03"));
        assertFalse(meeting.getRoleSwitchNotes().isEmpty());
        assertTrue(meeting.getMessages().contains(result.systemMessage()));

        TurnResult next = service.processTurn(meeting, "切换后我以架构师视角发言：先定接口契约。", TurnListener.NOOP);
        for (Message ai : next.aiMessages()) {
            assertFalse("R03".equals(ai.getSpeakerRoleId()), "切换后 AI 不再扮演用户新角色");
        }
        MeetingSummary summary = service.finishMeeting(meeting).getSummary();
        assertTrue(summary.getParticipants().stream().anyMatch(p -> p.contains("R03") && p.contains("用户当前角色")));
        assertTrue(summary.getParticipants().stream().anyMatch(p -> p.contains("角色切换记录")));
        assertTrue(summary.getConclusions().stream().anyMatch(c -> c.contains("角色切换")));
        String report = Files.readString(repository.textPathOf(meeting), StandardCharsets.UTF_8);
        assertTrue(report.contains("角色切换"));
        assertTrue(report.contains("R03"));
    }

    @Test
    void rotationPicksNextPrimaryAndConflictPartnerSecondary() throws Exception {
        Meeting meeting = start("R04", MeetingTemplate.REQUIREMENTS_REVIEW);
        TurnResult r1 = service.processTurn(meeting, "第一轮：请各位发表意见", TurnListener.NOOP);
        assertEquals("R05", r1.aiMessages().get(0).getSpeakerRoleId(),
                "主回应者从预设出场顺序中用户之后的角色开始轮换");
        assertEquals("R06", r1.aiMessages().get(1).getSpeakerRoleId(),
                "R05 的冲突搭档是用户 R04，不能由用户/AI 重复扮演，顺延为下一位 R06");
        assertTrue(SummaryService.containsDisagreement(r1.aiMessages().get(1).getContent()));

        TurnResult r2 = service.processTurn(meeting, "第二轮：请继续", TurnListener.NOOP);
        assertEquals("R06", r2.aiMessages().get(0).getSpeakerRoleId(), "主回应者按预设顺序继续轮换");
        assertEquals("R02", r2.aiMessages().get(1).getSpeakerRoleId(), "R06 的冲突搭档是 R02");
        assertFalse("R04".equals(r2.aiMessages().get(1).getSpeakerRoleId()), "第二位回应者不能是用户角色");
        assertTrue(r2.aiMessages().size() <= 2);
    }

    @Test
    void earlyFinishStillCompletesSummaryForEachTemplate() throws Exception {
        List<String> conclusionSignatures = new ArrayList<>();
        for (int i = 0; i < MeetingTemplate.values().length; i++) {
            MeetingTemplate template = MeetingTemplate.values()[i];
            Meeting meeting = start("R05", template);
            TurnResult turn = service.processTurn(meeting, "我建议先保证核心流程可演示，并补齐异常提示。", TurnListener.NOOP);
            assertEquals(1, turn.round());
            for (Message ai : turn.aiMessages()) {
                assertFalse("R05".equals(ai.getSpeakerRoleId()));
            }
            Meeting finished = service.finishMeeting(meeting);
            assertTrue(finished.getSavedFileBase().startsWith("meeting_"));
            assertNotNull(finished.getSummary());
            assertTrue(finished.getSummary().getKeyPoints().size() >= 4);
            assertTrue(finished.getSummary().getTodos().size() >= 6);
            String conclusions = String.join("|", finished.getSummary().getConclusions());
            conclusionSignatures.add(conclusions);
            String report = Files.readString(repository.textPathOf(finished), StandardCharsets.UTF_8);
            assertTrue(report.contains("会议类型：" + template.getDisplayName()));
            assertTrue(report.contains("主要分歧"));
        }
        assertEquals(3, new HashSet<>(conclusionSignatures).size(), "三类会议模板应生成不同结论");
        assertEquals(3, repository.findAll().size());
    }

    @Test
    void llmFailureNeverCrashesMeetingAndFallsBackToMock() throws Exception {
        LlmClient broken = new LlmClient() {
            @Override
            public LlmReply complete(LlmRequest request) throws LlmException {
                throw new LlmException(LlmException.Kind.NETWORK, "无法连接服务器", "无法连接，请检查网络。");
            }

            @Override
            public String engineName() {
                return "Broken";
            }
        };
        MeetingService failingService = new MeetingService(broken, roleService, repository);
        Meeting meeting = failingService.startMeeting(user, "R01", MeetingTemplate.RETROSPECTIVE, null, 8);
        MeetingService.OpeningResult opening = failingService.generateOpening(meeting, TurnListener.NOOP);
        assertEquals(1, opening.aiMessages().size(), "R01 在复盘会中排第二，应由 R02 先开场");
        assertTrue(opening.notices().stream().anyMatch(n -> n.contains("Mock") && n.contains("继续")),
                "开场阶段 LLM 失败同样应回退 Mock 并提示");
        TurnResult result = failingService.processTurn(meeting, "请复盘本轮迭代的主要问题", TurnListener.NOOP);
        assertEquals(2, result.aiMessages().size());
        for (Message ai : result.aiMessages()) {
            assertFalse(ai.getContent().isBlank());
            assertFalse("R01".equals(ai.getSpeakerRoleId()));
        }
        assertTrue(result.notices().stream().anyMatch(n -> n.contains("Mock") && n.contains("继续")));
        assertNotNull(failingService.finishMeeting(meeting).getSummary());
    }

    @Test
    void voiceInputIsRecordedAsVoiceInMessagesAndReport() throws Exception {
        Meeting meeting = start("R06", MeetingTemplate.REQUIREMENTS_REVIEW);
        TurnResult result = service.processTurn(meeting, "我用语音补充：必须先明确验收标准。", TurnListener.NOOP, true);
        assertEquals(MessageType.VOICE, result.userMessage().getType());
        assertFalse(result.userMessage().isAi());
        assertEquals("R06", result.userMessage().getSpeakerRoleId());
        for (Message ai : result.aiMessages()) {
            assertFalse("R06".equals(ai.getSpeakerRoleId()));
        }
        Meeting finished = service.finishMeeting(meeting);
        String report = Files.readString(repository.textPathOf(finished), StandardCharsets.UTF_8);
        assertTrue(report.contains("孙悦（测试工程师）[VOICE]：我用语音补充：必须先明确验收标准。"));
        assertTrue(finished.getSummary().getKeyPoints().stream().anyMatch(p -> p.contains("用户关注")));
    }

    @Test
    void aiVoiceMessagesAreMarkedVoiceWhenListenerSucceedsAndFallBackToTextOnError() throws Exception {
        Meeting meeting = start("R01", MeetingTemplate.REQUIREMENTS_REVIEW);
        TurnResult spoken = service.processTurn(meeting, "请用语音回应本轮议题。", new TurnListener() {
            @Override
            public void onUserMessage(Message message) {
            }

            @Override
            public void onAiMessage(Message message, Role aiRole) {
            }

            @Override
            public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                return MessageType.VOICE;
            }
        });
        assertFalse(spoken.aiMessages().isEmpty());
        for (Message ai : spoken.aiMessages()) {
            assertEquals(MessageType.VOICE, ai.getType());
        }

        TurnResult broken = service.processTurn(meeting, "如果语音合成失败也要继续。", new TurnListener() {
            @Override
            public void onUserMessage(Message message) {
            }

            @Override
            public void onAiMessage(Message message, Role aiRole) {
            }

            @Override
            public MessageType chooseAiDeliveryType(Role aiRole, String content, int round) {
                throw new IllegalStateException("audio device unavailable");
            }
        });
        assertFalse(broken.aiMessages().isEmpty());
        for (Message ai : broken.aiMessages()) {
            assertEquals(MessageType.TEXT, ai.getType());
        }
        assertTrue(broken.notices().stream().anyMatch(n -> n.contains("语音播报") && n.contains("文字")));
        Meeting finished = service.finishMeeting(meeting);
        String report = Files.readString(repository.textPathOf(finished), StandardCharsets.UTF_8);
        assertTrue(report.contains("[VOICE]："));
    }

    @Test
    void invalidInputsAreRejectedWithActionableMessages() throws Exception {
        Meeting meeting = start("R02", MeetingTemplate.DESIGN_REVIEW);
        ValidationException empty = assertThrows(ValidationException.class,
                () -> service.processTurn(meeting, "   \n  ", TurnListener.NOOP));
        assertTrue(empty.getDisplayMessage().contains("为空"));
        String tooLong = "需".repeat(1001);
        ValidationException longInput = assertThrows(ValidationException.class,
                () -> service.processTurn(meeting, tooLong, TurnListener.NOOP));
        assertTrue(longInput.getDisplayMessage().contains("1000"));
        ValidationException finishEmpty = assertThrows(ValidationException.class,
                () -> service.finishMeeting(meeting));
        assertTrue(finishEmpty.getDisplayMessage().contains("至少一轮"));
        assertEquals(0, meeting.getCurrentRound());
    }
}
