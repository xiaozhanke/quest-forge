package com.xiaozhanke.questforge.model.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * AI 服务回调结果 DTO
 * 对应 Python 端的 PaperAnalysisResult
 *
 * @author xiaozhanke
 */
@Data
public class AiAnalysisResultDTO {

    private AiPaperMetadataDTO metadata;

    /**
     * 内容流 (包含章节和题目)
     */
    private List<AiContentItemDTO> contentStream;

    @Data
    public static class AiPaperMetadataDTO {
        private String title;
        private String year;
        private String region;
        private String subject;
        private String grade;
        private BigDecimal fullScore;
        private Integer duration;
        private String semester;
    }

    @Data
    public static class AiContentItemDTO {
        /**
         * 类型: SECTION 或 QUESTION
         */
        private String type;

        // --- SECTION 字段 ---
        private String name;
        private String material;

        // --- QUESTION 字段 ---
        private String questionNo;
        private String questionType;
        private String stem;
        private String options;
        private String answer;
        private String analysis;
        private BigDecimal score;
        private BigDecimal difficultyValue;
    }
}
