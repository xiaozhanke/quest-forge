package com.xiaozhanke.questforge.service.exporter;

import com.xiaozhanke.questforge.model.vo.SpecificationTableVO.DimensionStatVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO.SectionSummaryVO;
import com.xiaozhanke.questforge.exception.BusinessException;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import com.xiaozhanke.questforge.model.vo.SpecificationAlertVO;
import com.xiaozhanke.questforge.model.vo.SpecificationRowVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;

/**
 * 上海教研室格式命题多维细目表 Excel 导出器
 * <p>使用 Apache POI XSSFWorkbook 输出“逐题细目表”和“全卷维度汇总”两个 Sheet。</p>
 *
 * @author xiaozhanke
 */
@Component
public class SpecificationExcelExporter {

    private static final String[] ROW_HEADERS = {
            "题号", "大题栏目", "题型", "情境主题", "分值",
            "预估P值", "难度等级", "认知水平", "思维层级", "情境类型",
            "学科核心素养", "考查知识点", "题干摘要"
    };

    private static final int[] ROW_COLUMN_WIDTHS = {
            10, 18, 12, 22, 10,
            10, 12, 18, 18, 16,
            24, 30, 40
    };

    /**
     * 将多维细目表结果导出为标准 .xlsx 字节流
     *
     * @param table 多维细目表视图
     * @return Excel 文件字节数组
     */
    public byte[] exportExcel(SpecificationTableVO table) {
        if (table == null) {
            throw new BusinessException("细目表导出失败：数据不能为空");
        }
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ExportStyles styles = new ExportStyles(workbook);
            buildDetailSheet(workbook, styles, table);
            buildSummarySheet(workbook, styles, table);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new BusinessException("生成多维细目表 Excel 文件失败", ex);
        }
    }

    /**
     * 构建第一个工作表“逐题细目表”：写入试卷标题、汇总元信息、逐题多维明细及末尾合计行
     */
    private void buildDetailSheet(Workbook workbook, ExportStyles styles, SpecificationTableVO table) {
        Sheet sheet = workbook.createSheet("逐题细目表");
        int lastCol = ROW_HEADERS.length - 1;

        Row titleRow = sheet.createRow(0);
        titleRow.setHeightInPoints(28);
        Cell titleCell = titleRow.createCell(0);
        String paperTitle = StringUtils.hasText(table.getPaperTitle()) ? table.getPaperTitle() : "未命名试卷";
        titleCell.setCellValue(paperTitle + " — 命题多维细目表");
        titleCell.setCellStyle(styles.titleStyle);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, lastCol));

        Row metaRow = sheet.createRow(1);
        metaRow.setHeightInPoints(22);
        Cell metaCell = metaRow.createCell(0);
        metaCell.setCellValue(buildMetaSummaryText(table));
        metaCell.setCellStyle(styles.metaStyle);
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, lastCol));

        Row headerRow = sheet.createRow(2);
        headerRow.setHeightInPoints(24);
        for (int col = 0; col < ROW_HEADERS.length; col++) {
            Cell cell = headerRow.createCell(col);
            cell.setCellValue(ROW_HEADERS[col]);
            cell.setCellStyle(styles.headerStyle);
        }

        int rowIndex = 3;
        List<SpecificationRowVO> rows = table.getRows() != null ? table.getRows() : List.of();
        for (SpecificationRowVO item : rows) {
            Row row = sheet.createRow(rowIndex++);
            writeDetailRow(row, item, styles);
        }

        Row totalRow = sheet.createRow(rowIndex);
        totalRow.setHeightInPoints(22);
        writeTotalRow(totalRow, table, styles);

        for (int col = 0; col < ROW_COLUMN_WIDTHS.length; col++) {
            sheet.setColumnWidth(col, ROW_COLUMN_WIDTHS[col] * 256);
        }
        sheet.createFreezePane(0, 3);
    }

    private void writeDetailRow(Row row, SpecificationRowVO item, ExportStyles styles) {
        setCell(row, 0, safeText(item.getDisplayNo()), styles.centerCellStyle);
        setCell(row, 1, safeText(item.getSectionName()), styles.textCellStyle);
        setCell(row, 2, safeText(item.getQuestionTypeLabel()), styles.centerCellStyle);
        setCell(row, 3, safeText(item.getGroupTitle()), styles.textCellStyle);
        setNumericCell(row, 4, item.getScore(), styles.centerCellStyle);
        setNumericCell(row, 5, item.getDifficultyValue(), styles.centerCellStyle);
        setCell(row, 6, safeText(item.getDifficultyLevelLabel()), styles.centerCellStyle);
        setCell(row, 7, safeText(item.getCognitiveLevelLabel()), styles.centerCellStyle);
        setCell(row, 8, safeText(item.getThinkingLevelLabel()), styles.centerCellStyle);
        setCell(row, 9, safeText(item.getContextTypeLabel()), styles.centerCellStyle);
        setCell(row, 10, joinList(item.getCoreCompetencies()), styles.textCellStyle);
        setCell(row, 11, joinList(item.getKnowledgePoints()), styles.textCellStyle);
        setCell(row, 12, safeText(item.getStemPreview()), styles.textCellStyle);
    }

    private void writeTotalRow(Row totalRow, SpecificationTableVO table, ExportStyles styles) {
        for (int col = 0; col < ROW_HEADERS.length; col++) {
            Cell cell = totalRow.createCell(col);
            cell.setCellStyle(styles.summaryRowStyle);
        }
        totalRow.getCell(0).setCellValue("合计");
        totalRow.getCell(1).setCellValue("共 " + safeInt(table.getTotalQuestionCount()) + " 题");
        setNumericCell(totalRow, 4, table.getActualTotalScore(), styles.summaryRowStyle);
        setNumericCell(totalRow, 5, table.getEstimatedDifficultyP(), styles.summaryRowStyle);
        totalRow.getCell(6).setCellValue(table.isScoreClosedLoop() ? "总分已闭环" : "总分未闭环");
    }

    /**
     * 构建第二个工作表“全卷维度汇总”：依次输出核心概览、栏目汇总、六大命题维度分布及合规校验结果
     */
    private void buildSummarySheet(Workbook workbook, ExportStyles styles, SpecificationTableVO table) {
        Sheet sheet = workbook.createSheet("全卷维度汇总");

        Row titleRow = sheet.createRow(0);
        titleRow.setHeightInPoints(28);
        Cell titleCell = titleRow.createCell(0);
        String paperTitle = StringUtils.hasText(table.getPaperTitle()) ? table.getPaperTitle() : "未命名试卷";
        titleCell.setCellValue(paperTitle + " — 全卷维度统计与合规检查汇总");
        titleCell.setCellStyle(styles.titleStyle);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 5));

        int rowIdx = 2;
        rowIdx = writeOverviewBlock(sheet, styles, table, rowIdx);
        rowIdx = writeSectionSummaryBlock(sheet, styles, table.getSectionSummaries(), rowIdx + 1);
        rowIdx = writeDimensionBlock(sheet, styles, "三、难易程度梯度分布", table.getDifficultyStats(), true, rowIdx + 1);
        rowIdx = writeDimensionBlock(sheet, styles, "四、认知水平分布（A/B/C/D）", table.getCognitiveStats(), true, rowIdx + 1);
        rowIdx = writeDimensionBlock(sheet, styles, "五、思维层级分布", table.getThinkingStats(), false, rowIdx + 1);
        rowIdx = writeDimensionBlock(sheet, styles, "六、情境类型分布", table.getContextStats(), false, rowIdx + 1);
        rowIdx = writeDimensionBlock(sheet, styles, "七、学科核心素养覆盖统计", table.getCompetencyStats(), false, rowIdx + 1);
        rowIdx = writeDimensionBlock(sheet, styles, "八、知识点覆盖统计", table.getKnowledgePointStats(), false, rowIdx + 1);
        writeAlertsBlock(sheet, styles, table.getAlerts(), rowIdx + 1);

        int[] widths = {28, 16, 14, 14, 16, 36};
        for (int col = 0; col < widths.length; col++) {
            sheet.setColumnWidth(col, widths[col] * 256);
        }
    }

    private int writeOverviewBlock(Sheet sheet, ExportStyles styles, SpecificationTableVO table, int startRow) {
        int r = startRow;
        r = createBlockTitle(sheet, styles, r, "一、全卷核心指标概览", 5);
        r = writeKeyValueRow(sheet, styles, r, "试卷类型",
                table.getPaperType() != null ? table.getPaperType().getDescription() : "未设置",
                "考试时长", table.getDuration() != null ? table.getDuration() + " 分钟" : "未设置");
        r = writeKeyValueRow(sheet, styles, r, "目标满分",
                formatNumber(table.getTargetFullScore()) + " 分",
                "实际总分", formatNumber(table.getActualTotalScore()) + " 分");
        r = writeKeyValueRow(sheet, styles, r, "总分闭环状态",
                table.isScoreClosedLoop() ? "已闭环" : "未闭环",
                "整卷加权预估 P 值", formatNumber(table.getEstimatedDifficultyP()));
        return r;
    }

    private int writeSectionSummaryBlock(Sheet sheet,
                                         ExportStyles styles,
                                         List<SectionSummaryVO> summaries,
                                         int startRow) {
        int r = createBlockTitle(sheet, styles, startRow, "二、大题栏目分值汇总", 3);
        Row header = sheet.createRow(r++);
        String[] headers = {"大题栏目", "小题数", "栏目总分", "说明"};
        for (int i = 0; i < headers.length; i++) {
            setCell(header, i, headers[i], styles.headerStyle);
        }
        if (CollectionUtils.isEmpty(summaries)) {
            Row empty = sheet.createRow(r++);
            setCell(empty, 0, "暂无大题栏目记录", styles.textCellStyle);
            return r;
        }
        for (SectionSummaryVO sec : summaries) {
            Row row = sheet.createRow(r++);
            setCell(row, 0, safeText(sec.getSectionName()), styles.textCellStyle);
            setCell(row, 1, String.valueOf(safeInt(sec.getQuestionCount())), styles.centerCellStyle);
            setNumericCell(row, 2, sec.getTotalScore(), styles.centerCellStyle);
            setCell(row, 3, "", styles.textCellStyle);
        }
        return r;
    }

    /**
     * 写入单个命题维度的分项统计区块（可选展示蓝图目标占比列）并返回下一个起始行号
     */
    private int writeDimensionBlock(Sheet sheet,
                                    ExportStyles styles,
                                    String blockTitle,
                                    List<DimensionStatVO> stats,
                                    boolean includeTarget,
                                    int startRow) {
        int maxCol = includeTarget ? 4 : 3;
        int r = createBlockTitle(sheet, styles, startRow, blockTitle, maxCol);
        Row header = sheet.createRow(r++);
        setCell(header, 0, "维度项", styles.headerStyle);
        setCell(header, 1, "题数", styles.headerStyle);
        setCell(header, 2, "分值小计", styles.headerStyle);
        setCell(header, 3, "实际占比(%)", styles.headerStyle);
        if (includeTarget) {
            setCell(header, 4, "蓝图目标占比(%)", styles.headerStyle);
        }

        if (CollectionUtils.isEmpty(stats)) {
            Row empty = sheet.createRow(r++);
            setCell(empty, 0, "暂无统计数据", styles.textCellStyle);
            return r;
        }
        for (DimensionStatVO stat : stats) {
            Row row = sheet.createRow(r++);
            setCell(row, 0, safeText(stat.getLabel()), styles.textCellStyle);
            setCell(row, 1, String.valueOf(safeInt(stat.getQuestionCount())), styles.centerCellStyle);
            setNumericCell(row, 2, stat.getScore(), styles.centerCellStyle);
            setNumericCell(row, 3, stat.getActualRatio(), styles.centerCellStyle);
            if (includeTarget) {
                setNumericCell(row, 4, stat.getTargetRatio(), styles.centerCellStyle);
            }
        }
        return r;
    }

    /**
     * 写入蓝图合规校验告警明细；无任何告警时输出 {@code PASS / ALL_COMPLIANT} 通过记录
     */
    private void writeAlertsBlock(Sheet sheet,
                                  ExportStyles styles,
                                  List<SpecificationAlertVO> alerts,
                                  int startRow) {
        int r = createBlockTitle(sheet, styles, startRow, "九、蓝图合规校验结果", 3);
        Row header = sheet.createRow(r++);
        setCell(header, 0, "级别", styles.headerStyle);
        setCell(header, 1, "告警编码", styles.headerStyle);
        setCell(header, 2, "检查项", styles.headerStyle);
        setCell(header, 3, "详细说明", styles.headerStyle);
        sheet.addMergedRegion(new CellRangeAddress(header.getRowNum(), header.getRowNum(), 3, 5));

        if (CollectionUtils.isEmpty(alerts)) {
            Row okRow = sheet.createRow(r);
            setCell(okRow, 0, "PASS", styles.centerCellStyle);
            setCell(okRow, 1, "ALL_COMPLIANT", styles.centerCellStyle);
            setCell(okRow, 2, "蓝图校验全部通过", styles.textCellStyle);
            setCell(okRow, 3, "总分闭环、难易比例、预估P值与核心素养覆盖均符合规范要求", styles.textCellStyle);
            sheet.addMergedRegion(new CellRangeAddress(okRow.getRowNum(), okRow.getRowNum(), 3, 5));
            return;
        }
        for (SpecificationAlertVO alert : alerts) {
            Row row = sheet.createRow(r++);
            setCell(row, 0, safeText(alert.getLevel()), styles.centerCellStyle);
            setCell(row, 1, safeText(alert.getCode()), styles.centerCellStyle);
            setCell(row, 2, safeText(alert.getTitle()), styles.textCellStyle);
            setCell(row, 3, safeText(alert.getMessage()), styles.textCellStyle);
            sheet.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), 3, 5));
        }
    }

    private int createBlockTitle(Sheet sheet, ExportStyles styles, int rowIndex, String title, int lastCol) {
        Row row = sheet.createRow(rowIndex);
        row.setHeightInPoints(22);
        Cell cell = row.createCell(0);
        cell.setCellValue(title);
        cell.setCellStyle(styles.sectionTitleStyle);
        sheet.addMergedRegion(new CellRangeAddress(rowIndex, rowIndex, 0, lastCol));
        return rowIndex + 1;
    }

    private int writeKeyValueRow(Sheet sheet,
                                 ExportStyles styles,
                                 int rowIndex,
                                 String k1, String v1,
                                 String k2, String v2) {
        Row row = sheet.createRow(rowIndex);
        setCell(row, 0, k1, styles.summaryRowStyle);
        setCell(row, 1, v1, styles.textCellStyle);
        setCell(row, 2, k2, styles.summaryRowStyle);
        setCell(row, 3, v2, styles.textCellStyle);
        return rowIndex + 1;
    }

    private String buildMetaSummaryText(SpecificationTableVO table) {
        String paperType = table.getPaperType() != null ? table.getPaperType().getDescription() : "未指定";
        String duration = table.getDuration() != null ? table.getDuration() + " 分钟" : "未指定";
        String fullScore = formatNumber(table.getTargetFullScore());
        String actualScore = formatNumber(table.getActualTotalScore());
        String pValue = formatNumber(table.getEstimatedDifficultyP());
        return String.format("试卷类型：%s    考试时长：%s    目标满分：%s 分    实际总分：%s 分    整卷预估 P 值：%s",
                paperType, duration, fullScore, actualScore, pValue);
    }

    private void setCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
        cell.setCellStyle(style);
    }

    private void setNumericCell(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value.doubleValue());
        } else {
            cell.setCellValue("-");
        }
        cell.setCellStyle(style);
    }

    private String joinList(List<String> values) {
        return CollectionUtils.isEmpty(values) ? "" : String.join("、", values);
    }

    private String safeText(String text) {
        return text != null ? text : "";
    }

    private int safeInt(Integer value) {
        return value != null ? value : 0;
    }

    private String formatNumber(BigDecimal value) {
        return value != null ? value.stripTrailingZeros().toPlainString() : "-";
    }

    private static final class ExportStyles {
        private final CellStyle titleStyle;
        private final CellStyle metaStyle;
        private final CellStyle sectionTitleStyle;
        private final CellStyle headerStyle;
        private final CellStyle textCellStyle;
        private final CellStyle centerCellStyle;
        private final CellStyle summaryRowStyle;

        private ExportStyles(Workbook wb) {
            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            this.titleStyle = wb.createCellStyle();
            this.titleStyle.setFont(titleFont);
            this.titleStyle.setAlignment(HorizontalAlignment.CENTER);
            this.titleStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            Font metaFont = wb.createFont();
            metaFont.setFontHeightInPoints((short) 10);
            metaFont.setColor(IndexedColors.GREY_80_PERCENT.getIndex());
            this.metaStyle = wb.createCellStyle();
            this.metaStyle.setFont(metaFont);
            this.metaStyle.setAlignment(HorizontalAlignment.CENTER);
            this.metaStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            Font sectionFont = wb.createFont();
            sectionFont.setBold(true);
            sectionFont.setFontHeightInPoints((short) 11);
            this.sectionTitleStyle = wb.createCellStyle();
            this.sectionTitleStyle.setFont(sectionFont);
            this.sectionTitleStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            this.headerStyle = createBorderedStyle(wb);
            this.headerStyle.setFont(headerFont);
            this.headerStyle.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
            this.headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            this.headerStyle.setAlignment(HorizontalAlignment.CENTER);

            this.textCellStyle = createBorderedStyle(wb);
            this.textCellStyle.setAlignment(HorizontalAlignment.LEFT);
            this.textCellStyle.setWrapText(true);

            this.centerCellStyle = createBorderedStyle(wb);
            this.centerCellStyle.setAlignment(HorizontalAlignment.CENTER);
            this.centerCellStyle.setWrapText(true);

            Font summaryFont = wb.createFont();
            summaryFont.setBold(true);
            this.summaryRowStyle = createBorderedStyle(wb);
            this.summaryRowStyle.setFont(summaryFont);
            this.summaryRowStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            this.summaryRowStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            this.summaryRowStyle.setAlignment(HorizontalAlignment.CENTER);
        }

        private CellStyle createBorderedStyle(Workbook wb) {
            CellStyle style = wb.createCellStyle();
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            return style;
        }
    }

}
