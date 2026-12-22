package com.simmeeting.service;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.MessageType;
import com.simmeeting.model.Role;
import com.simmeeting.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmSwitchTest {
    @TempDir
    Path tempDir;

    @Test
    void meetingServiceCanForceOfflineMockEvenWhenOnlineLlmConfigured() throws Exception {
        Path config = tempDir.resolve("config.properties");
        Files.writeString(config,
                "llm.provider=auto\n"
                        + "deepseek.apiKey=fake-key-for-test\n"
                        + "deepseek.baseUrl=http://127.0.0.1:1\n"
                        + "voice.provider=file\n",
                StandardCharsets.UTF_8);
        AppPaths paths = AppPaths.forHome(tempDir);
        AppServices services = AppBootstrap.create(paths, AppConfig.load(config));
        assertTrue(services.llmOnlineConfigured());

        User user = services.authService().login("demo", "Java@2026");
        Role role = services.roleService().findById("R04").orElseThrow();
        MeetingService offline = services.meetingService(false);
        Meeting meeting = offline.startMeeting(user, role.getId(), MeetingTemplate.REQUIREMENTS_REVIEW,
                "测试议题", 8);
        MeetingService.OpeningResult opening = offline.generateOpening(meeting, TurnListener.NOOP);

        assertEquals(3, opening.aiMessages().size());
        assertTrue(opening.notices().isEmpty(), "关闭 LLM 时不应触发在线降级提示");
        assertTrue(opening.aiMessages().get(0).getContent().contains("我是产品负责人张岚"));
        assertFalse(opening.aiMessages().get(0).isVoice());
        assertTrue(opening.aiMessages().stream().allMatch(m -> m.getType() == MessageType.TEXT));
        services.voiceService().close();
    }
}
