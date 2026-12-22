package com.simmeeting.voice;

import com.simmeeting.exception.VoiceException;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 麦克风设备枚举与输入电平自检，供会前自检页使用（不发起任何语音识别网络请求）。
 */
public final class AudioDevices {
    private AudioDevices() {
    }

    public record InputDevice(String name, String description) {
    }

    public record InputTestResult(double peak, double rms, int millis) {
    }

    public static List<InputDevice> listInputDevices() {
        AudioFormat format = MicrophoneCapture.FORMAT;
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        List<InputDevice> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Mixer.Info[] mixers;
        try {
            mixers = AudioSystem.getMixerInfo();
        } catch (RuntimeException e) {
            return result;
        }
        for (Mixer.Info mixerInfo : mixers) {
            if (mixerInfo == null || mixerInfo.getName() == null || mixerInfo.getName().isBlank()) {
                continue;
            }
            try {
                Mixer mixer = AudioSystem.getMixer(mixerInfo);
                if (mixer.isLineSupported(info) && seen.add(mixerInfo.getName())) {
                    String description = mixerInfo.getDescription() == null ? "" : mixerInfo.getDescription().trim();
                    result.add(new InputDevice(mixerInfo.getName(), description));
                }
            } catch (RuntimeException ignored) {
                // 个别驱动混音器在探测时会抛异常，跳过即可
            }
        }
        return result;
    }

    public static boolean isDeviceAvailable(String name) {
        if (name == null || name.isBlank()) {
            return true;
        }
        for (InputDevice device : listInputDevices()) {
            if (device.name().equals(name.trim())) {
                return true;
            }
        }
        return false;
    }

    public static InputTestResult testInput(String mixerName, int millis) throws VoiceException {
        int duration = Math.max(600, Math.min(5000, millis));
        AtomicLong sumSquares = new AtomicLong();
        AtomicLong sampleCount = new AtomicLong();
        AtomicInteger peak = new AtomicInteger();
        AtomicReference<String> captureError = new AtomicReference<>();
        MicrophoneCapture mic = new MicrophoneCapture(mixerName, chunk -> {
            long localSum = 0;
            int localPeak = 0;
            int samples = chunk.length / 2;
            for (int i = 0; i + 1 < chunk.length; i += 2) {
                short sample = (short) ((chunk[i] & 0xFF) | (chunk[i + 1] << 8));
                int abs = Math.abs((int) sample);
                if (abs > localPeak) {
                    localPeak = abs;
                }
                localSum += (long) sample * sample;
            }
            sumSquares.addAndGet(localSum);
            sampleCount.addAndGet(samples);
            peak.accumulateAndGet(localPeak, Math::max);
        }, captureError::set);
        mic.start();
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            mic.close();
        }
        if (captureError.get() != null) {
            throw new VoiceException("读取麦克风失败：" + captureError.get()
                    + "。请检查设备占用与系统麦克风权限后重试。");
        }
        long count = sampleCount.get();
        if (count <= 0) {
            throw new VoiceException("麦克风没有返回音频数据。请确认设备未被静音、已连接并被系统识别；也可以在会前自检中更换设备。");
        }
        double rms = Math.sqrt((double) sumSquares.get() / (double) count) / 32768.0;
        double peakRatio = peak.get() / 32768.0;
        return new InputTestResult(peakRatio, rms, duration);
    }
}
