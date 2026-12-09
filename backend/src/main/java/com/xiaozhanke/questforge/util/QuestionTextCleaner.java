package com.xiaozhanke.questforge.util;

import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 题目文本与选项入库前自动清洗工具。
 *
 * <p>专门兜底处理大模型拆题时偶发残留的脏数据：
 * <ul>
 *     <li>题干开头的卷面题号（如 {@code 26.}、{@code （1）}）与题头分值（如 {@code （2分）}）；</li>
 *     <li>选择题 {@code stem} 末尾与 {@code options} 重复的 A/B/C/D 选项块（支持多行、双列、Markdown 列表/加粗及单行内联形态）；</li>
 *     <li>选项键前缀噪音（如 {@code A.}、{@code (A)}）及大题栏目与题组共享材料的重复文本。</li>
 * </ul>
 *
 * @author xiaozhanke
 */
public final class QuestionTextCleaner {

    /**
     * 匹配选项键中的单个选项字母（如 "A."、"(A)"、" a、" -> "A"）
     */
    private static final Pattern OPTION_KEY_EXTRACT_PATTERN = Pattern.compile(
            "^[\\s（(\\[*]*([A-Za-z])[\\s)）\\].．、:：*]*$"
    );

    /**
     * 匹配题干开头多余的卷面题号（避免误伤小数如 "3.14" 或年份如 "2024年"）
     */
    private static final Pattern LEADING_QUESTION_NO_PATTERN = Pattern.compile(
            "^(?:\\d{1,3}\\s*[.．、)）]\\s*(?!\\d)|[（(]\\s*\\d{1,2}\\s*[)）]\\s*)"
    );

    /**
     * 匹配题干开头多余的分值标记（如 "（2分）"、"(1.5分)"、"[3分]"）
     */
    private static final Pattern LEADING_SCORE_PATTERN = Pattern.compile(
            "^[（(\\[【]\\s*\\d+(?:\\.\\d+)?\\s*分\\s*[)）\\]】]\\s*"
    );

    /**
     * 匹配多行选项块中首选项所在行的开头（兼容 "- " / "* " 列表与 "**A.**" 加粗）
     */
    private static final String OPTION_LINE_PREFIX_TEMPLATE =
            "^\\s*(?:[-*+]\\s+)?(?:\\*{1,2})?[（(\\[]?%s(?:\\*{1,2})?(?:[)）\\]]\\s*|[.．、:：)）]\\s*|\\s+)(?:\\*{1,2})?";

    /**
     * 匹配单行内联选项起点（要求位于空白、标点、括号或下划线之后）
     */
    private static final String INLINE_OPTION_START_TEMPLATE =
            "(?<=[\\s。？！?!)）_＿])\\s*(?:\\*{1,2})?[（(\\[]?%s(?:\\*{1,2})?(?:[)）\\]]\\s*|[.．、:：)）]\\s+)(?:\\*{1,2})?";

    /**
     * 匹配任意选项标签用于校验尾部文本中的选项命中数
     */
    private static final String OPTION_TOKEN_TEMPLATE =
            "(?:^|[\\s\\t])(?:[-*+]\\s+)?(?:\\*{1,2})?[（(\\[]?%s(?:\\*{1,2})?(?:[)）\\]]|[.．、:：)）]|\\s+)(?:\\*{1,2})?";

    /**
     * 判断大题说明与题组共享材料重复所需的最小指纹长度
     */
    private static final int MIN_DUPLICATE_MATERIAL_LEN = 12;

    private QuestionTextCleaner() {
    }

    /**
     * 规范化选项键（如 "A."、"（a）" -> "A"）
     */
    public static String cleanOptionKey(String rawKey) {
        if (!StringUtils.hasText(rawKey)) {
            return "";
        }
        String trimmed = rawKey.trim();
        Matcher matcher = OPTION_KEY_EXTRACT_PATTERN.matcher(trimmed);
        if (matcher.matches()) {
            return matcher.group(1).toUpperCase(Locale.ROOT);
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }

    /**
     * 清洗题干：先剥离开头多余的卷面题号与分值标记，再按需剥离末尾与结构化选项重复的选项块
     *
     * @param rawStem            原始题干
     * @param optionKeyToContent 有序的结构化选项映射（key -> 已清洗的选项正文），非选择题传空
     * @return 清洗后的纯净题干
     */
    public static String cleanQuestionStem(String rawStem, Map<String, String> optionKeyToContent) {
        if (!StringUtils.hasText(rawStem)) {
            return rawStem;
        }
        String cleaned = stripLeadingNoAndScore(rawStem.trim());
        if (!CollectionUtils.isEmpty(optionKeyToContent)) {
            cleaned = stripTrailingOptions(cleaned, optionKeyToContent);
        }
        return StringUtils.hasText(cleaned) ? cleaned.trim() : rawStem.trim();
    }

    /**
     * 判断大题栏目的说明文字是否已被紧随其后的题组共享材料完整包含（避免材料渲染两遍）
     */
    public static boolean isRedundantSectionDescription(String sectionDescription, String groupSharedMaterial) {
        String descFp = EnumNormalizer.normalizeFingerprint(sectionDescription);
        if (descFp.length() < MIN_DUPLICATE_MATERIAL_LEN) {
            return false;
        }
        String materialFp = EnumNormalizer.normalizeFingerprint(groupSharedMaterial);
        return StringUtils.hasText(materialFp) && materialFp.contains(descFp);
    }

    private static String stripLeadingNoAndScore(String stem) {
        String current = stem;
        for (int i = 0; i < 2; i++) {
            String next = LEADING_QUESTION_NO_PATTERN.matcher(current).replaceFirst("").trim();
            next = LEADING_SCORE_PATTERN.matcher(next).replaceFirst("").trim();
            if (next.equals(current) || !StringUtils.hasText(next)) {
                break;
            }
            current = next;
        }
        return current;
    }

    private static String stripTrailingOptions(String stem, Map<String, String> optionKeyToContent) {
        Map<String, String> normalizedOptions = normalizeOptions(optionKeyToContent);
        if (normalizedOptions.isEmpty()) {
            return stem;
        }
        String firstKey = normalizedOptions.keySet().iterator().next();

        String multilineStripped = tryStripMultilineOptions(stem, firstKey, normalizedOptions);
        if (multilineStripped != null) {
            return multilineStripped;
        }
        String inlineStripped = tryStripInlineOptions(stem, firstKey, normalizedOptions);
        return inlineStripped != null ? inlineStripped : stem;
    }

    private static Map<String, String> normalizeOptions(Map<String, String> rawOptions) {
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : rawOptions.entrySet()) {
            String key = cleanOptionKey(entry.getKey());
            String fp = EnumNormalizer.normalizeFingerprint(entry.getValue());
            if (key.length() == 1 && Character.isLetter(key.charAt(0)) && StringUtils.hasText(fp)) {
                normalized.putIfAbsent(key, fp);
            }
        }
        return normalized;
    }

