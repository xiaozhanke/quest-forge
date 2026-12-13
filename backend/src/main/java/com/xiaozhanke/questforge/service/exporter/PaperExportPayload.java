package com.xiaozhanke.questforge.service.exporter;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Doc Worker 试卷 Word 导出请求载荷
 * <p>字段契约严格对齐 Doc Worker {@code POST /api/v1/export/paper} 接口规范。</p>
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaperExportPayload {

    /**
     * 导出模式："paper"（规范试卷）或 "answer"（参考答案与采分点评分标准）
     */
    private String mode;

    /**
     * 输出文档格式："pdf"（默认推荐）或 "docx"
     */
    private String outputFormat;

    /**
     * 试卷主标题
     */
    private String title;

    /**
     * 副标题（如考试时间与满分说明）
     */
    private String subtitle;

    /**
     * 页眉补充考试信息
     */
    private String examInfo;

    /**
     * 卷首考生注意 / 考试说明（可选，多行文本）
     */
    private String examNotice;

    /**
     * 有序大题栏目列表
     */
    @Builder.Default
    private List<ExportSection> sections = new ArrayList<>();

    /**
     * 内嵌图片 Base64 字典（Key 为 /api/files/{id}，Value 为 data URI 或 Base64 字符串）
     */
    @Builder.Default
    private Map<String, String> images = new LinkedHashMap<>();

    /**
     * 大题栏目导出模型
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExportSection {
        private String name;
        private String description;
        @Builder.Default
        private List<ExportItem> items = new ArrayList<>();
    }

    /**
     * 编排项导出模型（独立题或情境题组）
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExportItem {
        private String itemType;
        private String displayNo;
        private BigDecimal score;
        private String title;
        private String sharedMaterial;
        private ExportQuestion question;
        @Builder.Default
        private List<ExportQuestion> subQuestions = new ArrayList<>();
    }

    /**
     * 题目导出模型
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExportQuestion {
        private String questionNo;
        private String questionType;
        private String localMaterial;
        private String stem;
        @Builder.Default
        private List<ExportOption> options = new ArrayList<>();
        private String answer;
        @Builder.Default
        private List<ExportScoringPoint> scoringRubric = new ArrayList<>();
        private String analysis;
        private BigDecimal score;
    }

    /**
     * 选择题选项模型
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExportOption {
        private String key;
        private String content;
    }

    /**
     * 主观题分步采分点模型
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExportScoringPoint {
        private String point;
        private BigDecimal score;
        private String note;
    }

}
