package com.xiaozhanke.questforge.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * LLM 输出 JSON 清洗与截断自动修复工具。
 *
 * <p>用于处理大模型输出中常见的 Markdown 代码块围栏、前后多余说明文本，
 * 以及因输出达到 Token 上限被截断的 JSON，尽量挽回已完整输出的前置题目与题组子题节点。
 *
 * @author xiaozhanke
 */
@Slf4j
public final class JsonRepairUtils {

    /**
     * 匹配 Markdown 代码块围栏头部（如 ```json 或 ```）
     */
    private static final Pattern FENCE_HEADER_PATTERN = Pattern.compile("^\\s*```(?:json|JSON)?\\s*\\n?");

    /**
     * 匹配 Markdown 代码块围栏尾部
     */
    private static final Pattern FENCE_FOOTER_PATTERN = Pattern.compile("\\n?```\\s*$");

    private JsonRepairUtils() {
    }

    /**
     * 清洗 LLM 返回的原始文本并解析为 JSON 树；若发生截断则尝试自动修复后重解析。
     *
     * @param rawText      模型原始返回内容
     * @param objectMapper Jackson 解析器
     * @return 解析后的 JSON 节点（解析完全失败时返回空对象节点）
     */
    public static JsonNode parseWithRepair(String rawText, ObjectMapper objectMapper) {
        String cleaned = stripMarkdownFences(rawText);
        if (!StringUtils.hasText(cleaned)) {
            return objectMapper.createObjectNode();
        }

        try {
            return objectMapper.readTree(cleaned);
        } catch (JsonProcessingException initialEx) {
            log.warn("LLM 返回 JSON 首次解析失败，尝试执行截断修复: {}", initialEx.getOriginalMessage());
            String repaired = repairTruncatedJson(cleaned);
            if (StringUtils.hasText(repaired)) {
                try {
                    return objectMapper.readTree(repaired);
                } catch (JsonProcessingException repairEx) {
                    log.warn("JSON 截断修复后仍无法解析，降级返回空节点: {}", repairEx.getOriginalMessage());
                }
            }
            return objectMapper.createObjectNode();
        }
    }

    /**
     * 剥离 Markdown 代码块围栏与首尾多余非 JSON 说明文本
     *
     * @param rawText 原始文本
     * @return 清洗后的 JSON 候选字符串
     */
    public static String stripMarkdownFences(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return "";
        }
        String text = rawText.trim();
        Matcher headerMatcher = FENCE_HEADER_PATTERN.matcher(text);
        if (headerMatcher.find()) {
            text = text.substring(headerMatcher.end());
        }
        Matcher footerMatcher = FENCE_FOOTER_PATTERN.matcher(text);
        if (footerMatcher.find()) {
            text = text.substring(0, footerMatcher.start());
        }
        text = text.trim();

        int firstBrace = text.indexOf('{');
        int firstBracket = text.indexOf('[');
        int start = resolveJsonStart(firstBrace, firstBracket);
        if (start > 0) {
            text = text.substring(start);
        } else if (start < 0) {
            return "";
        }
        return text.trim();
    }

    /**
     * 对截断的 JSON 字符串执行状态机扫描，回溯到最近一个完整边界并补齐闭合括号
     *
     * @param jsonText 截断的 JSON 字符串
     * @return 修复后可尝试解析的 JSON 字符串
     */
    public static String repairTruncatedJson(String jsonText) {
        if (!StringUtils.hasText(jsonText)) {
            return "{}";
        }
        String text = jsonText.trim();
        Deque<Character> stack = new ArrayDeque<>();
        boolean inString = false;
        boolean escaped = false;

        int lastSafeEnd = -1;
        List<Character> lastSafeStack = List.of();

        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (ch == '\\') {
                    escaped = true;
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }

            if (ch == '"') {
                inString = true;
            } else if (ch == '{' || ch == '[') {
                stack.push(ch);
            } else if (ch == '}' || ch == ']') {
                if (isMatchingClose(stack, ch)) {
                    stack.pop();
                    lastSafeEnd = i + 1;
                    lastSafeStack = new ArrayList<>(stack);
                }
            } else if (ch == ',' && shouldRecordCommaBoundary(stack)) {
                // 仅在数组元素边界或根对象字段边界记录断点，避免切出缺字段的半残内嵌对象
                lastSafeEnd = i;
                lastSafeStack = new ArrayList<>(stack);
            }
        }

        if (lastSafeEnd <= 0) {
            return "{}";
        }

        StringBuilder repaired = new StringBuilder(text.substring(0, lastSafeEnd));
        // lastSafeStack 从栈顶到栈底对应由内向外的未闭合括号，依次追加对应闭合符
        for (Character open : lastSafeStack) {
            repaired.append(open == '{' ? '}' : ']');
        }
        return repaired.toString();
    }

    private static int resolveJsonStart(int firstBrace, int firstBracket) {
        if (firstBrace < 0) {
            return firstBracket;
        }
        if (firstBracket < 0) {
            return firstBrace;
        }
        return Math.min(firstBrace, firstBracket);
    }

    private static boolean shouldRecordCommaBoundary(Deque<Character> stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.peek() == '[' || stack.size() == 1;
    }

    private static boolean isMatchingClose(Deque<Character> stack, char closeChar) {
        if (stack.isEmpty()) {
            return false;
        }
        char top = stack.peek();
        return (closeChar == '}' && top == '{') || (closeChar == ']' && top == '[');
    }
}
