package com.xiaozhanke.questforge.service.llm;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Semester;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.enums.ThinkingLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * LLM 结构化拆题与多维标注输出模型。
 *
 * <p>同时覆盖常规分题型试卷与上海学业水平考试“真实情境综合大题 + 多题型混排”场景。
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StructuredPaperResult {

    /**
     * 试卷头部元数据
     */
    @Builder.Default
    private PaperMetadata metadata = new PaperMetadata();

    /**
     * 有序内容流（包含大题栏目、情境题组与独立题）
     */
    @Builder.Default
    private List<StructuredItem> items = new ArrayList<>();

    /**
     * 内容流节点类型
     */
    public enum ItemType {
        /**
         * 试卷大题栏目
         */
        SECTION,
        /**
         * 真实情境综合题组（母题材料 + 多道递进子题）
         */
        QUESTION_GROUP,
        /**
         * 独立题
         */
        STANDALONE_QUESTION
    }

    /**
     * 试卷元数据
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PaperMetadata {
        private String title;
        private String year;
        private String region;
        private Subject subject;
        private Grade grade;
        private Semester semester;
        private BigDecimal fullScore;
        private Integer duration;
        /**
         * 试卷类型（含真题、模拟考、一模/二模/三模、合格性考试、等级性考试等）
         */
        private PaperType paperType;

        /**
         * 卷首“考生注意 / 注意事项”等考试说明（可选，按行分隔）
         */
        private String examNotice;
    }

    /**
     * 试卷有序内容流条目
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StructuredItem {

        /**
         * 节点类型
         */
        private ItemType itemType;

        // --- SECTION 栏目字段 ---

        /**
         * 大题名称（如“一、选择题”）
         */
        private String name;

        /**
         * 大题说明与分值提示
         */
        private String description;

        // --- QUESTION_GROUP 情境题组字段 ---

        /**
         * 情境主题名称（如“高寒草甸生态调控”）
         */
        private String title;

        /**
         * 共享背景材料（Markdown + LaTeX）
         */
        private String sharedMaterial;

        /**
         * 情境类型（PURE_DISCIPLINE / PERSONAL_LIFE / SOCIAL_PRODUCTION / ACADEMIC_FRONTIER）
         */
        private String contextType;

        /**
         * 题组下递进子题列表
         */
        private List<StructuredQuestion> subQuestions;

        // --- STANDALONE_QUESTION 独立题载体 ---

        /**
         * 独立题完整属性（JSON 序列化时展平到同级字段，Java 层与题组子题同构复用）
         */
        @JsonUnwrapped
        private StructuredQuestion question;

        /**
         * 创建试卷大题栏目节点
         */
        public static StructuredItem section(String name, String description) {
            return StructuredItem.builder()
                    .itemType(ItemType.SECTION)
                    .name(name)
                    .description(description)
                    .build();
        }

        /**
         * 创建情境题组节点
         */
        public static StructuredItem questionGroup(
                String title,
                String sharedMaterial,
                String contextType,
                List<StructuredQuestion> subQuestions) {
            return StructuredItem.builder()
                    .itemType(ItemType.QUESTION_GROUP)
                    .title(title)
                    .sharedMaterial(sharedMaterial)
                    .contextType(contextType)
                    .subQuestions(subQuestions == null ? new ArrayList<>() : subQuestions)
                    .build();
        }

        /**
         * 创建独立题节点
         */
        public static StructuredItem standaloneQuestion(String contextType, StructuredQuestion question) {
            return StructuredItem.builder()
                    .itemType(ItemType.STANDALONE_QUESTION)
                    .contextType(contextType)
                    .question(question)
                    .build();
        }
    }

    /**
     * 题目结构化载体（同时用于题组子题与独立题）
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StructuredQuestion {

        /**
         * 阶段性局部补充材料（仅子题在推进过程中新增实验数据或图表时使用）
         */
        private String localMaterial;

        /**
         * 卷面题号或子问编号（如 "1"、"(1)"、"（2）"）
         */
        private String questionNo;

        /**
         * 题型枚举（含 NUMBER_SELECTION 编号选填）
         */
        private QuestionType questionType;

        /**
         * 题干（Markdown + LaTeX，保留填空下划线 ______）
         */
        private String stem;

        /**
         * 选项列表（content 已剥离 A./B. 前缀）
         */
        @Builder.Default
        private List<QuestionOption> options = new ArrayList<>();

        /**
         * 标准参考答案
         */
        private String answer;

        /**
         * 分步采分点列表（用于主观题与开放探究题评分标准）
         */
        @Builder.Default
        private List<ScoringPoint> scoringRubric = new ArrayList<>();

        /**
         * 试题解析
         */
        private String analysis;

        /**
         * 题目分值
         */
        private BigDecimal score;

        /**
         * 预估难度系数 P 值（0.00 ~ 1.00，越大越容易）
         */
        private BigDecimal difficultyValue;

        /**
         * 难度等级（EASY / MEDIUM / HARD）
         */
        private DifficultyLevel difficultyLevel;

        /**
         * 认知水平（REMEMBER / UNDERSTAND / APPLY / ANALYZE）
         */
        private CognitiveLevel cognitiveLevel;

        /**
         * 思维层级（LEVEL_1 / LEVEL_2 / LEVEL_3）
         */
        private ThinkingLevel thinkingLevel;

        /**
         * 学科核心素养标签列表
         */
        @Builder.Default
        private List<String> coreCompetencies = new ArrayList<>();

        /**
         * 匹配的知识点名称列表
         */
        @Builder.Default
        private List<String> knowledgePointNames = new ArrayList<>();
    }

    /**
     * 选择题选项
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QuestionOption {
        /**
         * 选项标识（如 A、B、C、D）
         */
        private String key;

        /**
         * 选项正文（不含前缀编号）
         */
        private String content;
    }

    /**
     * 主观题分步采分点
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ScoringPoint {
        /**
         * 采分点得分要点描述
         */
        private String point;

        /**
         * 该采分点分值
         */
        private BigDecimal score;
    }
}