    private static String tryStripMultilineOptions(
            String stem, String firstKey, Map<String, String> normalizedOptions) {
        String[] lines = stem.split("\\r?\\n", -1);
        if (lines.length < 2) {
            return null;
        }
        Pattern firstLinePattern = Pattern.compile(
                String.format(OPTION_LINE_PREFIX_TEMPLATE, Pattern.quote(firstKey)),
                Pattern.CASE_INSENSITIVE
        );

        for (int i = lines.length - 1; i >= 1; i--) {
            if (!firstLinePattern.matcher(lines[i]).find()) {
                continue;
            }
            String prefix = joinLines(lines, 0, i).trim();
            if (!StringUtils.hasText(prefix)) {
                continue;
            }
            String tail = joinLines(lines, i, lines.length);
            if (matchesStructuredOptions(tail, normalizedOptions)) {
                return prefix;
            }
        }
        return null;
    }

    private static String tryStripInlineOptions(
            String stem, String firstKey, Map<String, String> normalizedOptions) {
        Pattern inlinePattern = Pattern.compile(
                String.format(INLINE_OPTION_START_TEMPLATE, Pattern.quote(firstKey)),
                Pattern.CASE_INSENSITIVE
        );
        Matcher matcher = inlinePattern.matcher(stem);
        List<Integer> startPositions = new ArrayList<>();
        while (matcher.find()) {
            startPositions.add(matcher.start());
        }
        for (int i = startPositions.size() - 1; i >= 0; i--) {
            int pos = startPositions.get(i);
            String prefix = stem.substring(0, pos).trim();
            if (!StringUtils.hasText(prefix)) {
                continue;
            }
            String tail = stem.substring(pos);
            if (matchesStructuredOptions(tail, normalizedOptions)) {
                return prefix;
            }
        }
        return null;
    }

    /**
     * 校验候选尾部文本是否确实对应结构化选项列表，防止误删题干正文
     */
    private static boolean matchesStructuredOptions(String tail, Map<String, String> normalizedOptions) {
        String tailFp = EnumNormalizer.normalizeFingerprint(tail);
        if (!StringUtils.hasText(tailFp)) {
            return false;
        }
        int requiredMatches = Math.min(2, normalizedOptions.size());
        int matchedCount = 0;
        int matchedFpChars = 0;

        for (Map.Entry<String, String> entry : normalizedOptions.entrySet()) {
            Pattern tokenPattern = Pattern.compile(
                    String.format(OPTION_TOKEN_TEMPLATE, Pattern.quote(entry.getKey())),
                    Pattern.CASE_INSENSITIVE | Pattern.MULTILINE
            );
            if (tokenPattern.matcher(tail).find() && containsOptionContent(tailFp, entry.getValue())) {
                matchedCount++;
                matchedFpChars += entry.getValue().length() + 1;
            }
        }
        if (matchedCount < requiredMatches) {
            return false;
        }
        // 尾部文本绝大部分内容应来自这些选项，避免截断附带长段新问题的正文
        return tailFp.length() <= Math.max(matchedFpChars * 2, matchedFpChars + 24);
    }

    /**
     * 判断尾部指纹是否包含某个选项内容（兼容极少量 OCR 单字符纠偏差异，如 JAKI vs JAK1）
     */
    private static boolean containsOptionContent(String tailFp, String optionFp) {
        if (tailFp.contains(optionFp)) {
            return true;
        }
        if (optionFp.length() < 6) {
            return false;
        }
        int half = optionFp.length() / 2;
        String headSlice = optionFp.substring(0, half);
        String tailSlice = optionFp.substring(optionFp.length() - half);
        return tailFp.contains(headSlice) || tailFp.contains(tailSlice);
    }

    private static String joinLines(String[] lines, int startInclusive, int endExclusive) {
        StringBuilder sb = new StringBuilder();
        for (int i = startInclusive; i < endExclusive; i++) {
            if (i > startInclusive) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }

}
