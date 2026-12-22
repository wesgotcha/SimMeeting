package com.simmeeting.repository;

import com.google.gson.JsonParseException;
import com.simmeeting.exception.StorageException;
import com.simmeeting.model.Meeting;
import com.simmeeting.model.MeetingSummary;
import com.simmeeting.model.Message;
import com.simmeeting.model.TodoItem;
import com.simmeeting.util.JsonUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

public class JsonMeetingRepository implements MeetingRepository {
    private static final Logger LOG = Logger.getLogger(JsonMeetingRepository.class.getName());
    private static final DateTimeFormatter ENDED_PARSER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final Path meetingsDir;
    private final Path draftsDir;

    public JsonMeetingRepository(Path meetingsDir) {
        this.meetingsDir = meetingsDir;
        this.draftsDir = meetingsDir.resolve("drafts");
    }

    @Override
    public synchronized void saveDraft(Meeting meeting) throws StorageException {
        try {
            Files.createDirectories(draftsDir);
            Path target = draftsDir.resolve("draft_" + safeId(meeting.getId()) + ".json");
            writeJsonAtomically(target, meeting);
        } catch (IOException e) {
            throw writeError(draftsDir, e);
        }
    }

    @Override
    public synchronized void deleteDraft(String meetingId) {
        try {
            Files.deleteIfExists(draftsDir.resolve("draft_" + safeId(meetingId) + ".json"));
        } catch (IOException e) {
            LOG.log(Level.FINE, "删除会议草稿失败", e);
        }
    }

    @Override
    public synchronized void saveFinal(Meeting meeting) throws StorageException {
        try {
            Files.createDirectories(meetingsDir);
            String base = chooseBaseName(meeting);
            meeting.setSavedFileBase(base);
            writeJsonAtomically(meetingsDir.resolve(base + ".json"), meeting);
            Files.writeString(meetingsDir.resolve(base + ".txt"), renderTextReport(meeting), StandardCharsets.UTF_8);
            deleteDraft(meeting.getId());
        } catch (IOException e) {
            throw writeError(meetingsDir, e);
        }
    }

    private String chooseBaseName(Meeting meeting) throws IOException {
        LocalDateTime ended = parseEndedAt(meeting.getEndedAt());
        String base = "meeting_" + ended.format(FILE_STAMP);
        String candidate = base;
        int suffix = 2;
        while (Files.exists(meetingsDir.resolve(candidate + ".json"))
                || Files.exists(meetingsDir.resolve(candidate + ".txt"))) {
            candidate = base + "_" + suffix;
            suffix++;
        }
        return candidate;
    }

    private static LocalDateTime parseEndedAt(String endedAt) {
        if (endedAt != null) {
            try {
                return LocalDateTime.parse(endedAt, ENDED_PARSER);
            } catch (DateTimeParseException ignored) {
                // 使用当前时间兜底
            }
        }
        return LocalDateTime.now();
    }

    @Override
    public synchronized List<Meeting> findAll() throws StorageException {
        if (!Files.isDirectory(meetingsDir)) {
            return new ArrayList<>();
        }
        List<Meeting> result = new ArrayList<>();
        try (Stream<Path> files = Files.list(meetingsDir)) {
            for (Path path : files.filter(p -> p.getFileName().toString().startsWith("meeting_")
                    && p.getFileName().toString().endsWith(".json")).toList()) {
                try {
                    Meeting meeting = readMeeting(path);
                    if (meeting != null) {
                        result.add(meeting);
                    }
                } catch (IOException | JsonParseException e) {
                    LOG.log(Level.WARNING, "跳过无法解析的会议记录文件：" + path.getFileName(), e);
                }
            }
        } catch (IOException e) {
            throw new StorageException("无法读取会议记录目录：" + meetingsDir
                    + "。请检查目录读取权限后重试。", e);
        }
        result.sort(Comparator.comparing((Meeting m) -> m.getStartedAt() == null ? "" : m.getStartedAt()).reversed());
        return result;
    }

    @Override
    public synchronized Optional<Meeting> findById(String id) throws StorageException {
        if (id == null) {
            return Optional.empty();
        }
        return findAll().stream().filter(m -> id.equals(m.getId())).findFirst();
    }

