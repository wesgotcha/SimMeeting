package com.simmeeting.config;

import com.simmeeting.exception.StorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PreflightConfigTest {
    @TempDir
    Path tempDir;

    @Test
    void configEditorUpdatesOnlyTargetKeysAndPreservesComments() throws Exception {
        Path config = tempDir.resolve("config.properties");
        Files.writeString(config,
                "# 顶部注释\n"
                        + "llm.provider=auto\n"
                        + "deepseek.apiKey=old-value\n"
                        + "# 中间注释\n"
                        + "audio.inputDevice=旧麦克风\n"
                        + "deepseek.model=deepseek-chat\n",
                StandardCharsets.UTF_8);
        Map<String, String> updates = new LinkedHashMap<>();
        updates.put("deepseek.apiKey", "  new-key-value  ");
        updates.put("doubao.apiKey", "db-key");
        updates.put("audio.inputDevice", "");
        ConfigFileEditor.update(config, tempDir.resolve("missing-example.properties"), updates);

        String content = Files.readString(config, StandardCharsets.UTF_8);
        assertTrue(content.contains("# 顶部注释"));
        assertTrue(content.contains("# 中间注释"));
        assertTrue(content.contains("llm.provider=auto"));
        assertTrue(content.contains("deepseek.model=deepseek-chat"));
        assertTrue(content.contains("deepseek.apiKey=new-key-value"));
        assertTrue(content.contains("doubao.apiKey=db-key"));
        assertTrue(content.contains("audio.inputDevice=\n"));
        assertFalse(content.contains("old-value"));
        assertFalse(content.contains("旧麦克风"));
        assertFalse(content.contains("\r"), "原文件为 LF 时应保持 LF");

        AppConfig loaded = AppConfig.load(config);
        assertEquals("new-key-value", loaded.deepseekApiKey());
        assertEquals("db-key", loaded.doubaoApiKey());
        assertEquals("", loaded.audioInputDevice());
    }

    @Test
    void configEditorCreatesFileFromExampleWhenMissing() throws Exception {
        Path example = tempDir.resolve("config.example.properties");
        Files.writeString(example,
                "# 示例注释\n"
                        + "llm.provider=auto\n"
                        + "deepseek.apiKey=\n"
                        + "audio.inputDevice=\n",
                StandardCharsets.UTF_8);
        Path config = tempDir.resolve("nested").resolve("config.properties");
        ConfigFileEditor.update(config, example, Map.of("audio.inputDevice", "USB Mic"));
        assertTrue(Files.isRegularFile(config));
        String content = Files.readString(config, StandardCharsets.UTF_8);
        assertTrue(content.contains("# 示例注释"));
        assertTrue(content.contains("llm.provider=auto"));
        assertTrue(content.contains("audio.inputDevice=USB Mic"));
    }

    @Test
    void configEditorSanitizesLineBreaksInValues() throws Exception {
        Path config = tempDir.resolve("config.properties");
        ConfigFileEditor.update(config, null, Map.of("deepseek.apiKey", "  abc\r\ndef  "));
        String content = Files.readString(config, StandardCharsets.UTF_8);
        assertTrue(content.contains("deepseek.apiKey=abcdef"));
        assertFalse(content.lines().anyMatch(line -> line.equals("def")));
        assertEquals(2, content.lines().count(), "值中的换行不应额外产生配置行");
    }

    @Test
    void configEditorErrorsNeverEchoSecretValues() throws Exception {
        Path blocker = tempDir.resolve("blocker");
        Files.writeString(blocker, "not a directory", StandardCharsets.UTF_8);
        Path config = blocker.resolve("config.properties");
        String secret = "SUPER-SECRET-KEY-123";
        StorageException error = assertThrows(StorageException.class,
                () -> ConfigFileEditor.update(config, null, Map.of("deepseek.apiKey", secret)));
        assertFalse(error.getMessage().contains(secret));
        assertFalse(error.getDisplayMessage().contains(secret));
        assertTrue(error.getDisplayMessage().contains("config.properties"));
    }

    @Test
    void configExposesAudioDeviceAndKeySourcesWithoutKeys() throws Exception {
        AppConfig defaults = AppConfig.defaults();
        assertEquals("", defaults.audioInputDevice());
        assertEquals("", defaults.deepseekKeySource());
        assertEquals("", defaults.doubaoKeySource());
        assertEquals("", defaults.doubaoLegacySource());

        Path config = tempDir.resolve("config.properties");
        Files.writeString(config,
                "deepseek.apiKey=sk-test\n"
                        + "doubao.apiKey=db-test\n"
                        + "audio.inputDevice=My USB Mic\n",
                StandardCharsets.UTF_8);
        AppConfig loaded = AppConfig.load(config);
        assertTrue(loaded.isConfigFileFound());
        assertEquals("My USB Mic", loaded.audioInputDevice());
        assertTrue(loaded.hasDeepSeekKey());
        assertTrue(loaded.hasDoubaoRealtimeAuth());
        assertEquals("配置文件", loaded.deepseekKeySource());
        assertEquals("配置文件", loaded.doubaoKeySource());
        assertEquals("", loaded.doubaoLegacySource());

        AppConfig missing = AppConfig.load(tempDir.resolve("nope.properties"));
        assertFalse(missing.isConfigFileFound());
        assertEquals("", missing.audioInputDevice());
    }
}
