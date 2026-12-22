package com.simmeeting.voice;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.exception.VoiceException;
import com.simmeeting.model.Role;
import com.simmeeting.service.RoleCatalog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceAndConfigTest {
    @TempDir
    Path tempDir;

    @Test
    void fileVoiceReadsTranscriptAndWritesWavOutput() throws Exception {
        Path voiceDir = tempDir.resolve("voice");
        FileVoiceService service = new FileVoiceService(voiceDir, false);
        assertFalse(service.isCloud());
        assertTrue(service.providerName().contains("文件"));
        Path transcript = voiceDir.resolve("mock_transcript.txt");
        assertTrue(Files.exists(transcript));

        String first = service.startInput(null).finish();
        assertEquals(FileVoiceService.DEFAULT_TRANSCRIPT, first);

        Files.writeString(transcript, "# 注释行会被忽略\n@王工 请评估接口风险\n并给出联调建议\n", StandardCharsets.UTF_8);
        String custom = service.startInput(partial -> {
        }).finish();
        assertEquals("@王工 请评估接口风险并给出联调建议", custom);

        Files.writeString(transcript, "# 只有注释\n\n", StandardCharsets.UTF_8);
        VoiceException empty = assertThrows(VoiceException.class, () -> service.startInput(null).finish());
        assertTrue(empty.getDisplayMessage().contains("识别结果为空"));
        assertTrue(empty.getDisplayMessage().contains("文字"));

        Role role = RoleCatalog.roles().get(2);
        service.speak("大家好，我先说明架构约束。", role);
        Path outDir = voiceDir.resolve("out");
        assertTrue(Files.isDirectory(outDir));
        try (Stream<Path> files = Files.list(outDir)) {
            List<Path> wavs = files.filter(p -> p.getFileName().toString().endsWith(".wav")).toList();
            assertEquals(1, wavs.size());
            byte[] wav = Files.readAllBytes(wavs.get(0));
            assertTrue(wav.length > 44);
            assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
            assertEquals("WAVE", new String(wav, 8, 4, StandardCharsets.US_ASCII));
            assertTrue(wavs.get(0).getFileName().toString().contains("R03"));
        }
        service.close();
    }

    @Test
    void pcmHelpersProduceValidHeaderAndLengths() {
        assertEquals(3200, PcmAudio.silence(100).length);
        byte[] tone = PcmAudio.tonePcm(new int[]{440, 660}, 100, 0.2);
        assertTrue(tone.length > 0);
        byte[] wav = PcmAudio.wrapWav(tone, 16000);
        assertEquals(tone.length + 44, wav.length);
        assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
        assertEquals("data", new String(wav, 36, 4, StandardCharsets.US_ASCII));
        int dataSize = (wav[40] & 0xFF) | ((wav[41] & 0xFF) << 8) | ((wav[42] & 0xFF) << 16) | ((wav[43] & 0xFF) << 24);
        assertEquals(tone.length, dataSize);
    }

    @Test
    void saucProtocolBuildsAndParsesFrames() throws Exception {
        String json = "{\"audio\":{\"format\":\"pcm\"},\"request\":{\"model_name\":\"bigmodel\"}}";
        byte[] first = SaucProtocol.buildMessage(SaucProtocol.MSG_FULL_CLIENT_REQUEST,
                SaucProtocol.FLAG_NO_SEQUENCE, true, true, null, json.getBytes(StandardCharsets.UTF_8));
        assertEquals(0x11, first[0] & 0xFF);
        assertEquals(0x10, first[1] & 0xFF);
        assertEquals(0x11, first[2] & 0xFF);
        SaucProtocol.ParsedFrame parsedFirst = SaucProtocol.parse(first);
        assertEquals(SaucProtocol.MSG_FULL_CLIENT_REQUEST, parsedFirst.messageType());
        assertEquals(json, parsedFirst.json());
        assertFalse(parsedFirst.isLast());

        byte[] lastAudio = SaucProtocol.buildMessage(SaucProtocol.MSG_AUDIO_ONLY_REQUEST,
                SaucProtocol.FLAG_LAST_NO_SEQUENCE, false, true, null, PcmAudio.silence(400));
        SaucProtocol.ParsedFrame parsedLast = SaucProtocol.parse(lastAudio);
        assertEquals(SaucProtocol.MSG_AUDIO_ONLY_REQUEST, parsedLast.messageType());
        assertTrue(parsedLast.isLast());
        assertTrue(parsedLast.json() == null);

        byte[] seqAudio = SaucProtocol.buildMessage(SaucProtocol.MSG_AUDIO_ONLY_REQUEST,
                SaucProtocol.FLAG_POSITIVE_SEQUENCE, false, false, 7, new byte[]{1, 2, 3});
        SaucProtocol.ParsedFrame parsedSeq = SaucProtocol.parse(seqAudio);
        assertEquals(7, parsedSeq.sequence());
        assertFalse(parsedSeq.isLast());

        byte[] negSeq = SaucProtocol.buildMessage(SaucProtocol.MSG_AUDIO_ONLY_REQUEST,
                SaucProtocol.FLAG_NEGATIVE_SEQUENCE, false, false, 9, new byte[]{4});
        assertEquals(-9, SaucProtocol.parse(negSeq).sequence());
        assertTrue(SaucProtocol.parse(negSeq).isLast());

        String serverJson = "{\"result\":{\"text\":\"你好，世界\"},\"is_last_package\":true}";
        byte[] serverFrame = SaucProtocol.buildMessage(SaucProtocol.MSG_FULL_SERVER_RESPONSE,
                SaucProtocol.FLAG_POSITIVE_SEQUENCE, true, true, 2, serverJson.getBytes(StandardCharsets.UTF_8));
        SaucProtocol.ParsedFrame server = SaucProtocol.parse(serverFrame);
        assertEquals(SaucProtocol.MSG_FULL_SERVER_RESPONSE, server.messageType());
        assertEquals(2, server.sequence());
        assertTrue(server.json().contains("你好，世界"));
        assertTrue(server.json().contains("\"is_last_package\":true"));

        ByteArrayOutputStream error = new ByteArrayOutputStream();
        error.write(new byte[]{0x11, (byte) 0xF0, 0x10, 0x00});
        writeIntBE(error, 45000001);
        byte[] errorText = "invalid api key".getBytes(StandardCharsets.UTF_8);
        writeIntBE(error, errorText.length);
        error.write(errorText);
        SaucProtocol.ParsedFrame err = SaucProtocol.parse(error.toByteArray());
        assertTrue(err.isError());
        assertEquals(45000001, err.errorCode());
        assertEquals("invalid api key", err.errorText());
    }

    private static void writeIntBE(ByteArrayOutputStream out, int value) {
        out.write((value >> 24) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write(value & 0xFF);
    }

    @Test
    void configDefaultsAndOverridesProduceExpectedVoiceRuntime() throws Exception {
        AppConfig defaults = AppConfig.defaults();
        assertEquals("auto", defaults.llmProvider());
        assertEquals("deepseek-flash", defaults.deepseekModel());
        assertEquals("realtime", defaults.asrMode());
        assertEquals("v2", defaults.ttsMode());
        assertEquals(AppConfig.DEFAULT_TTS_V2_URL, defaults.ttsV2Url());
        assertEquals("seed-tts-2.0", defaults.ttsV2ResourceId());
        assertEquals(AppConfig.DEFAULT_ASR_REALTIME_URL, defaults.asrUrl());
        assertEquals("seed-asr-realtime-2.0", defaults.asrRealtimeModel());
        assertFalse(defaults.hasDeepSeekKey());
        assertFalse(defaults.isDoubaoCredentialsComplete());
        assertTrue(defaults.fallbackToMock());
        assertTrue(defaults.deepseekDisableThinking());
        assertEquals(30, defaults.deepseekTimeoutSeconds());

        AppPaths paths = AppPaths.forHome(tempDir);
        VoiceServiceFactory.VoiceRuntime offline = VoiceServiceFactory.create(defaults, paths);
        assertFalse(offline.cloudActive());
        assertInstanceOf(FileVoiceService.class, offline.service());
        assertTrue(offline.statusNote().contains("mock_transcript.txt"));
        offline.service().close();

        Path configFile = tempDir.resolve("config.properties");
        Files.writeString(configFile,
                "llm.provider=http\n"
                        + "deepseek.apiKey=sk-demo\n"
                        + "deepseek.timeoutSeconds=not-a-number\n"
                        + "doubao.apiKey=test-doubao-key\n"
                        + "doubao.voice.R01=custom_voice_r01\n"
                        + "voice.provider=auto\n",
                StandardCharsets.UTF_8);
        AppConfig cfg = AppConfig.load(configFile);
        assertTrue(cfg.hasDeepSeekKey());
        assertEquals(30, cfg.deepseekTimeoutSeconds(), "非法数字应回退默认值");
        assertTrue(cfg.isDoubaoCredentialsComplete());
        assertEquals("custom_voice_r01", cfg.voiceIdFor(RoleCatalog.roles().get(0), "v2"));
        assertEquals(RoleCatalog.roles().get(1).getV2VoiceId(), cfg.voiceIdFor(RoleCatalog.roles().get(1), "v2"));
        assertTrue(cfg.voiceOverrides().containsKey("R01"));

        VoiceServiceFactory.VoiceRuntime cloud = VoiceServiceFactory.create(cfg, paths);
        assertTrue(cloud.cloudActive());
        assertInstanceOf(DoubaoVoiceService.class, cloud.service());
        assertTrue(cloud.displayName().contains("TTS 2.0"));
        assertTrue(cloud.displayName().contains("实时 ASR"));
        cloud.service().close();

        Files.writeString(configFile,
                "voice.provider=auto\n"
                        + "doubao.apiKey=test-doubao-key\n"
                        + "doubao.tts.mode=v3\n",
                StandardCharsets.UTF_8);
        AppConfig v3cfg = AppConfig.load(configFile);
        assertEquals("v3", v3cfg.ttsMode());
        assertEquals(RoleCatalog.roles().get(1).getV3VoiceId(), v3cfg.voiceIdFor(RoleCatalog.roles().get(1), "v3"));
        VoiceServiceFactory.VoiceRuntime v3Runtime = VoiceServiceFactory.create(v3cfg, paths);
        assertTrue(v3Runtime.displayName().contains("TTS 3.0"));
        v3Runtime.service().close();

        Files.writeString(configFile,
                "voice.provider=auto\n"
                        + "doubao.appId=app-123\n"
                        + "doubao.accessToken=token-456\n"
                        + "doubao.asr.mode=sauc\n"
                        + "doubao.tts.mode=v1\n"
                        + "doubao.asr.resourceId=volc.bigasr.sauc.duration\n",
                StandardCharsets.UTF_8);
        AppConfig legacy = AppConfig.load(configFile);
        assertTrue(legacy.isDoubaoCredentialsComplete());
        assertEquals(AppConfig.DEFAULT_ASR_SAUC_URL, legacy.asrUrl());
        assertEquals("v1", legacy.ttsMode());
        VoiceServiceFactory.VoiceRuntime legacyRuntime = VoiceServiceFactory.create(legacy, paths);
        assertTrue(legacyRuntime.cloudActive());
        assertTrue(legacyRuntime.displayName().contains("SAUC"));
        assertTrue(legacyRuntime.displayName().contains("TTS V1"));
        legacyRuntime.service().close();

        Files.writeString(configFile, "voice.provider=doubao\n", StandardCharsets.UTF_8);
        AppConfig missing = AppConfig.load(configFile);
        VoiceServiceFactory.VoiceRuntime fallback = VoiceServiceFactory.create(missing, paths);
        assertFalse(fallback.cloudActive(), "缺少豆包凭据时应回退文件语音而不是崩溃");
        assertTrue(fallback.statusNote().contains("凭据不完整"));
        fallback.service().close();

        Files.writeString(configFile, "voice.provider=file\ndoubao.apiKey=test-key\n", StandardCharsets.UTF_8);
        AppConfig forcedFile = AppConfig.load(configFile);
        VoiceServiceFactory.VoiceRuntime fileRuntime = VoiceServiceFactory.create(forcedFile, paths);
        assertFalse(fileRuntime.cloudActive());
        assertInstanceOf(FileVoiceService.class, fileRuntime.service());
        fileRuntime.service().close();
    }
}
