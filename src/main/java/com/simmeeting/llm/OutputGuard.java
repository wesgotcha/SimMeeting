package com.simmeeting.llm;

import com.simmeeting.model.Role;

import java.util.regex.Pattern;

/**
 * 对 LLM 输出做最小化清理：去掉代码块/角色名前缀，拦截明显复述内部提示词的输出，并限制长度。
 */
public final class OutputGuard {
    public static final int MAX_LENGTH = 700;
    private static final Pattern FENCE = Pattern.compile("^```[a-zA-Z]*\\s*|\\s*```$");
    private static final Pattern AI_PREFIX = Pattern.compile("^(?:作为)?\\s*(?:AI|人工智能|语言模型)[：:，,]\\s*");

    private OutputGuard() {
    }

    public static String clean(String raw, Role aiRole) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        text = FENCE.matcher(text).replaceAll("").trim();
        while (text.length() >= 2 && ((text.startsWith("\"") && text.endsWith("\""))
                || (text.startsWith("“") && text.endsWith("”")))) {
            text = text.substring(1, text.length() - 1).trim();
        }
        if (text.contains(PromptBuilder.GUARD_MARKER)
                || text.contains("【你的行为规则】")
                || text.contains("内部规则版本")
                || text.contains("【角色设定】")) {
            return "";
        }
        if (text.toLowerCase().contains("system prompt") || text.contains("系统提示词如下")) {
            return "";
        }
        if (aiRole != null) {
            String name = Pattern.quote(aiRole.getName());
            String title = Pattern.quote(aiRole.getTitle());
            text = text.replaceFirst("^\\s*(?:\\*\\*)?" + name + "(?:（" + title + "）)?(?:\\*\\*)?\\s*[：:]\\s*", "");
            text = text.replaceFirst("^\\s*【" + name + "】\\s*[：:]?\\s*", "");
        }
        text = AI_PREFIX.matcher(text).replaceFirst("");
        text = text.replaceAll("\\n{3,}", "\n\n").trim();
        if (text.length() > MAX_LENGTH) {
            text = text.substring(0, MAX_LENGTH) + "…";
        }
        return text.trim();
    }
}
