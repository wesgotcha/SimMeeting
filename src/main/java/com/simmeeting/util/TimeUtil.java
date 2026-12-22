package com.simmeeting.util;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class TimeUtil {
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日");

    private TimeUtil() {
    }

    public static String nowText() {
        return LocalDateTime.now().format(DISPLAY);
    }

    public static String format(LocalDateTime time) {
        return time.format(DISPLAY);
    }

    public static String shortTime(String timestamp) {
        if (timestamp == null || timestamp.length() < 16) {
            return "";
        }
        return timestamp.substring(11, 16);
    }

    public static String fileStamp(LocalDateTime time) {
        return time.format(FILE_STAMP);
    }

    public static String shortDate(LocalDateTime time) {
        return time.format(DATE);
    }
}
