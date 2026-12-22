package com.simmeeting.voice;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 火山引擎大模型流式语音识别（SAUC）二进制协议编解码。
 * Header(4B) + [Sequence(4B)] + PayloadSize(4B, 大端) + Payload(可 gzip)。
 */
final class SaucProtocol {
    static final int MSG_FULL_CLIENT_REQUEST = 0x1;
    static final int MSG_AUDIO_ONLY_REQUEST = 0x2;
    static final int MSG_FULL_SERVER_RESPONSE = 0x9;
    static final int MSG_SERVER_ACK = 0xB;
    static final int MSG_SERVER_ERROR = 0xF;

    static final int FLAG_NO_SEQUENCE = 0x0;
    static final int FLAG_POSITIVE_SEQUENCE = 0x1;
    static final int FLAG_LAST_NO_SEQUENCE = 0x2;
    static final int FLAG_NEGATIVE_SEQUENCE = 0x3;

    private SaucProtocol() {
    }

    record ParsedFrame(int messageType, int flags, Integer sequence, String json, int errorCode, String errorText) {
        boolean isError() {
            return messageType == MSG_SERVER_ERROR;
        }

        boolean isLast() {
            return (flags & 0x2) != 0;
        }
    }

    static byte[] buildMessage(int messageType, int flags, boolean json, boolean gzip,
                               Integer sequence, byte[] payload) throws IOException {
        byte[] body = payload == null ? new byte[0] : payload;
        if (gzip) {
            body = gzip(body);
        }
        boolean hasSequence = flags == FLAG_POSITIVE_SEQUENCE || flags == FLAG_NEGATIVE_SEQUENCE;
        int headerSize = 4;
        ByteArrayOutputStream out = new ByteArrayOutputStream(headerSize + (hasSequence ? 4 : 0) + 4 + body.length);
        out.write((1 << 4) | 1);
        out.write(((messageType & 0x0F) << 4) | (flags & 0x0F));
        out.write(((json ? 1 : 0) << 4) | (gzip ? 1 : 0));
        out.write(0);
        if (hasSequence) {
            int seq = sequence == null ? 0 : sequence;
            if (flags == FLAG_NEGATIVE_SEQUENCE && seq > 0) {
                seq = -seq;
            } else if (flags == FLAG_POSITIVE_SEQUENCE && seq < 0) {
                seq = -seq;
            }
            writeInt(out, seq);
        }
        writeInt(out, body.length);
        out.write(body);
        return out.toByteArray();
    }

    static ParsedFrame parse(byte[] data) throws IOException {
        if (data == null || data.length < 4) {
            throw new IOException("ASR 响应帧过短，缺少协议头");
        }
        int first = data[0] & 0xFF;
        int headerWords = first & 0x0F;
        int headerSize = Math.max(4, headerWords * 4);
        int messageType = (data[1] >> 4) & 0x0F;
        int flags = data[1] & 0x0F;
        int serialization = (data[2] >> 4) & 0x0F;
        int compression = data[2] & 0x0F;
        int pos = headerSize;

        if (messageType == MSG_SERVER_ERROR) {
            if (pos + 8 > data.length) {
                throw new IOException("ASR 错误帧不完整");
            }
            int code = readInt(data, pos);
            pos += 4;
            int size = readInt(data, pos);
            pos += 4;
            int available = Math.max(0, Math.min(size, data.length - pos));
            byte[] payload = slice(data, pos, available);
            if (compression == 1) {
                payload = gunzip(payload);
            }
            return new ParsedFrame(messageType, flags, null, null, code, new String(payload, StandardCharsets.UTF_8));
        }

        Integer sequence = null;
        if ((flags & 0x1) != 0) {
            if (pos + 4 > data.length) {
                throw new IOException("ASR 响应帧缺少 sequence");
            }
            sequence = readInt(data, pos);
            pos += 4;
        }
        if (pos + 4 > data.length) {
            throw new IOException("ASR 响应帧缺少 payload 长度");
        }
        int size = readInt(data, pos);
        pos += 4;
        if (size < 0 || pos + size > data.length) {
            throw new IOException("ASR 响应帧 payload 长度非法：" + size);
        }
        byte[] payload = slice(data, pos, size);
        if (compression == 1) {
            payload = gunzip(payload);
        }
        String text = serialization == 1 ? new String(payload, StandardCharsets.UTF_8) : null;
        return new ParsedFrame(messageType, flags, sequence, text, 0, null);
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write((value >> 24) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write(value & 0xFF);
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }

    private static byte[] slice(byte[] data, int offset, int length) {
        byte[] result = new byte[length];
        System.arraycopy(data, offset, result, 0, length);
        return result;
    }

    static byte[] gzip(byte[] input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
            gzip.write(input);
        }
        return out.toByteArray();
    }

    static byte[] gunzip(byte[] input) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(input))) {
            return gzip.readAllBytes();
        }
    }
}
