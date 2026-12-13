package com.xiaozhanke.questforge.service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.service.exporter.SpecificationExcelExporter;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload.ExportItem;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload.ExportOption;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload.ExportQuestion;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload.ExportScoringPoint;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload.ExportSection;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperQuestionVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload;
import com.xiaozhanke.questforge.service.exporter.DocumentExporter;

/**
 * 试卷“三件套”标准化导出协调服务
 * <p>统一处理规范试卷（.docx）、参考答案与评分标准（.docx）、命题多维细目表（.xlsx）的数据组装与图片 Base64 内嵌。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperExportService {

    private static final MediaType PDF_MEDIA_TYPE = MediaType.APPLICATION_PDF;
    private static final MediaType DOCX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    );
    private static final MediaType XLSX_MEDIA_TYPE = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    );
    private static final Pattern FILE_IMAGE_PATTERN = Pattern.compile("/api/files/(\\d+)");

    private final PaperService paperService;
    private final SpecificationTableService specificationTableService;
    private final SpecificationExcelExporter specificationExcelExporter;
    private final DocumentExporter documentExporter;
    private final FileStorageService fileStorageService;
    private final ObjectMapper objectMapper;

    /**
     * 导出指定试卷的标准化交付文档
     *
     * @param paperId 试卷 ID
     * @param type    导出类型：paper-pdf / answer-pdf / paper / answer / spec-table
     * @return 导出结果（二进制内容、MIME 类型、建议文件名）
     */
    @Transactional(readOnly = true)
    public ExportedDocument export(Long paperId, String type) {
        String normalizedType = StringUtils.hasText(type) ? type.trim().toLowerCase(Locale.ROOT) : "paper-pdf";
        PaperVO paper = paperService.queryPaper(paperId);
        String safeTitle = sanitizeFileName(paper.getTitle());

        if ("spec-table".equals(normalizedType) || "spec_table".equals(normalizedType)) {
            SpecificationTableVO table = specificationTableService.computeSpecification(paperId);
            byte[] excelBytes = specificationExcelExporter.exportExcel(table);
            return new ExportedDocument(excelBytes, XLSX_MEDIA_TYPE, safeTitle + "-多维细目表.xlsx");
        }

        String mode;
        String outputFormat;
        switch (normalizedType) {
            case "paper-pdf", "paper_pdf" -> {
                mode = "paper";
                outputFormat = "pdf";
            }
            case "answer-pdf", "answer_pdf" -> {
                mode = "answer";
                outputFormat = "pdf";
            }
            case "paper" -> {
                mode = "paper";
                outputFormat = "docx";
            }
            case "answer" -> {
                mode = "answer";
                outputFormat = "docx";
            }
            default -> throw new InvalidOperationException(
                    "不支持的导出类型: " + type + "（仅支持 paper-pdf / answer-pdf / paper / answer / spec-table）");
        }

        PaperExportPayload payload = buildDocumentPayload(paper, mode, outputFormat);
        byte[] documentBytes = documentExporter.exportPaper(payload);
        boolean isPdf = "pdf".equals(outputFormat);
        String ext = isPdf ? ".pdf" : ".docx";
        String suffix = "answer".equals(mode) ? "-参考答案" + ext : "-规范试卷" + ext;
        MediaType mediaType = isPdf ? PDF_MEDIA_TYPE : DOCX_MEDIA_TYPE;
        return new ExportedDocument(documentBytes, mediaType, safeTitle + suffix);
    }

    private PaperExportPayload buildDocumentPayload(PaperVO paper, String mode, String outputFormat) {
        List<ExportSection> sections = buildExportSections(paper);
        Map<String, String> images = extractAndEncodeImages(sections);

        return PaperExportPayload.builder()
                .mode(mode)
                .outputFormat(outputFormat)
                .title(StringUtils.hasText(paper.getTitle()) ? paper.getTitle() : "未命名试卷")
                .subtitle(buildSubtitle(paper))
                .examInfo(buildExamInfo(paper))
                .examNotice(StringUtils.hasText(paper.getExamNotice()) ? paper.getExamNotice().trim() : null)
                .sections(sections)
                .images(images)
                .build();
    }

    /**
     * 按大题栏目聚合新版编排项（或回退聚合旧版试题），生成 Doc Worker Word 导出所需的章节树
     */
    private List<ExportSection> buildExportSections(PaperVO paper) {
        List<PaperSectionVO> sectionVos = paper.getSections() != null ? paper.getSections() : List.of();
        Map<Long, ExportSection> sectionMap = new LinkedHashMap<>();
        for (PaperSectionVO sec : sectionVos) {
            sectionMap.put(sec.getId(), ExportSection.builder()
                    .name(StringUtils.hasText(sec.getName()) ? sec.getName() : "试题部分")
                    .description(sec.getMaterial())
                    .items(new ArrayList<>())
                    .build());
        }

        ExportSection defaultSection = ExportSection.builder()
                .name("试题内容")
                .description("")
                .items(new ArrayList<>())
                .build();

        if (!CollectionUtils.isEmpty(paper.getItems())) {
            for (PaperItemVO itemVo : paper.getItems()) {
                ExportItem exportItem = toExportItem(itemVo);
                if (exportItem == null) {
                    continue;
                }
                ExportSection target = itemVo.getSectionId() != null ? sectionMap.get(itemVo.getSectionId()) : null;
                if (target != null) {
                    target.getItems().add(exportItem);
                } else {
                    defaultSection.getItems().add(exportItem);
                }
            }
        } else if (!CollectionUtils.isEmpty(paper.getQuestions())) {
            int idx = 1;
            for (PaperQuestionVO pq : paper.getQuestions()) {
                ExportItem exportItem = legacyToExportItem(pq, idx++);
                ExportSection target = pq.getSectionId() != null ? sectionMap.get(pq.getSectionId()) : null;
                if (target != null) {
                    target.getItems().add(exportItem);
                } else {
                    defaultSection.getItems().add(exportItem);
                }
            }
        }

        List<ExportSection> result = new ArrayList<>();
        for (ExportSection sec : sectionMap.values()) {
            if (!sec.getItems().isEmpty()) {
                result.add(sec);
            }
        }
        if (!defaultSection.getItems().isEmpty()) {
            result.add(defaultSection);
        }
        return result;
    }

    /**
     * 将单个试卷编排项转换为导出项，题组导出时自动过滤已隐藏子问并应用微调分值
     */
    private ExportItem toExportItem(PaperItemVO itemVo) {
        if (itemVo.getItemType() == PaperItemType.STANDALONE && itemVo.getQuestion() != null) {
            QuestionBankItemVO q = itemVo.getQuestion();
            BigDecimal score = itemVo.getScore() != null ? itemVo.getScore() : q.getRecommendedScore();
            ExportQuestion exportQuestion = toExportQuestion(q, itemVo.getDisplayNo(), score);
            return ExportItem.builder()
                    .itemType(PaperItemType.STANDALONE.name())
                    .displayNo(itemVo.getDisplayNo())
                    .score(score)
                    .question(exportQuestion)
                    .build();
        }
        if (itemVo.getItemType() == PaperItemType.GROUP && itemVo.getGroup() != null) {
            List<ExportQuestion> subs = new ArrayList<>();
            List<QuestionBankItemVO> rawSubs = itemVo.getGroup().getSubQuestions() != null
                    ? itemVo.getGroup().getSubQuestions()
                    : List.of();
            Map<String, SubItemOverrideDTO> overrides = itemVo.getSubItemOverrides();
            int subIdx = 1;
            for (QuestionBankItemVO sub : rawSubs) {
                SubItemOverrideDTO override = SubItemOverrideDTO.resolveFor(
                        overrides, sub.getOriginalSubQuestionId(), sub.getId());
                if (override != null && Boolean.TRUE.equals(override.getHidden())) {
                    continue;
                }
                BigDecimal subScore = override != null && override.getScore() != null
                        ? override.getScore()
                        : sub.getRecommendedScore();
                int orderNo = sub.getSubOrder() != null && sub.getSubOrder() > 0 ? sub.getSubOrder() : subIdx;
                subs.add(toExportQuestion(sub, "(" + orderNo + ")", subScore));
                subIdx++;
            }
            return ExportItem.builder()
                    .itemType(PaperItemType.GROUP.name())
                    .displayNo(itemVo.getDisplayNo())
                    .score(itemVo.getScore())
                    .title(itemVo.getGroup().getTitle())
                    .sharedMaterial(itemVo.getGroup().getSharedMaterial())
                    .subQuestions(subs)
                    .build();
        }
        return null;
    }

    private ExportQuestion toExportQuestion(QuestionBankItemVO q, String questionNo, BigDecimal score) {
        return ExportQuestion.builder()
                .questionNo(questionNo)
                .questionType(q.getQuestionType() != null ? q.getQuestionType().name() : "ESSAY")
                .localMaterial(q.getLocalMaterial())
                .stem(q.getStem())
                .options(parseOptions(q.getOptions()))
                .answer(q.getAnswer())
                .scoringRubric(parseScoringRubric(q.getScoringRubric()))
                .analysis(q.getAnalysis())
                .score(score)
                .build();
    }

    private ExportItem legacyToExportItem(PaperQuestionVO pq, int fallbackOrder) {
        String displayNo = StringUtils.hasText(pq.getQuestionNo())
                ? pq.getQuestionNo()
                : String.valueOf(fallbackOrder);
        ExportQuestion q = ExportQuestion.builder()
                .questionNo(displayNo)
                .questionType(pq.getQuestionType() != null ? pq.getQuestionType().name() : "ESSAY")
                .stem(pq.getStem())
                .options(parseOptions(pq.getOptions()))
                .answer(pq.getAnswer())
                .scoringRubric(List.of())
                .analysis(pq.getAnalysis())
                .score(pq.getScore())
                .build();
        return ExportItem.builder()
                .itemType(PaperItemType.STANDALONE.name())
                .displayNo(displayNo)
                .score(pq.getScore())
                .question(q)
                .build();
    }

    private Map<String, String> extractAndEncodeImages(List<ExportSection> sections) {
        Set<Long> fileIds = new LinkedHashSet<>();
        for (ExportSection section : sections) {
            collectFileIds(section.getDescription(), fileIds);
            for (ExportItem item : section.getItems()) {
                collectFileIds(item.getSharedMaterial(), fileIds);
                collectQuestionFileIds(item.getQuestion(), fileIds);
                for (ExportQuestion sub : item.getSubQuestions()) {
                    collectQuestionFileIds(sub, fileIds);
                }
            }
        }
        if (fileIds.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, String> imageMap = new LinkedHashMap<>();
        for (Long fileId : fileIds) {
            encodeFileAsDataUri(fileId, imageMap);
        }
        return imageMap;
    }

    private void collectQuestionFileIds(ExportQuestion q, Set<Long> fileIds) {
        if (q == null) {
            return;
        }
        collectFileIds(q.getLocalMaterial(), fileIds);
        collectFileIds(q.getStem(), fileIds);
        collectFileIds(q.getAnswer(), fileIds);
        collectFileIds(q.getAnalysis(), fileIds);
        if (q.getOptions() != null) {
            for (ExportOption option : q.getOptions()) {
                collectFileIds(option.getContent(), fileIds);
            }
        }
    }

    private void collectFileIds(String text, Set<Long> fileIds) {
        if (!StringUtils.hasText(text)) {
            return;
        }
        Matcher matcher = FILE_IMAGE_PATTERN.matcher(text);
        while (matcher.find()) {
            try {
                fileIds.add(Long.valueOf(matcher.group(1)));
            } catch (NumberFormatException ignored) {
                log.debug("忽略非法文件 ID 图片引用: {}", matcher.group(0));
            }
        }
    }

    private void encodeFileAsDataUri(Long fileId, Map<String, String> imageMap) {
        try {
            FileRecord record = fileStorageService.getFileRecord(fileId);
            Resource resource = fileStorageService.getFileResource(record);
            if (!resource.exists() || !resource.isReadable()) {
                log.warn("导出内嵌图片不存在或不可读，已跳过: [fileId={}]", fileId);
                return;
            }
            byte[] bytes;
            try (InputStream is = resource.getInputStream()) {
                bytes = is.readAllBytes();
            }
            String mimeType = StringUtils.hasText(record.getContentType())
                    ? record.getContentType()
                    : MediaType.IMAGE_PNG_VALUE;
            String dataUri = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
            imageMap.put("/api/files/" + fileId, dataUri);
        } catch (RuntimeException | IOException ex) {
            log.warn("读取导出内嵌图片失败，已跳过: [fileId={}, error={}]", fileId, ex.getMessage());
        }
    }

    private List<ExportOption> parseOptions(String rawOptions) {
        if (!StringUtils.hasText(rawOptions)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(rawOptions, new TypeReference<List<ExportOption>>() {
            });
        } catch (JacksonException ex) {
            log.debug("解析选项 JSON 失败: [error={}]", ex.getMessage());
            return List.of();
        }
    }

    private List<ExportScoringPoint> parseScoringRubric(String rawRubric) {
        if (!StringUtils.hasText(rawRubric)) {
            return List.of();
        }
        String trimmed = rawRubric.trim();
        if (trimmed.startsWith("[")) {
            try {
                return objectMapper.readValue(trimmed, new TypeReference<List<ExportScoringPoint>>() {
                });
            } catch (JacksonException ex) {
                log.debug("解析采分点 JSON 失败，退回文本模式: [error={}]", ex.getMessage());
            }
        }
        return List.of(ExportScoringPoint.builder().point(trimmed).build());
    }

    private String buildSubtitle(PaperVO paper) {
        List<String> parts = new ArrayList<>();
        if (paper.getDuration() != null) {
            parts.add("考试时间：" + paper.getDuration() + " 分钟");
        }
        if (paper.getFullScore() != null) {
            parts.add("满分：" + paper.getFullScore().stripTrailingZeros().toPlainString() + " 分");
        }
        return String.join("    ", parts);
    }

    private String buildExamInfo(PaperVO paper) {
        List<String> parts = new ArrayList<>();
        if (paper.getSubject() != null) {
            parts.add("学科：" + paper.getSubject().getDescription());
        }
        if (paper.getGrade() != null) {
            parts.add("年级：" + paper.getGrade().getDescription());
        }
        if (paper.getPaperType() != null) {
            parts.add("类型：" + paper.getPaperType().getDescription());
        }
        if (StringUtils.hasText(paper.getRegion())) {
            parts.add("地区：" + paper.getRegion());
        }
        return String.join("  |  ", parts);
    }

    private String sanitizeFileName(String title) {
        String base = StringUtils.hasText(title) ? title.trim() : "试卷";
        return base.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    /**
     * 导出文件封装结果
     */
    public record ExportedDocument(byte[] content, MediaType mediaType, String filename) {
    }

}
