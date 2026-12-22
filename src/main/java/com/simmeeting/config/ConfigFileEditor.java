package com.simmeeting.config;

import com.simmeeting.exception.StorageException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 只更新 config.properties 中指定的键，保留其余注释与配置；配置文件不存在时从示例文件创建。
 * 写入采用同目录临时文件 + 原子替换，错误信息不回显配置值。
 */
public final class ConfigFileEditor {
    private ConfigFileEditor() {
    }

    public static void update(Path configFile, Path exampleFile, Map<String, String> updates) throws StorageException {
        if (configFile == null || updates == null || updates.isEmpty()) {
            return;
        }
        Path target = configFile.toAbsolutePath().normalize();
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String original = "";
            boolean existed = Files.isRegularFile(target);
            if (existed) {
                original = Files.readString(target, StandardCharsets.UTF_8);
            } else if (exampleFile != null && Files.isRegularFile(exampleFile)) {
                original = Files.readString(exampleFile, StandardCharsets.UTF_8);
            }
            String separator = original.contains("\r\n") ? "\r\n" : "\n";
            List<String> lines = new ArrayList<>();
            if (!original.isEmpty()) {
                String[] raw = original.split("\\R", -1);
                int limit = raw.length;
                if (limit > 0 && raw[limit - 1].isEmpty()) {
                    limit--;
                }
                for (int i = 0; i < limit; i++) {
                    lines.add(raw[i]);
                }
            } else {
                lines.add("# SimMeeting 本地配置（由程序创建；不要提交到 git，也不要分享给他人）");
            }

            Set<String> updated = new LinkedHashSet<>();
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                if (updates.containsKey(key)) {
                    lines.set(i, key + "=" + sanitize(updates.get(key)));
                    updated.add(key);
                }
            }
            for (Map.Entry<String, String> entry : updates.entrySet()) {
                if (!updated.contains(entry.getKey())) {
                    lines.add(entry.getKey() + "=" + sanitize(entry.getValue()));
                }
            }

            StringBuilder content = new StringBuilder();
            for (String line : lines) {
                content.append(line).append(separator);
            }
            Path temp = Files.createTempFile(parent, ".config-", ".tmp");
            try {
                try {
                    Files.setPosixFilePermissions(temp, PosixFilePermissions.fromString("rw-------"));
                } catch (UnsupportedOperationException | IOException ignored) {
                    // Windows 等非 POSIX 文件系统沿用当前用户目录权限
                }
                Files.writeString(temp, content.toString(), StandardCharsets.UTF_8);
                try {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
            try {
                Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // 忽略不支持的平台
            }
        } catch (IOException | SecurityException e) {
            throw new StorageException("保存配置失败：无法写入 " + target
                    + "。请检查项目目录写权限，或手动编辑该文件后点击“重新检测”。", e);
        }
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\r", "").replace("\n", "").trim();
    }
}
