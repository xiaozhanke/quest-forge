package com.xiaozhanke.questforge.service.llm;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 试卷 Markdown 智能切分器。
 *
 * <p>核心设计原则：
 * <ul>
 *     <li>彻底修复原 Python 版 {@code chunks[1:]} 导致单块无大题试卷整卷丢失的缺陷：单独提取头部元数据上下文，绝不丢弃任何正文分块；</li>
 *     <li>支持中文大题标题识别（如 {@code 一、}、{@code ## 二、}、{@code **三、...**}、{@code 第一部分} 等）；</li>
 *     <li>对超长章节按安全长度结合行/题边界切分并保留重叠上下文，且每个子块自动继承所属大题标题前缀。</li>
 * </ul>
 *
 * @author xiaozhanke
 */
@Component
public class MarkdownChunker {

    /**
     * 默认单块最大字符数
     */
    public static final int DEFAULT_MAX_CHUNK_CHARS = 6000;

    /**
     * 默认相邻子块重叠字符数
     */
    public static final int DEFAULT_OVERLAP_CHARS = 600;

    /**
     * 无大题或序言过长时提取的头部元数据摘要最大字符数
     */
    public static final int DEFAULT_HEADER_MAX_CHARS = 1200;

    /**
     * 识别大题章节标题的正则（支持 Markdown #、加粗 **、中文数字大题及“第一部分/第Ⅱ卷”等形式）
     */
    private static final Pattern SECTION_HEADER_PATTERN = Pattern.compile(
            "(?m)^[ \\t]*(?:#{1,6}[ \\t]+)?(?:\\*\\*|__)?("
                    + "(?:[一二三四五六七八九十百]+[、.．](?![一二三四五六七八九十百])[ \\t]*\\S[^\\n]*)"
                    + "|(?:第[一二三四五六七八九十百0-9ⅠⅡⅢ]+(?:部分|大题|节|卷)(?:[ \\t:：—\\-（(][^\\n]*)?)"
                    + ")(?:\\*\\*|__)?[ \\t]*$"
    );

    /**
     * 子块断点优先匹配小题开头行（如 "1."、"2、"、"（3）"）
     */
    private static final Pattern SUB_QUESTION_BOUNDARY_PATTERN = Pattern.compile(
            "\\n(?=(?:\\*\\*)?(?:\\d{1,3}[.、．]|[（(]\\d{1,3}[）)]|#{1,6}[ \\t]+))"
    );

    private final int maxChunkChars;
    private final int overlapChars;
    private final int headerMaxChars;

    /**
     * 使用默认分块参数的无参构造器
     */
    public MarkdownChunker() {
        this(DEFAULT_MAX_CHUNK_CHARS, DEFAULT_OVERLAP_CHARS, DEFAULT_HEADER_MAX_CHARS);
    }

    /**
     * 支持自定义分块长度、重叠窗口与头部摘要长度的构造器
     *
     * @param maxChunkChars  单块最大字符阈值
     * @param overlapChars   超长章节切分时的重叠字符数
     * @param headerMaxChars 头部元数据摘要最大长度
     */
    public MarkdownChunker(int maxChunkChars, int overlapChars, int headerMaxChars) {
        if (maxChunkChars < 200) {
            throw new IllegalArgumentException("maxChunkChars 不能小于 200");
        }
        if (overlapChars < 0 || overlapChars >= maxChunkChars / 2) {
            throw new IllegalArgumentException("overlapChars 必须位于 [0, maxChunkChars / 2) 区间内");
        }
        this.maxChunkChars = maxChunkChars;
        this.overlapChars = overlapChars;
        this.headerMaxChars = Math.max(200, headerMaxChars);
    }

    /**
     * 对试卷 Markdown 执行头部摘要提取与正文分块切分
     *
     * @param markdown 校对后的完整试卷 Markdown
     * @return 包含头部上下文与有序正文分块列表的切分方案
     */
    public ChunkPlan chunk(String markdown) {
        if (!StringUtils.hasText(markdown)) {
            return new ChunkPlan("", List.of());
        }

        String normalized = normalizeLineEndings(markdown).trim();
        List<SectionSpan> sections = detectSections(normalized);

        if (sections.isEmpty()) {
            // 无大题标题的短卷或单块长卷：取前 N 字作元数据上下文，全文整体送入正文切分，绝不丢题
            String headerContext = truncateHeader(normalized);
            List<MarkdownChunk> chunks = new ArrayList<>();
            splitSectionIntoChunks("", normalized, chunks);
            return new ChunkPlan(headerContext, chunks);
        }

        // 存在大题标题：首个大题之前的内容作为卷头摘要；若卷头为空则回退取全文前 N 字
        int firstSectionStart = sections.getFirst().startOffset();
        String preamble = normalized.substring(0, firstSectionStart).trim();
        String headerContext = StringUtils.hasText(preamble)
                ? truncateHeader(preamble)
                : truncateHeader(normalized);

        List<MarkdownChunk> chunks = new ArrayList<>();
        for (int i = 0; i < sections.size(); i++) {
            SectionSpan current = sections.get(i);
            int nextStart = (i + 1 < sections.size()) ? sections.get(i + 1).startOffset() : normalized.length();
            String sectionBody = normalized.substring(current.startOffset(), nextStart).trim();
            if (StringUtils.hasText(sectionBody)) {
                splitSectionIntoChunks(current.title(), sectionBody, chunks);
            }
        }
        return new ChunkPlan(headerContext, chunks);
    }

    /**
     * 扫描所有符合中文试卷大题规范的标题行
     */
    private List<SectionSpan> detectSections(String text) {
        List<SectionSpan> spans = new ArrayList<>();
        Matcher matcher = SECTION_HEADER_PATTERN.matcher(text);
        while (matcher.find()) {
            String rawTitle = matcher.group(1);
            String cleanTitle = cleanHeaderLine(rawTitle);
            spans.add(new SectionSpan(cleanTitle, matcher.start()));
        }
        return spans;
    }

    /**
     * 将单个章节按安全长度拆分为一个或多个分块，超长拆分时在后续子块自动保留标题前缀
     */
    private void splitSectionIntoChunks(String sectionTitle, String sectionText, List<MarkdownChunk> target) {
        if (sectionText.length() <= maxChunkChars) {
            target.add(new MarkdownChunk(target.size(), sectionTitle, sectionText, false));
            return;
        }

        String headerLinePrefix = extractFirstLineIfTitled(sectionTitle, sectionText);
        int textLen = sectionText.length();
        int cursor = 0;

        while (cursor < textLen) {
            boolean needPrefix = cursor > 0 && StringUtils.hasText(headerLinePrefix);
            int prefixReserve = needPrefix ? headerLinePrefix.length() + 1 : 0;
            int bodyBudget = Math.max(200, maxChunkChars - prefixReserve);
            int targetEnd = Math.min(textLen, cursor + bodyBudget);

            int end = (targetEnd >= textLen)
                    ? textLen
                    : findBestBreakPoint(sectionText, cursor, targetEnd);

            String slice = sectionText.substring(cursor, end).trim();
            if (StringUtils.hasText(slice)) {
                String content = needPrefix && !slice.startsWith(headerLinePrefix)
                        ? headerLinePrefix + "\n" + slice
                        : slice;
                target.add(new MarkdownChunk(target.size(), sectionTitle, content, true));
            }

            if (end >= textLen) {
                break;
            }
            cursor = computeNextCursor(sectionText, cursor, end);
        }
    }

    /**
     * 在 [cursor + 1/2 窗口, targetEnd] 区间内优先按段落、小题题号或换行边界寻找安全断点
     */
    private int findBestBreakPoint(String text, int cursor, int targetEnd) {
        int minBreak = cursor + Math.max(100, (targetEnd - cursor) / 2);

        int doubleNewline = text.lastIndexOf("\n\n", targetEnd);
        if (doubleNewline >= minBreak) {
            return doubleNewline;
        }

        Matcher subMatcher = SUB_QUESTION_BOUNDARY_PATTERN.matcher(text);
        int bestQuestionBoundary = -1;
        while (subMatcher.find()) {
            int pos = subMatcher.start();
            if (pos > targetEnd) {
                break;
            }
            if (pos >= minBreak) {
                bestQuestionBoundary = pos;
            }
        }
        if (bestQuestionBoundary >= minBreak) {
            return bestQuestionBoundary;
        }

        int singleNewline = text.lastIndexOf('\n', targetEnd);
        if (singleNewline >= minBreak) {
            return singleNewline;
        }
        return targetEnd;
    }

    /**
     * 计算带重叠的下一子块起点，尽量对齐到换行符之后并保证游标严格前移
     */
    private int computeNextCursor(String text, int currentCursor, int currentEnd) {
        if (overlapChars <= 0) {
            return skipLeadingNewlines(text, currentEnd);
        }
        int candidate = currentEnd - overlapChars;
        if (candidate <= currentCursor) {
            return skipLeadingNewlines(text, currentEnd);
        }
        int lineBreak = text.indexOf('\n', candidate);
        if (lineBreak > candidate && lineBreak < currentEnd) {
            int aligned = skipLeadingNewlines(text, lineBreak + 1);
            if (aligned > currentCursor && aligned < currentEnd) {
                return aligned;
            }
        }
        return candidate;
    }

    private int skipLeadingNewlines(String text, int index) {
        int pos = index;
        while (pos < text.length() && text.charAt(pos) == '\n') {
            pos++;
        }
        return pos;
    }

    private String extractFirstLineIfTitled(String sectionTitle, String sectionText) {
        if (!StringUtils.hasText(sectionTitle)) {
            return "";
        }
        int newline = sectionText.indexOf('\n');
        return newline > 0 ? sectionText.substring(0, newline).trim() : sectionTitle;
    }

    private String cleanHeaderLine(String rawTitle) {
        return rawTitle == null ? "" : rawTitle.replace("**", "").replace("__", "").trim();
    }

    private String truncateHeader(String text) {
        if (text.length() <= headerMaxChars) {
            return text;
        }
        return text.substring(0, headerMaxChars);
    }

    private String normalizeLineEndings(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    /**
     * 内部大题边界定位记录
     */
    private record SectionSpan(String title, int startOffset) {
    }

    /**
     * Markdown 切分计划
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChunkPlan {
        /**
         * 试卷头部摘要（用于提取试卷元数据）
         */
        private String headerContext;

        /**
         * 有序正文分块列表
         */
        private List<MarkdownChunk> chunks;
    }

    /**
     * 单个 Markdown 正文分块
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MarkdownChunk {
        /**
         * 分块序号（从 0 开始）
         */
        private int index;

        /**
         * 所属大题标题（无大题时为空字符串）
         */
        private String sectionTitle;

        /**
         * 分块正文内容
         */
        private String content;

        /**
         * 是否为超长章节拆分后的子块
         */
        private boolean subChunk;
    }
}
