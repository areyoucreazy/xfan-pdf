package com.xfan.pdf.util;

import org.apache.commons.lang3.StringUtils;

/**
 * 文本归一化 —— 匹配能不能成，全看这一步干得细不细。
 *
 * <p>同一个「北京星尘科技有限公司」，在不同环节长得很不一样：</p>
 * <ul>
 *   <li>PDF 原文里可能夹着空格换行：「北京 星尘科技 有限公司」</li>
 *   <li>OCR 出来可能字间全是空格：「北 京 星 尘 科 技 有 限 公 司」</li>
 *   <li>全角半角混用：「（北京）星尘科技股份有限公司」</li>
 *   <li>用户输入可能随手带了个空格：「北京星尘科技 有限公司」</li>
 * </ul>
 *
 * <p>不归一化就直接比，这些全都会判成「不匹配」。</p>
 */
public final class TextNormalizer {

    private TextNormalizer() {
    }

    /**
     * 归一化：去掉所有空白、统一全角半角、大写转小写（拉丁字母）。
     *
     * <p>保留标点 —— 「星尘科技（北京）」和「星尘科技（北京分公司）」
     * 是两个不同的主体，标点是有意义的。</p>
     */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == '　') {
                continue;                      // 所有空白（含全角空格）一律去掉
            }
            if (c == ' ' || c == '﻿') {
                continue;                      // 不换行空格、BOM
            }
            sb.append(toHalfWidth(c));
        }
        return sb.toString().toLowerCase();
    }

    /**
     * 全角转半角。ASCII 区全角字符（0xFF01~0xFF5E）减 0xFEE0。
     */
    private static char toHalfWidth(char c) {
        if (c >= '！' && c <= '～') {
            return (char) (c - 0xFEE0);
        }
        if (c == '　') {
            return ' ';
        }
        return c;
    }

    /**
     * 判断 needle 是否出现在 haystack 里（两边都归一化后再比）。
     *
     * @return 命中返回 true
     */
    public static boolean contains(String haystack, String needle) {
        String h = normalize(haystack);
        String n = normalize(needle);
        if (n.isEmpty()) {
            return false;
        }
        return h.contains(n);
    }

    /**
     * 找出 needle 在 haystack 里第一次出现的位置（按归一化后的索引）。
     *
     * <p>归一化会改变长度，所以这个索引不能直接映射回原文，
     * 只用来判断「在不在」和给个大概位置。</p>
     *
     * @return 命中返回索引，未命中返回 -1
     */
    public static int indexOf(String haystack, String needle) {
        String h = normalize(haystack);
        String n = normalize(needle);
        if (n.isEmpty()) {
            return -1;
        }
        return h.indexOf(n);
    }

    /**
     * 提取 needle 周围的上下文片段，用于展示「在第几页、附近是什么」。
     *
     * @param contextLength 前后各取多少字符
     */
    public static String excerpt(String haystack, String needle, int contextLength) {
        String h = normalize(haystack);
        String n = normalize(needle);
        int idx = h.indexOf(n);
        if (idx < 0) {
            return "";
        }
        int from = Math.max(0, idx - contextLength);
        int to = Math.min(h.length(), idx + n.length() + contextLength);
        String fragment = h.substring(from, to);
        return (from > 0 ? "…" : "") + fragment + (to < h.length() ? "…" : "");
    }

    /**
     * 判断 expected 与 actual 是否「算同一个」。
     *
     * <p>分三档，从严到宽：</p>
     * <ol>
     *   <li><b>完全一致</b> —— 归一化后字符串相等；</li>
     *   <li><b>互相包含</b> —— 短的被长的包住（「星尘科技」vs「北京星尘科技有限公司」）；</li>
     *   <li><b>去括号后一致</b> —— 「星尘科技（北京）」vs「星尘科技」。</li>
     * </ol>
     *
     * <p>为什么不直接做模糊匹配（编辑距离）：公司名差一个字可能是两个不同的公司，
     * 宁可判不匹配让人来看，也不要给个似是而非的「通过」。</p>
     */
    public static boolean isSameValue(String expected, String actual) {
        String e = normalize(expected);
        String a = normalize(actual);
        if (e.isEmpty() || a.isEmpty()) {
            return false;
        }
        if (e.equals(a)) {
            return true;
        }
        if (e.contains(a) || a.contains(e)) {
            return true;
        }
        // 去掉括号内容再比一次：「星尘科技（北京）」 ≡ 「星尘科技」
        String eNoParen = stripBrackets(e);
        String aNoParen = stripBrackets(a);
        if (!eNoParen.isEmpty() && eNoParen.equals(aNoParen)) {
            return true;
        }
        return false;
    }

    /**
     * 去掉括号及其内容（只处理中英文括号）。
     */
    private static String stripBrackets(String text) {
        String result = text;
        String[] pairs = {"（", "）", "(", ")", "【", "】", "[", "]", "「", "」"};
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String open : new String[]{"（", "(", "【", "[", "「"}) {
                String close = open.equals("（") ? "）" : open.equals("(") ? ")"
                        : open.equals("【") ? "】" : open.equals("[") ? "]" : "」";
                int start = result.indexOf(open);
                int end = result.indexOf(close, start + 1);
                if (start >= 0 && end > start) {
                    result = result.substring(0, start) + result.substring(end + 1);
                    changed = true;
                }
            }
        }
        return result;
    }

    /**
     * 从页面内容里截取一段摘要，用于喂给大模型时控制长度。
     */
    public static String truncate(String text, int maxLength) {
        if (StringUtils.isBlank(text)) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength) + "…";
    }
}
