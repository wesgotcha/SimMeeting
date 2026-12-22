package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudioPlayerTest {
    private static final int RATE = 16000;
    private static final int LEAD_BYTES = AudioPlayer.START_SILENCE_MS * RATE * 2 / 1000;
    private static final int GAP_BYTES = AudioPlayer.GAP_SILENCE_MS * RATE * 2 / 1000;

    @Test
    void queuedClipsPlayInOrderWithoutInterruptingAndHaveLeadAndGapSilence() throws Exception {
        FakeLines lines = new FakeLines();
        AudioPlayer player = new AudioPlayer(lines);
        try {
            byte[] pcm1 = {(byte) 0x11, 0x22, (byte) 0x33, 0x44};
            byte[] pcm2 = {0x51, 0x62, 0x73, (byte) 0x84};
            AtomicInteger started1 = new AtomicInteger();
            AtomicInteger started2 = new AtomicInteger();
            player.playPcm(pcm1, RATE, started1::incrementAndGet);
            assertTrue(player.isSpeaking());
            assertTrue(lines.firstDrainEntered.await(3, TimeUnit.SECONDS), "第一段应进入播放/排空阶段");
            assertEquals(1, lines.lines.size(), "第一段播放时应已打开一条输出线");
            assertEquals(1, started1.get(), "第一段开始播放时应回调一次");

            player.playPcm(pcm2, RATE, started2::incrementAndGet);
            Thread.sleep(180);
            assertEquals(1, lines.lines.size(), "第二段应排队等待，不应在第一段播完前打开新输出线");
            assertFalse(lines.events.contains("close-1"), "第二段不得关闭/打断第一段");
            assertFalse(lines.events.contains("start-2"), "第二段不得提前开始");
            assertEquals(0, started2.get(), "第二段气泡回调应在第二段真正开始播放时才触发");

            FakeLine first = lines.lines.get(0);
            byte[] expectedFirst = concat(new byte[LEAD_BYTES], pcm1, new byte[GAP_BYTES]);
            assertArrayEquals(expectedFirst, first.bytes.toByteArray(), "第一段应为：开头静音 + PCM + 段尾停顿静音");

            lines.releaseDrain.countDown();
            waitUntil(() -> !player.isSpeaking(), 4000);
            assertFalse(player.isSpeaking());
            assertEquals(2, lines.lines.size(), "第一段结束后第二段才打开输出线");
            assertEquals(1, started1.get());
            assertEquals(1, started2.get(), "第二段开始播放后回调一次");

            FakeLine second = lines.lines.get(1);
            byte[] expectedSecond = concat(new byte[LEAD_BYTES], pcm2, new byte[GAP_BYTES]);
            assertArrayEquals(expectedSecond, second.bytes.toByteArray(), "第二段也应有完整的开头静音/正文/停顿");

            int drainEnd1 = lines.events.indexOf("drainEnd-1");
            int open2 = lines.events.indexOf("open-2");
            int start2 = lines.events.indexOf("start-2");
            assertTrue(drainEnd1 >= 0 && open2 > drainEnd1,
                    "第二段必须在第一段排空完成后才开始，事件=" + lines.events);
            assertTrue(start2 > open2, "第二段先打开输出线再启动播放，事件=" + lines.events);
            assertTrue(first.closed.get(), "第一段结束后应关闭输出线");
        } finally {
            lines.releaseDrain.countDown();
            player.close();
        }
    }

    @Test
    void stopPlaybackClosesCurrentClipAndSkipsQueuedAudio() throws Exception {
        FakeLines lines = new FakeLines();
        AudioPlayer player = new AudioPlayer(lines);
        try {
            byte[] pcm1 = {1, 2, 3, 4};
            byte[] pcm2 = {9, 8, 7, 6};
            AtomicInteger started1 = new AtomicInteger();
            AtomicInteger started2 = new AtomicInteger();
            player.playPcm(pcm1, RATE, started1::incrementAndGet);
            assertTrue(lines.firstDrainEntered.await(3, TimeUnit.SECONDS));
            assertEquals(1, started1.get());

            player.playPcm(pcm2, RATE, started2::incrementAndGet);
            assertTrue(player.isSpeaking());
            player.stopPlayback();

            waitUntil(() -> !player.isSpeaking(), 4000);
            assertFalse(player.isSpeaking(), "停止后排队条目应快速跳过");
            assertEquals(0, started2.get(), "被取消的排队音频不应触发开始播放回调");
            assertEquals(1, lines.lines.size(), "被停止的排队音频不应再打开新输出线");
            assertTrue(lines.lines.get(0).closed.get(), "当前输出线应被关闭");
            byte[] all = lines.lines.get(0).bytes.toByteArray();
            assertArrayEquals(concat(new byte[LEAD_BYTES], pcm1, new byte[GAP_BYTES]), all);
            assertFalse(containsSubsequence(all, pcm2), "未播放的排队音频不应被写入输出线");
        } finally {
            lines.releaseDrain.countDown();
            player.close();
        }
    }

    @Test
    void unsupportedOrUnavailableOutputRaisesVoiceException() {
        FakeLines unsupported = new FakeLines();
        unsupported.supported = false;
        AudioPlayer player = new AudioPlayer(unsupported);
        try {
            VoiceException error = assertThrows(VoiceException.class, () -> player.playPcm(new byte[]{1, 2}, RATE));
            assertTrue(error.getDisplayMessage().contains("音频输出设备"));
            assertFalse(player.isSpeaking());
        } finally {
            player.close();
        }

        FakeLines unavailable = new FakeLines();
        unavailable.openFailure = new LineUnavailableException("device busy");
        AudioPlayer player2 = new AudioPlayer(unavailable);
        try {
            VoiceException error = assertThrows(VoiceException.class, () -> player2.playPcm(new byte[]{1, 2}, RATE));
            assertTrue(error.getDisplayMessage().contains("占用或不可用"));
            assertFalse(player2.isSpeaking());
        } finally {
            player2.close();
        }
    }

    private static void waitUntil(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(20);
        }
    }

    private static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        byte[] result = new byte[total];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }

    private static boolean containsSubsequence(byte[] data, byte[] target) {
        outer:
        for (int i = 0; i + target.length <= data.length; i++) {
            for (int j = 0; j < target.length; j++) {
                if (data[i + j] != target[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static final class FakeLines implements AudioPlayer.OutputLines {
        final List<String> events = Collections.synchronizedList(new ArrayList<>());
        final List<FakeLine> lines = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch firstDrainEntered = new CountDownLatch(1);
        final CountDownLatch releaseDrain = new CountDownLatch(1);
        volatile boolean supported = true;
        volatile LineUnavailableException openFailure;

        @Override
        public boolean isSupported(AudioFormat format) {
            return supported;
        }

        @Override
        public SourceDataLine open(AudioFormat format, int bufferBytes) throws LineUnavailableException {
            if (openFailure != null) {
                throw openFailure;
            }
            synchronized (lines) {
                int id = lines.size() + 1;
                FakeLine line = new FakeLine(this, id);
                lines.add(line);
                events.add("open-" + id);
                return line.proxy(format);
            }
        }
    }

    private static final class FakeLine {
        final FakeLines owner;
        final int id;
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final AtomicBoolean closed = new AtomicBoolean();
        final CountDownLatch closeSeen = new CountDownLatch(1);
        volatile boolean started;

        FakeLine(FakeLines owner, int id) {
            this.owner = owner;
            this.id = id;
        }

        SourceDataLine proxy(AudioFormat format) {
            InvocationHandler handler = (proxy, method, args) -> {
                switch (method.getName()) {
                    case "write": {
                        byte[] data = (byte[]) args[0];
                        int offset = (Integer) args[1];
                        int length = (Integer) args[2];
                        if (offset < 0 || length < 0 || offset + length > data.length) {
                            throw new IndexOutOfBoundsException("bad write range");
                        }
                        synchronized (bytes) {
                            bytes.write(data, offset, length);
                        }
                        return length;
                    }
                    case "start": {
                        started = true;
                        owner.events.add("start-" + id);
                        return null;
                    }
                    case "drain": {
                        owner.events.add("drainStart-" + id);
                        if (id == 1) {
                            owner.firstDrainEntered.countDown();
                        }
                        // 模拟播放耗时：等待测试放行，或被 stopPlayback/close 关闭输出线时立即返回
                        long deadline = System.currentTimeMillis() + 10_000;
                        while (System.currentTimeMillis() < deadline && owner.releaseDrain.getCount() > 0
                                && !closed.get()) {
                            Thread.sleep(15);
                        }
                        owner.events.add("drainEnd-" + id);
                        return null;
                    }
                    case "stop": {
                        owner.events.add("stop-" + id);
                        return null;
                    }
                    case "flush": {
                        owner.events.add("flush-" + id);
                        return null;
                    }
                    case "close": {
                        if (closed.compareAndSet(false, true)) {
                            owner.events.add("close-" + id);
                            closeSeen.countDown();
                        }
                        return null;
                    }
                    case "isOpen":
                        return !closed.get();
                    case "isActive":
                    case "isRunning":
                        return started && !closed.get();
                    case "getFormat":
                        return format;
                    case "getBufferSize":
                        return 8192;
                    case "toString":
                        return "FakeLine-" + id;
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    default:
                        Class<?> rt = method.getReturnType();
                        if (rt == boolean.class) {
                            return false;
                        }
                        if (rt == int.class) {
                            return 0;
                        }
                        if (rt == long.class) {
                            return 0L;
                        }
                        if (rt == float.class) {
                            return 0f;
                        }
                        return null;
                }
            };
            return (SourceDataLine) Proxy.newProxyInstance(
                    SourceDataLine.class.getClassLoader(), new Class<?>[]{SourceDataLine.class}, handler);
        }
    }
}
