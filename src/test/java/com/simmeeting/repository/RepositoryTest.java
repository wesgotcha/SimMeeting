package com.simmeeting.repository;

import com.simmeeting.exception.StorageException;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingStatus;
import com.simmeeting.model.MeetingSummary;
import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.Message;
import com.simmeeting.model.MessageType;
import com.simmeeting.model.Role;
import com.simmeeting.model.TodoItem;
import com.simmeeting.model.User;
import com.simmeeting.service.RoleCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepositoryTest {
    @TempDir
    Path tempDir;

    private Meeting sampleMeeting() {
        Role userRole = RoleCatalog.roles().get(3);
        Role aiRole = RoleCatalog.roles().get(2);
        Meeting meeting = new Meeting();
        // 通过公开工厂与 setter 构造测试会议，避免依赖 Gson 反序列化私有字段
        try {
            var ctor = Meeting.class.getDeclaredConstructor();
            ctor.setAccessible(true);
        } catch (Exception ignored) {
        }
        Meeting created = Meeting.create(new User("u1", "demo", "h", "s", "2026-12-22 09:00:00"),
                userRole, MeetingTemplate.DESIGN_REVIEW, "设计评审：接口与安全", 8);
        created.addMessage(Message.system("会议开始", 0));
        created.addMessage(Message.user(userRole, "这是用户文字发言", MessageType.TEXT, 1));
        created.addMessage(Message.ai(aiRole, "这是 AI 语音回应", MessageType.VOICE, 1));
        created.setCurrentRound(1);
        created.setEndedAt("2026-12-22 10:20:30");
        created.setStatus(MeetingStatus.FINISHED);
        MeetingSummary summary = new MeetingSummary();
        summary.setParticipants(List.of("R04 赵磊 · 后端开发 — 用户当前角色", "R03 王工 · 架构师 — AI"));
        summary.setKeyPoints(List.of("要点一", "要点二"));
        summary.setDisagreements(List.of("周敏（前端开发）：我有不同意见。"));
        summary.setConclusions(List.of("结论一"));
        summary.setTodos(List.of(new TodoItem("输出接口契约", "R04", "赵磊（后端开发）", "12月25日（3 天内）")));
        created.setSummary(summary);
        return created;
    }

    @Test
    void meetingSaveFinalWritesJsonAndUtf8TextReportThenReloads() throws Exception {
        Path meetingsDir = tempDir.resolve("meetings");
        JsonMeetingRepository repo = new JsonMeetingRepository(meetingsDir);
        Meeting meeting = sampleMeeting();

        repo.saveDraft(meeting);
        assertTrue(Files.exists(meetingsDir.resolve("drafts").resolve("draft_" + meeting.getId() + ".json")));
        assertTrue(repo.findAll().isEmpty(), "未结束的草稿不应出现在历史会议列表");

        repo.saveFinal(meeting);
        assertEquals("meeting_20261222_102030", meeting.getSavedFileBase());
        Path json = repo.jsonPathOf(meeting);
        Path txt = repo.textPathOf(meeting);
        assertTrue(Files.exists(json));
        assertTrue(Files.exists(txt));
        assertFalse(Files.exists(meetingsDir.resolve("drafts").resolve("draft_" + meeting.getId() + ".json")));

        String report = Files.readString(txt, StandardCharsets.UTF_8);
        assertTrue(report.contains("会议类型：设计评审会"));
        assertTrue(report.contains("会议议题：设计评审：接口与安全"));
        assertTrue(report.contains("[TEXT]：这是用户文字发言"));
        assertTrue(report.contains("[VOICE]：这是 AI 语音回应"));
        assertTrue(report.contains("【系统】会议开始"));
        assertTrue(report.contains("讨论要点"));
        assertTrue(report.contains("输出接口契约"));
        assertTrue(report.contains("赵磊（后端开发）"));
        assertTrue(report.contains("12月25日"));

        JsonMeetingRepository reloaded = new JsonMeetingRepository(meetingsDir);
        List<Meeting> all = reloaded.findAll();
        assertEquals(1, all.size());
        Meeting loaded = all.get(0);
        assertEquals(meeting.getId(), loaded.getId());
        assertEquals(MeetingTemplate.DESIGN_REVIEW, loaded.getTemplate());
        assertEquals(3, loaded.getMessages().size());
        assertEquals(MessageType.VOICE, loaded.getMessages().get(2).getType());
        assertNotNull(loaded.getSummary());
        assertEquals("要点一", loaded.getSummary().getKeyPoints().get(0));
        assertEquals("meeting_20261222_102030", loaded.getSavedFileBase());
        assertTrue(reloaded.findById(meeting.getId()).isPresent());
    }

    @Test
    void duplicateEndedSecondGetsUniqueSuffixAndCorruptedFileIsSkipped() throws Exception {
        Path meetingsDir = tempDir.resolve("meetings");
        Files.createDirectories(meetingsDir);
        Files.writeString(meetingsDir.resolve("meeting_20200101_000000.json"), "{ broken json", StandardCharsets.UTF_8);
        JsonMeetingRepository repo = new JsonMeetingRepository(meetingsDir);
        Meeting first = sampleMeeting();
        repo.saveFinal(first);
        Meeting second = sampleMeeting();
        repo.saveFinal(second);
        assertEquals("meeting_20261222_102030", first.getSavedFileBase());
        assertEquals("meeting_20261222_102030_2", second.getSavedFileBase());
        List<Meeting> all = repo.findAll();
        assertEquals(2, all.size(), "损坏的会议 JSON 应被跳过，不应导致整个历史列表崩溃");
    }

    @Test
    void storageErrorsExplainCauseAndAction() throws Exception {
        Path fileAsUsers = tempDir.resolve("users.json");
        Files.createDirectories(fileAsUsers);
        JsonUserRepository brokenUsers = new JsonUserRepository(fileAsUsers);
        StorageException readErr = assertThrows(StorageException.class, brokenUsers::findAll);
        assertTrue(readErr.getDisplayMessage().contains("无法读取用户数据文件"));
        assertTrue(readErr.getDisplayMessage().contains("权限"));

        Path badUsersFile = tempDir.resolve("bad-users.json");
        Files.writeString(badUsersFile, "not-json", StandardCharsets.UTF_8);
        StorageException parseErr = assertThrows(StorageException.class, new JsonUserRepository(badUsersFile)::findAll);
        assertTrue(parseErr.getDisplayMessage().contains("格式损坏"));

        Path fileAsMeetingsDir = tempDir.resolve("meetings-as-file");
        Files.writeString(fileAsMeetingsDir, "i am a file", StandardCharsets.UTF_8);
        JsonMeetingRepository brokenMeetings = new JsonMeetingRepository(fileAsMeetingsDir);
        StorageException writeErr = assertThrows(StorageException.class, () -> brokenMeetings.saveFinal(sampleMeeting()));
        assertTrue(writeErr.getDisplayMessage().contains("无法写入会议记录目录"));
        assertTrue(writeErr.getDisplayMessage().contains("写权限"));
    }

    @Test
    void userRepositoryRoundTripAndCaseInsensitiveLookup() throws Exception {
        Path usersFile = tempDir.resolve("users.json");
        JsonUserRepository repo = new JsonUserRepository(usersFile);
        repo.save(new User("id1", "Alice", "hash1", "salt1", "2026-12-22 09:00:00"));
        assertEquals("id1", repo.findByUsername("alice").orElseThrow().getId());
        repo.save(new User("id2", "ALICE", "hash2", "salt2", "2026-12-22 09:01:00"));
        assertEquals(1, repo.findAll().size(), "用户名唯一性忽略大小写");
        assertEquals("hash2", repo.findByUsername("alice").orElseThrow().getPasswordHash());
        String raw = Files.readString(usersFile, StandardCharsets.UTF_8);
        assertTrue(raw.contains("\"passwordHash\": \"hash2\""));
        assertFalse(raw.contains("hash1"), "同名用户保存时应替换旧记录");
        assertFalse(raw.contains("\"password\":"));
    }
}
