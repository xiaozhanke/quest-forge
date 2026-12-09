package com.xiaozhanke.questforge.util;

import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Semester;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.enums.ThinkingLevel;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 结构化结果清洗、枚举容错解析与选项格式规范化工具。
 *
 * @author xiaozhanke
 */
public final class EnumNormalizer {

    /**
     * 匹配选项内容前多余的编号前缀，如 "A."、"A、"、"A．"、"(A)"、"（A）"、"[A]"、"A)"、"A "
     */
    private static final Pattern OPTION_PREFIX_PATTERN = Pattern.compile(
            "^(?:[（(\\[]\\s*[A-Za-z]\\s*[）)\\]]\\s*|[A-Za-z][\\.．、:：)）]\\s*|[A-Za-z]\\s+)"
    );

    /**
     * 规范化文本指纹时剥离空白和常见标点
     */
    private static final Pattern FINGERPRINT_STRIP_PATTERN = Pattern.compile("[\\s\\p{Punct}，。、；：？！（）【】]+");

    private static final Set<String> VALID_CONTEXT_TYPES = Set.of(
            "PURE_DISCIPLINE", "PERSONAL_LIFE", "SOCIAL_PRODUCTION", "ACADEMIC_FRONTIER"
    );

    private EnumNormalizer() {
    }

    /**
     * 清洗选项内容前缀（如 "A. 细胞膜" -> "细胞膜"），避免误伤 "ATP"、"DNA" 等英文缩写词
     */
    public static String cleanOptionContent(String rawContent) {
        if (!StringUtils.hasText(rawContent)) {
            return "";
        }
        String trimmed = rawContent.trim();
        return OPTION_PREFIX_PATTERN.matcher(trimmed).replaceFirst("").trim();
    }

    /**
     * 生成用于跨块去重的标准化指纹
     */
    public static String normalizeFingerprint(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return FINGERPRINT_STRIP_PATTERN.matcher(text.trim().toLowerCase(Locale.ROOT)).replaceAll("");
    }

