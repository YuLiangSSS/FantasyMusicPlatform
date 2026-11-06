package com.fantasy.common.security;

import java.util.Collection;
import java.util.Locale;

/**
 * 敏感词匹配（SRS BR-08：评论、私信、动态、昵称简介一律先过敏感词库过滤）。
 *
 * <p>匹配前做归一化（转小写 + 去掉空白与常见分隔符），这样「赌 博」「赌-博」
 * 这类绕过写法也能命中；词库由各调用方从数据库加载后传入。</p>
 */
public final class SensitiveWords {

    private SensitiveWords() {
    }

    /** 归一化文本：小写、去掉空白/点/短横线/下划线/星号等常见分隔符 */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)
                    || c == '.' || c == '-' || c == '_' || c == '*' || c == '·'
                    || c == '|' || c == '/' || c == '\\' || c == '+') {
                continue;
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    /**
     * 返回第一个命中的词（原词），未命中返回 null。
     *
     * @param text  待检查文本
     * @param words 词库（原词即可，内部会归一化）
     */
    public static String firstHit(String text, Collection<String> words) {
        if (text == null || words == null || words.isEmpty()) {
            return null;
        }
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return null;
        }
        for (String word : words) {
            if (word == null) {
                continue;
            }
            String w = normalize(word);
            if (!w.isEmpty() && normalized.contains(w)) {
                return word;
            }
        }
        return null;
    }
}