    @Override
    public Path jsonPathOf(Meeting meeting) {
        return meeting.getSavedFileBase() == null ? null : meetingsDir.resolve(meeting.getSavedFileBase() + ".json");
    }

    @Override
    public Path textPathOf(Meeting meeting) {
        return meeting.getSavedFileBase() == null ? null : meetingsDir.resolve(meeting.getSavedFileBase() + ".txt");
    }

    private Meeting readMeeting(Path path) throws IOException {
        String json = Files.readString(path, StandardCharsets.UTF_8);
        if (json.isBlank()) {
            return null;
        }
        return JsonUtil.GSON.fromJson(json, Meeting.class);
    }

    private void writeJsonAtomically(Path target, Meeting meeting) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, JsonUtil.GSON.toJson(meeting), StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static StorageException writeError(Path dir, IOException e) {
        return new StorageException("无法写入会议记录目录：" + dir
                + "。请检查文件夹写权限（不要放在只读目录或受保护的系统目录），或关闭占用文件的程序后重试。", e);
    }

    private static String safeId(String id) {
        return id == null ? "unknown" : id.replaceAll("[^A-Za-z0-9_-]", "_");
    }

    static String renderTextReport(Meeting meeting) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("SimMeeting 会议记录\n");
        sb.append("====================\n");
        sb.append("记录编号：").append(meeting.getSavedFileBase()).append('\n');
        sb.append("会议类型：").append(meeting.getTemplate() == null ? "" : meeting.getTemplate().getDisplayName()).append('\n');
        sb.append("会议议题：").append(safe(meeting.getTopic())).append('\n');
        sb.append("会议状态：").append(meeting.isFinished() ? "已结束" : "进行中").append('\n');
        sb.append("开始时间：").append(safe(meeting.getStartedAt())).append('\n');
        sb.append("结束时间：").append(safe(meeting.getEndedAt())).append('\n');
        sb.append("用户账号：").append(safe(meeting.getUsername())).append('\n');
        sb.append("完成轮数：").append(meeting.getCurrentRound()).append(" / ").append(meeting.getTargetRounds()).append('\n');

        MeetingSummary summary = meeting.getSummary();
        sb.append("\n参与角色\n--------\n");
        if (summary != null && summary.getParticipants() != null && !summary.getParticipants().isEmpty()) {
            for (String participant : summary.getParticipants()) {
                sb.append("- ").append(participant).append('\n');
            }
        } else {
            sb.append("- 用户当前角色：").append(safe(meeting.getUserRoleId())).append('\n');
        }
        if (!meeting.getRoleSwitchNotes().isEmpty()) {
            sb.append("角色切换记录：\n");
            for (String note : meeting.getRoleSwitchNotes()) {
                sb.append("  * ").append(note).append('\n');
            }
        }

        sb.append("\n完整对话\n--------\n");
        for (Message message : meeting.getMessages()) {
            if (message.isSystem()) {
                sb.append('[').append(safe(message.getTimestamp())).append("] ")
                        .append("【系统】").append(safe(message.getContent())).append('\n');
            } else {
                sb.append('[').append(safe(message.getTimestamp())).append("] ")
                        .append(safe(message.getSpeakerName())).append("（").append(safe(message.getSpeakerTitle())).append("）")
                        .append('[').append(message.getType() == null ? "TEXT" : message.getType().name()).append("]：")
                        .append(safe(message.getContent())).append('\n');
            }
        }

        if (summary != null) {
            appendList(sb, "\n讨论要点\n--------\n", summary.getKeyPoints());
            appendList(sb, "\n主要分歧\n--------\n", summary.getDisagreements());
            appendList(sb, "\n会议结论\n--------\n", summary.getConclusions());
            sb.append("\n待办事项\n--------\n");
            for (TodoItem todo : summary.getTodos()) {
                sb.append("- [ ] ").append(safe(todo.getTask()))
                        .append("（负责人：").append(safe(todo.getOwnerName()))
                        .append("；截止：").append(safe(todo.getDue())).append("）\n");
            }
        }
        return sb.toString();
    }

    private static void appendList(StringBuilder sb, String title, List<String> items) {
        sb.append(title);
        if (items == null || items.isEmpty()) {
            sb.append("- 无\n");
            return;
        }
        int index = 1;
        for (String item : items) {
            sb.append(index++).append(". ").append(safe(item)).append('\n');
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
