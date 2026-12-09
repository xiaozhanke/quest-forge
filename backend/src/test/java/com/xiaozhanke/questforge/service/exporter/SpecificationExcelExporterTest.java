package com.xiaozhanke.questforge.service.exporter;

import com.xiaozhanke.questforge.model.vo.SpecificationTableVO.DimensionStatVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO.SectionSummaryVO;
import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.ContextType;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.enums.ThinkingLevel;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import com.xiaozhanke.questforge.model.vo.SpecificationRowVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;

/**
 * {@link SpecificationExcelExporter} 多维细目表 Excel 导出单元测试
 *
 * @author xiaozhanke
 */
class SpecificationExcelExporterTest {

    private final SpecificationExcelExporter exporter = new SpecificationExcelExporter();

    @Test
    void 导出上海教研室格式多维细目表包含双Sheet与完整统计数据() throws Exception {
        SpecificationRowVO row1 = SpecificationRowVO.builder()
                .itemId(101L)
                .sectionName("一、选择题")
                .displayNo("1")
                .itemType(PaperItemType.STANDALONE)
                .questionId(1001L)
                .questionType(QuestionType.SINGLE_CHOICE)
                .questionTypeLabel("单选题")
                .score(new BigDecimal("2"))
                .difficultyValue(new BigDecimal("0.85"))
                .difficultyLevel(DifficultyLevel.EASY)
                .difficultyLevelLabel("容易题")
                .cognitiveLevel(CognitiveLevel.REMEMBER)
                .cognitiveLevelLabel("A 知道/识记")
                .thinkingLevel(ThinkingLevel.LEVEL_1)
                .thinkingLevelLabel("形象思维与操作思维")
                .contextType(ContextType.PURE_DISCIPLINE)
                .contextTypeLabel("纯学科情境")
                .coreCompetencies(List.of("生命观念"))
                .knowledgePoints(List.of("物质跨膜运输方式与实例"))
                .stemPreview("细胞膜的选择透过性主要取决于...")
                .build();

        SpecificationRowVO row2 = SpecificationRowVO.builder()
                .itemId(102L)
                .sectionName("二、综合分析题")
                .displayNo("2(1)")
                .itemType(PaperItemType.GROUP)
                .groupTitle("高寒草甸生态调控")
                .questionId(1002L)
                .questionType(QuestionType.NUMBER_SELECTION)
                .questionTypeLabel("编号选填")
                .score(new BigDecimal("4"))
                .difficultyValue(new BigDecimal("0.60"))
                .difficultyLevel(DifficultyLevel.MEDIUM)
                .difficultyLevelLabel("中等题")
                .cognitiveLevel(CognitiveLevel.ANALYZE)
                .cognitiveLevelLabel("D 综合运用/分析评价")
                .thinkingLevel(ThinkingLevel.LEVEL_3)
                .thinkingLevelLabel("创造性思维与系统思维")
                .contextType(ContextType.SOCIAL_PRODUCTION)
                .contextTypeLabel("社会生产情境")
                .coreCompetencies(List.of("科学探究", "社会责任"))
                .knowledgePoints(List.of("生态系统能量流动、物质循环与生态调控"))
                .stemPreview("围栏封育后物种丰富度变化对应编号为...")
                .build();

        SpecificationTableVO table = SpecificationTableVO.builder()
                .paperId(1L)
                .paperTitle("2026年上海市高中生物学等级考模拟卷")
                .subject(Subject.BIOLOGY)
                .paperType(PaperType.GRADING_EXAM)
                .targetFullScore(new BigDecimal("6"))
                .actualTotalScore(new BigDecimal("6"))
                .scoreClosedLoop(true)
                .duration(60)
                .totalItemCount(2)
                .totalQuestionCount(2)
                .estimatedDifficultyP(new BigDecimal("0.68"))
                .sectionSummaries(List.of(
                        SectionSummaryVO.builder().sectionName("一、选择题").questionCount(1)
                                .totalScore(new BigDecimal("2")).build(),
                        SectionSummaryVO.builder().sectionName("二、综合分析题").questionCount(1)
                                .totalScore(new BigDecimal("4")).build()
                ))
                .difficultyStats(List.of(
                        DimensionStatVO.builder().code("EASY").label("容易题").questionCount(1)
                                .score(new BigDecimal("2")).actualRatio(new BigDecimal("33.3"))
                                .targetRatio(new BigDecimal("70")).build()
                ))
                .cognitiveStats(List.of())
                .thinkingStats(List.of())
                .contextStats(List.of())
                .competencyStats(List.of())
                .knowledgePointStats(List.of())
                .rows(List.of(row1, row2))
                .alerts(List.of())
                .build();

        byte[] bytes = exporter.exportExcel(table);
        assertThat(bytes).isNotEmpty();

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(2);

            Sheet detailSheet = workbook.getSheet("逐题细目表");
            assertThat(detailSheet).isNotNull();
            assertThat(detailSheet.getRow(0).getCell(0).getStringCellValue())
                    .contains("2026年上海市高中生物学等级考模拟卷");
            assertThat(detailSheet.getRow(2).getCell(0).getStringCellValue()).isEqualTo("题号");
            assertThat(detailSheet.getRow(3).getCell(10).getStringCellValue()).isEqualTo("生命观念");
            assertThat(detailSheet.getRow(4).getCell(3).getStringCellValue()).isEqualTo("高寒草甸生态调控");
            assertThat(detailSheet.getRow(5).getCell(0).getStringCellValue()).isEqualTo("合计");
            assertThat(detailSheet.getRow(5).getCell(6).getStringCellValue()).isEqualTo("总分已闭环");

            Sheet summarySheet = workbook.getSheet("全卷维度汇总");
            assertThat(summarySheet).isNotNull();
            assertThat(summarySheet.getRow(0).getCell(0).getStringCellValue()).contains("全卷维度统计");
            assertThat(summarySheet.getRow(2).getCell(0).getStringCellValue()).contains("全卷核心指标概览");
        }
    }

}