    /**
     * 容错解析题型枚举，支持常见中英文别名；未知且无选项时回退为 {@link QuestionType#ESSAY}
     */
    public static QuestionType parseQuestionType(String raw, boolean hasOptions) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return hasOptions ? QuestionType.SINGLE_CHOICE : QuestionType.ESSAY;
        }
        return switch (key) {
            case "SINGLE_CHOICE", "SINGLE", "单选题", "单选" -> QuestionType.SINGLE_CHOICE;
            case "MULTIPLE_CHOICE", "MULTIPLE", "MULTI", "多选题", "多选", "不定项选择", "不定项" ->
                    QuestionType.MULTIPLE_CHOICE;
            case "TRUE_FALSE", "JUDGE", "判断题", "判断" -> QuestionType.TRUE_FALSE;
            case "FILL_IN_THE_BLANK", "FILL_BLANK", "BLANK", "填空题", "填空" -> QuestionType.FILL_IN_THE_BLANK;
            case "NUMBER_SELECTION", "编号选填", "编号选择", "选填题", "选填" -> QuestionType.NUMBER_SELECTION;
            case "ESSAY", "SHORT_ANSWER", "OPEN", "简答题", "问答题", "解答题", "实验探究", "计算题", "综合题" ->
                    QuestionType.ESSAY;
            case "COMPOSITE", "GROUP", "复合题", "题组" -> QuestionType.COMPOSITE;
            default -> hasOptions ? QuestionType.SINGLE_CHOICE : QuestionType.ESSAY;
        };
    }

    /**
     * 规范化难度系数 P 值至 [0.00, 1.00] 区间；若模型误输出百分比数值则自动换算
     */
    public static BigDecimal normalizeDifficultyValue(BigDecimal raw) {
        if (raw == null) {
            return null;
        }
        BigDecimal value = raw;
        if (value.compareTo(BigDecimal.ONE) > 0 && value.compareTo(BigDecimal.valueOf(100)) <= 0) {
            value = value.divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        }
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            return null;
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 容错解析难度等级；若原始文本非法或缺失，结合 P 值按上海标准区间推导
     */
    public static DifficultyLevel parseDifficultyLevel(String raw, BigDecimal difficultyValue) {
        String key = normalizeKey(raw);
        if (StringUtils.hasText(key)) {
            switch (key) {
                case "EASY", "容易", "容易题", "简单" -> {
                    return DifficultyLevel.EASY;
                }
                case "MEDIUM", "中等", "中等题", "中档", "适中" -> {
                    return DifficultyLevel.MEDIUM;
                }
                case "HARD", "较难", "较难题", "困难", "难" -> {
                    return DifficultyLevel.HARD;
                }
                default -> {
                    // 非法枚举字符串时尝试依据 P 值推导
                }
            }
        }
        if (difficultyValue == null) {
            return null;
        }
        if (difficultyValue.compareTo(new BigDecimal("0.75")) >= 0) {
            return DifficultyLevel.EASY;
        }
        if (difficultyValue.compareTo(new BigDecimal("0.45")) <= 0) {
            return DifficultyLevel.HARD;
        }
        return DifficultyLevel.MEDIUM;
    }

    /**
     * 容错解析认知水平（支持枚举名及上海 A/B/C/D 标准代码）
     */
    public static CognitiveLevel parseCognitiveLevel(String raw) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return null;
        }
        return switch (key) {
            case "REMEMBER", "A", "A级", "识记", "知道", "了解" -> CognitiveLevel.REMEMBER;
            case "UNDERSTAND", "B", "B级", "理解" -> CognitiveLevel.UNDERSTAND;
            case "APPLY", "C", "C级", "掌握", "应用", "简单应用" -> CognitiveLevel.APPLY;
            case "ANALYZE", "D", "D级", "综合运用", "综合应用", "分析评价", "探究" -> CognitiveLevel.ANALYZE;
            default -> null;
        };
    }

    /**
     * 容错解析思维层级
     */
    public static ThinkingLevel parseThinkingLevel(String raw) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return null;
        }
        return switch (key) {
            case "LEVEL_1", "LEVEL1", "L1", "1", "低阶", "低阶思维" -> ThinkingLevel.LEVEL_1;
            case "LEVEL_2", "LEVEL2", "L2", "2", "中阶", "中阶思维" -> ThinkingLevel.LEVEL_2;
            case "LEVEL_3", "LEVEL3", "L3", "3", "高阶", "高阶思维" -> ThinkingLevel.LEVEL_3;
            default -> null;
        };
    }

    /**
     * 容错解析学科枚举
     */
    public static Subject parseSubject(String raw, Subject fallback) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return fallback;
        }
        for (Subject subject : Subject.values()) {
            if (subject.name().equals(key) || subject.getDescription().equals(raw.trim())) {
                return subject;
            }
        }
        if ("生物学".equals(raw.trim())) {
            return Subject.BIOLOGY;
        }
        if ("思想政治".equals(raw.trim())) {
            return Subject.POLITICS;
        }
        return fallback;
    }

    /**
     * 容错解析年级枚举
     */
    public static Grade parseGrade(String raw) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return null;
        }
        return switch (key) {
            case "GRADE_10", "GRADE10", "高一", "十年级" -> Grade.GRADE_10;
            case "GRADE_11", "GRADE11", "高二", "十一年级" -> Grade.GRADE_11;
            case "GRADE_12", "GRADE12", "高三", "十二年级" -> Grade.GRADE_12;
            default -> null;
        };
    }

    /**
     * 容错解析学期枚举
     */
    public static Semester parseSemester(String raw) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return null;
        }
        return switch (key) {
            case "FIRST", "第一学期", "上学期", "上" -> Semester.FIRST;
            case "SECOND", "第二学期", "下学期", "下" -> Semester.SECOND;
            default -> null;
        };
    }

    /**
     * 规范化情境类型字符串
     */
    public static String parseContextType(String raw) {
        String key = normalizeKey(raw);
        if (VALID_CONTEXT_TYPES.contains(key)) {
            return key;
        }
        return switch (key) {
            case "纯学科", "纯学科情境" -> "PURE_DISCIPLINE";
            case "个人生活", "个人生活情境" -> "PERSONAL_LIFE";
            case "社会生产", "社会生产情境" -> "SOCIAL_PRODUCTION";
            case "学术科研", "学术科研前沿", "前沿科研" -> "ACADEMIC_FRONTIER";
            default -> null;
        };
    }

    /**
     * 规范化试卷类型枚举（兼容中英文与常见别称）
     */
    public static PaperType parsePaperType(String raw) {
        String key = normalizeKey(raw);
        if (!StringUtils.hasText(key)) {
            return null;
        }
        try {
            return PaperType.valueOf(key);
        } catch (IllegalArgumentException ignored) {
            // 兜底匹配常见中文别称与旧键名
        }
        return switch (key) {
            case "真题", "高考真题", "中考真题" -> PaperType.REAL;
            case "模考", "模拟考", "模拟考试", "MOCK_EXAM", "质量监控" -> PaperType.MOCK;
            case "一模", "一模考试", "第一次模拟考试" -> PaperType.MOCK_1;
            case "二模", "二模考试", "第二次模拟考试" -> PaperType.MOCK_2;
            case "三模", "三模考试", "第三次模拟考试" -> PaperType.MOCK_3;
            case "联考" -> PaperType.JOINT;
            case "期末", "期末考试" -> PaperType.FINAL;
            case "期中", "期中考试" -> PaperType.MIDTERM;
            case "月考" -> PaperType.MONTHLY;
            case "单元测试", "单元测验" -> PaperType.UNIT;
            case "同步", "同步练习" -> PaperType.SYNC;
            case "学业考试", "学业水平考试" -> PaperType.ACADEMIC;
            case "开学考", "摸底考" -> PaperType.START;
            case "合格考", "合格性考试" -> PaperType.QUALIFYING_EXAM;
            case "等级考", "等级性考试" -> PaperType.GRADING_EXAM;
            default -> null;
        };
    }

    private static String normalizeKey(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.trim()
                .replace('-', '_')
                .replace(' ', '_')
                .toUpperCase(Locale.ROOT);
    }
}
