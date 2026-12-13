package com.xiaozhanke.questforge.service.chat;

import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.model.dto.BlueprintConfigDTO;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.model.vo.SpecificationAlertVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.service.FileStorageService;
import com.xiaozhanke.questforge.service.PaperService;
import com.xiaozhanke.questforge.service.SpecificationTableService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 组卷 AI 命题助手上下文快照构造器。
 *
 * <p>负责三项核心职责：
 * 1. 会话创建时冻结整卷基线快照文本及逐题内容哈希映射，保障多轮对话持续命中 DeepSeek 前缀 KV Cache；
 * 2. 每次新提问前对比当前卷面与历史已同步哈希，生成紧凑的 {@code [试卷增量变更]} Diff 尾注；
 * 3. 提取当前聚焦题位（含题组共享材料与子问）中引用的 {@code /api/files/{id}} 本地插图并转为 Base64 Data URI（单条最多 6 张）。
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaperContextSnapshotBuilder {

    /**
     * 单条聚焦消息最多附带的本地插图数量（控制请求体体积，避免逼近 48 MiB 上限）
     */
    public static final int MAX_FOCUS_IMAGES = 6;

    /**
     * 单条聚焦消息附带图片总字节数上限（12 MiB，Base64 编码后约 16 MiB）
     */
    private static final long MAX_FOCUS_IMAGE_TOTAL_BYTES = 12L * 1024L * 1024L;

    /**
     * 匹配 Markdown 中引用的平台本地文件链接
     */
    private static final Pattern FILE_URL_PATTERN = Pattern.compile("/api/files/(\\d+)");

    private static final Map<String, String> EXTENSION_TO_MIME = Map.of(
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "gif", "image/gif",
            "webp", "image/webp"
    );

    private static final String HASH_SEPARATOR = "\n|\n";
    private static final int BASE_HASH_LENGTH = 16;

    private final PaperService paperService;
    private final SpecificationTableService specificationTableService;
    private final FileRecordRepository fileRecordRepository;
    private final FileStorageService fileStorageService;

    /**
     * 构建整卷基线快照（用于创建会话时冻结写入 {@code baseline_snapshot_text} 与 {@code synced_item_hashes_json}）
     *
     * @param paperId 试卷 ID
     * @return 基线快照文本与初始哈希映射
     */
    public BaselineSnapshot buildBaselineSnapshot(Long paperId) {
        PaperCompositionVO composition = paperService.getPaperComposition(paperId);
        SpecificationTableVO spec = specificationTableService.computeSpecification(paperId);

        Map<String, String> itemHashes = new LinkedHashMap<>();
        Map<String, String> itemRenderMap = new LinkedHashMap<>();
        collectItemEntries(composition, itemHashes, itemRenderMap);

        StringBuilder sb = new StringBuilder(4096);
        appendPaperHeader(sb, composition, spec);
        appendSpecificationSummary(sb, spec);
        appendSectionsOverview(sb, composition.getSections());
        appendItemsDetail(sb, itemRenderMap);

        return new BaselineSnapshot(sb.toString().trim(), itemHashes, composition, spec);
    }

    /**
     * 计算自上次对话同步以来的增量变更 Diff
     *
     * @param paperId        试卷 ID
     * @param previousHashes 上次同步的题目哈希表（可为空）
     * @return 增量变更文本（无变更时为空字符串）及最新哈希表
     */
    public IncrementalDelta buildIncrementalDelta(Long paperId, Map<String, String> previousHashes) {
        PaperCompositionVO composition = paperService.getPaperComposition(paperId);
        SpecificationTableVO spec = specificationTableService.computeSpecification(paperId);

        Map<String, String> safePrev = previousHashes != null ? previousHashes : Collections.emptyMap();
        Map<String, String> currentHashes = new LinkedHashMap<>();
        Map<String, String> currentRenders = new LinkedHashMap<>();
        collectItemEntries(composition, currentHashes, currentRenders);

        List<String> addedKeys = new ArrayList<>();
        List<String> modifiedKeys = new ArrayList<>();
        List<String> removedKeys = new ArrayList<>();

        for (Map.Entry<String, String> entry : currentHashes.entrySet()) {
            String key = entry.getKey();
            String oldHash = safePrev.get(key);
            if (oldHash == null) {
                addedKeys.add(key);
            } else if (!Objects.equals(oldHash, entry.getValue())) {
                modifiedKeys.add(key);
            }
        }
        for (String oldKey : safePrev.keySet()) {
            if (!currentHashes.containsKey(oldKey)) {
                removedKeys.add(oldKey);
            }
        }

        if (addedKeys.isEmpty() && modifiedKeys.isEmpty() && removedKeys.isEmpty()) {
            return new IncrementalDelta("", currentHashes, composition, spec, false);
        }

        StringBuilder sb = new StringBuilder(1024);
        sb.append("[试卷增量变更]\n");
        sb.append("自上次对话以来，教师对当前试卷进行了以下调整（请以以下最新内容为准）：\n");

        if (!addedKeys.isEmpty()) {
            sb.append("\n### 新增内容\n");
            for (String key : addedKeys) {
                sb.append(currentRenders.get(key)).append("\n");
            }
        }
        if (!modifiedKeys.isEmpty()) {
            sb.append("\n### 修改内容\n");
            for (String key : modifiedKeys) {
                sb.append(currentRenders.get(key)).append("\n");
            }
        }
        if (!removedKeys.isEmpty()) {
            sb.append("\n### 已移除条目\n");
            for (String key : removedKeys) {
                sb.append("- ").append(key).append("\n");
            }
        }

        appendCompactSpecAlerts(sb, spec);
        return new IncrementalDelta(sb.toString().trim(), currentHashes, composition, spec, true);
    }

    /**
     * 构建聚焦题位提示文本并加载该题位关联的本地插图（单条最多 6 张图）
     *
     * @param composition   当前最新试卷编排
     * @param paperItemId   聚焦的试卷编排项 ID（可为 null）
     * @param subQuestionId 聚焦的题组子问 ID（可为 null）
     * @param displayNo     前端透传的显示题号（可为 null）
     * @return 聚焦上下文载荷（提示文本 + Base64 图片列表）
     */
    public FocusContextPayload buildFocusContext(PaperCompositionVO composition,
                                                 Long paperItemId,
                                                 Long subQuestionId,
                                                 String displayNo) {
        if (composition == null || paperItemId == null) {
            return new FocusContextPayload("", List.of());
        }
        PaperItemVO targetItem = findPaperItem(composition, paperItemId);
        if (targetItem == null) {
            return new FocusContextPayload("", List.of());
        }

        StringBuilder sb = new StringBuilder(512);
        sb.append("[当前聚焦题位]\n");
        sb.append("- targetPaperItemId: ").append(targetItem.getId()).append("\n");
        if (StringUtils.hasText(displayNo)) {
            sb.append("- 卷面题号: ").append(displayNo.trim()).append("\n");
        } else if (StringUtils.hasText(targetItem.getDisplayNo())) {
            sb.append("- 卷面题号: ").append(targetItem.getDisplayNo().trim()).append("\n");
        }
        if (StringUtils.hasText(targetItem.getSectionName())) {
            sb.append("- 所属大题: ").append(targetItem.getSectionName())
                    .append(" (sectionId=").append(targetItem.getSectionId()).append(")\n");
        }

        List<String> imageScanSources = new ArrayList<>();
        if (targetItem.getItemType() == PaperItemType.STANDALONE && targetItem.getQuestion() != null) {
            QuestionBankItemVO q = targetItem.getQuestion();
            sb.append("- 类型: 独立试题 (questionId=").append(q.getId()).append(")\n");
            sb.append("- 当前分值: ").append(formatDecimal(resolveStandaloneScore(targetItem, q))).append(" 分\n");
            collectQuestionImageSources(q, imageScanSources);
        } else if (targetItem.getItemType() == PaperItemType.GROUP && targetItem.getGroup() != null) {
            QuestionGroupVO group = targetItem.getGroup();
            sb.append("- 类型: 情境题组 (groupId=").append(group.getId())
                    .append(", 主题=").append(safeText(group.getTitle())).append(")\n");
            if (StringUtils.hasText(group.getSharedMaterial())) {
                imageScanSources.add(group.getSharedMaterial());
            }
            if (subQuestionId != null) {
                QuestionBankItemVO sub = findSubQuestion(targetItem, subQuestionId);
                if (sub != null) {
                    Long slotId = resolveSlotSubId(sub);
                    sb.append("- 聚焦子问: targetSubQuestionId=").append(slotId);
                    if (!Objects.equals(slotId, sub.getId())) {
                        sb.append(" (当前替换派生题 questionId=").append(sub.getId()).append(")");
                    }
                    sb.append("\n");
                    collectQuestionImageSources(sub, imageScanSources);
                }
            } else if (!CollectionUtils.isEmpty(group.getSubQuestions())) {
                for (QuestionBankItemVO sub : group.getSubQuestions()) {
                    if (!isSubHidden(targetItem, sub)) {
                        collectQuestionImageSources(sub, imageScanSources);
                    }
                }
            }
        }

        List<InlineImage> images = loadInlineImages(imageScanSources);
        if (!images.isEmpty()) {
            sb.append("- 已随本条消息附带该题关联插图 ").append(images.size()).append(" 张，请结合图片内容进行分析与命题。\n");
        }
        return new FocusContextPayload(sb.toString().trim(), images);
    }

    /**
     * 在当前试卷编排中按 {@code paperItemId} 查找编排项
     */
    public PaperItemVO findPaperItem(PaperCompositionVO composition, Long paperItemId) {
        if (composition == null || paperItemId == null || CollectionUtils.isEmpty(composition.getItems())) {
            return null;
        }
        for (PaperItemVO item : composition.getItems()) {
            if (Objects.equals(item.getId(), paperItemId)) {
                return item;
            }
        }
        return null;
    }

    /**
     * 在情境题组编排项中查找目标子问（同时兼容原槽位 ID 与写时替换后的派生题 ID）
     */
    public QuestionBankItemVO findSubQuestion(PaperItemVO item, Long subQuestionId) {
        if (item == null || subQuestionId == null || item.getGroup() == null
                || CollectionUtils.isEmpty(item.getGroup().getSubQuestions())) {
            return null;
        }
        for (QuestionBankItemVO sub : item.getGroup().getSubQuestions()) {
            if (Objects.equals(sub.getId(), subQuestionId)
                    || Objects.equals(sub.getOriginalSubQuestionId(), subQuestionId)) {
                return sub;
            }
        }
        return null;
    }

    /**
     * 计算单题防脏写内容哈希（SHA-256 十六进制小写前 16 位，与前端 SpecComposePane 保持严格同口径）
     */
    public static String computeQuestionBaseHash(QuestionBankItemVO question) {
        if (question == null) {
            return "";
        }
        return computeQuestionBaseHash(
                question.getStem(),
                question.getOptions(),
                question.getAnswer(),
                question.getAnalysis(),
                question.getScoringRubric()
        );
    }

    /**
     * 按核心文本字段计算单题防脏写内容哈希
     */
    public static String computeQuestionBaseHash(String stem,
                                                 String options,
                                                 String answer,
                                                 String analysis,
                                                 String scoringRubric) {
        String payload = normalizeForHash(stem) + HASH_SEPARATOR
                + normalizeForHash(options) + HASH_SEPARATOR
                + normalizeForHash(answer) + HASH_SEPARATOR
                + normalizeForHash(analysis) + HASH_SEPARATOR
                + normalizeForHash(scoringRubric);
        return sha256Prefix(payload);
    }

    /**
     * 计算题组共享材料防脏写内容哈希（SHA-256 十六进制小写前 16 位，与前端严格同口径）
     */
    public static String computeGroupMaterialBaseHash(String title, String sharedMaterial) {
        String payload = normalizeForHash(title) + HASH_SEPARATOR + normalizeForHash(sharedMaterial);
        return sha256Prefix(payload);
    }

    private static String normalizeForHash(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().replace("\r\n", "\n");
    }

    private static String sha256Prefix(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().formatHex(hash);
            return hex.substring(0, Math.min(BASE_HASH_LENGTH, hex.length()));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("JVM 缺少 SHA-256 摘要实现", ex);
        }
    }

    private void collectItemEntries(PaperCompositionVO composition,
                                    Map<String, String> hashes,
                                    Map<String, String> renders) {
        if (composition == null || CollectionUtils.isEmpty(composition.getItems())) {
            return;
        }
        int seqNo = 1;
        for (PaperItemVO item : composition.getItems()) {
            if (item.getItemType() == PaperItemType.STANDALONE && item.getQuestion() != null) {
                String key = "item:" + item.getId();
                BigDecimal score = resolveStandaloneScore(item, item.getQuestion());
                String rendered = renderStandaloneItem(item, item.getQuestion(), String.valueOf(seqNo), score);
                hashes.put(key, sha256Prefix(rendered));
                renders.put(key, rendered);
                seqNo++;
            } else if (item.getItemType() == PaperItemType.GROUP && item.getGroup() != null) {
                QuestionGroupVO group = item.getGroup();
                String groupKey = "group:" + item.getId();
                String groupRendered = renderGroupHeader(item, group);
                hashes.put(groupKey, sha256Prefix(groupRendered));
                renders.put(groupKey, groupRendered);

                if (!CollectionUtils.isEmpty(group.getSubQuestions())) {
                    for (QuestionBankItemVO sub : group.getSubQuestions()) {
                        if (isSubHidden(item, sub)) {
                            continue;
                        }
                        Long slotId = resolveSlotSubId(sub);
                        String subKey = "item:" + item.getId() + ":sub:" + slotId;
                        BigDecimal subScore = resolveSubScore(item, sub);
                        String subRendered = renderSubQuestion(item, sub, slotId, String.valueOf(seqNo), subScore);
                        hashes.put(subKey, sha256Prefix(subRendered));
                        renders.put(subKey, subRendered);
                        seqNo++;
                    }
                }
            }
        }
    }

    private void appendPaperHeader(StringBuilder sb, PaperCompositionVO composition, SpecificationTableVO spec) {
        sb.append("# 试卷整卷基线快照\n\n");
        sb.append("## 一、试卷基本信息\n");
        sb.append("- paperId: ").append(composition.getPaperId()).append("\n");
        sb.append("- 标题: ").append(safeText(composition.getTitle())).append("\n");
        if (composition.getSubject() != null) {
            sb.append("- 学科: ").append(composition.getSubject().getDescription())
                    .append(" (").append(composition.getSubject().name()).append(")\n");
        }
        if (composition.getGrade() != null) {
            sb.append("- 年级: ").append(composition.getGrade().getDescription())
                    .append(" (").append(composition.getGrade().name()).append(")\n");
        }
        if (composition.getPaperType() != null) {
            sb.append("- 试卷类型: ").append(composition.getPaperType().getDescription())
                    .append(" (").append(composition.getPaperType().name()).append(")\n");
        }
        if (StringUtils.hasText(composition.getRegion())) {
            sb.append("- 适用地区: ").append(composition.getRegion()).append("\n");
        }
        sb.append("- 目标满分: ").append(formatDecimal(spec.getTargetFullScore())).append(" 分 | ");
        sb.append("当前实际总分: ").append(formatDecimal(spec.getActualTotalScore())).append(" 分 | ");
        sb.append("总分闭环: ").append(spec.isScoreClosedLoop() ? "是" : "否").append("\n");
        if (spec.getDuration() != null) {
            sb.append("- 考试时长: ").append(spec.getDuration()).append(" 分钟\n");
        }
        if (spec.getEstimatedDifficultyP() != null) {
            sb.append("- 整卷加权预估难度 P 值: ").append(spec.getEstimatedDifficultyP()).append("\n");
        }
        if (StringUtils.hasText(composition.getExamNotice())) {
            sb.append("- 考生注意:\n").append(composition.getExamNotice().trim()).append("\n");
        }
        sb.append("\n");
    }

    private void appendSpecificationSummary(StringBuilder sb, SpecificationTableVO spec) {
        sb.append("## 二、初始多维细目表与合规状态\n");
        BlueprintConfigDTO blueprint = spec.getBlueprintConfig();
        if (blueprint != null) {
            if (StringUtils.hasText(blueprint.getTemplateName())) {
                sb.append("- 蓝图模板: ").append(blueprint.getTemplateName()).append("\n");
            }
            if (blueprint.getTargetDifficultyRatio() != null) {
                BlueprintConfigDTO.DifficultyRatioTarget ratio = blueprint.getTargetDifficultyRatio();
                sb.append("- 目标难度比例: 容易 ")
                        .append(ratio.getEasy()).append("% / 中等 ")
                        .append(ratio.getMedium()).append("% / 较难 ")
                        .append(ratio.getHard()).append("%\n");
            }
            if (!CollectionUtils.isEmpty(blueprint.getRequiredCompetencies())) {
                sb.append("- 必考核心素养: ").append(String.join("、", blueprint.getRequiredCompetencies())).append("\n");
            }
        }
        appendDimensionLine(sb, "难度分布", spec.getDifficultyStats());
        appendDimensionLine(sb, "认知水平分布", spec.getCognitiveStats());
        appendCompactSpecAlerts(sb, spec);
        sb.append("\n");
    }

    private void appendDimensionLine(StringBuilder sb,
                                     String title,
                                     List<SpecificationTableVO.DimensionStatVO> stats) {
        if (CollectionUtils.isEmpty(stats)) {
            return;
        }
        List<String> parts = new ArrayList<>();
        for (SpecificationTableVO.DimensionStatVO stat : stats) {
            if ((stat.getQuestionCount() != null && stat.getQuestionCount() > 0) || stat.getTargetRatio() != null) {
                StringBuilder item = new StringBuilder();
                item.append(stat.getLabel()).append(" ")
                        .append(formatDecimal(stat.getActualRatio())).append("%(")
                        .append(stat.getQuestionCount()).append("题/")
                        .append(formatDecimal(stat.getScore())).append("分");
                if (stat.getTargetRatio() != null) {
                    item.append(",目标").append(formatDecimal(stat.getTargetRatio())).append("%");
                }
                item.append(")");
                parts.add(item.toString());
            }
        }
        if (!parts.isEmpty()) {
            sb.append("- ").append(title).append(": ").append(String.join("；", parts)).append("\n");
        }
    }

    private void appendCompactSpecAlerts(StringBuilder sb, SpecificationTableVO spec) {
        if (spec == null) {
            return;
        }
        sb.append("- 最新总分: ").append(formatDecimal(spec.getActualTotalScore()))
                .append(" / ").append(formatDecimal(spec.getTargetFullScore()))
                .append(" 分，小题总数 ").append(spec.getTotalQuestionCount()).append("\n");
        if (CollectionUtils.isEmpty(spec.getAlerts())) {
            sb.append("- 合规告警: 无\n");
            return;
        }
        sb.append("- 合规告警:\n");
        for (SpecificationAlertVO alert : spec.getAlerts()) {
            sb.append("  * [").append(alert.getLevel()).append("] ")
                    .append(alert.getTitle()).append(": ")
                    .append(alert.getMessage()).append("\n");
        }
    }

    private void appendSectionsOverview(StringBuilder sb, List<PaperSectionVO> sections) {
        sb.append("## 三、大题栏目清单\n");
        if (CollectionUtils.isEmpty(sections)) {
            sb.append("（当前尚未划分大题栏目）\n\n");
            return;
        }
        for (PaperSectionVO sec : sections) {
            sb.append("- sectionId=").append(sec.getId())
                    .append(" | 名称: ").append(safeText(sec.getName()))
                    .append(" | sortOrder=").append(sec.getSortOrder());
            if (StringUtils.hasText(sec.getMaterial())) {
                sb.append(" | 说明: ").append(sec.getMaterial().trim());
            }
            sb.append("\n");
        }
        sb.append("\n");
    }

    private void appendItemsDetail(StringBuilder sb, Map<String, String> itemRenderMap) {
        sb.append("## 四、卷面试题完整清单\n");
        if (itemRenderMap.isEmpty()) {
            sb.append("（当前试卷尚未编排任何试题）\n");
            return;
        }
        for (String rendered : itemRenderMap.values()) {
            sb.append(rendered).append("\n");
        }
    }

    private String renderStandaloneItem(PaperItemVO item,
                                        QuestionBankItemVO q,
                                        String displayNo,
                                        BigDecimal score) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("### [独立题] 题号 ").append(displayNo)
                .append(" | paperItemId=").append(item.getId())
                .append(" | questionId=").append(q.getId())
                .append(" | sectionId=").append(item.getSectionId())
                .append(" (").append(safeText(item.getSectionName())).append(")")
                .append(" | 分值=").append(formatDecimal(score)).append("分\n");
        appendQuestionMetaAndBody(sb, q);
        return sb.toString();
    }

    private String renderGroupHeader(PaperItemVO item, QuestionGroupVO group) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("### [情境题组] paperItemId=").append(item.getId())
                .append(" | groupId=").append(group.getId())
                .append(" | sectionId=").append(item.getSectionId())
                .append(" (").append(safeText(item.getSectionName())).append(")")
                .append(" | 题组总分=").append(formatDecimal(item.getScore())).append("分\n");
        sb.append("- 题组主题: ").append(safeText(group.getTitle())).append("\n");
        if (group.getContextType() != null) {
            sb.append("- 情境类型: ").append(group.getContextType().name())
                    .append("(").append(group.getContextType().getDescription()).append(")\n");
        }
        sb.append("- 共享背景材料:\n").append(safeText(group.getSharedMaterial())).append("\n");
        return sb.toString();
    }

    private String renderSubQuestion(PaperItemVO item,
                                     QuestionBankItemVO sub,
                                     Long slotId,
                                     String displayNo,
                                     BigDecimal score) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("#### [题组子问] 题号 ").append(displayNo)
                .append(" | paperItemId=").append(item.getId())
                .append(" | targetSubQuestionId=").append(slotId);
        if (!Objects.equals(slotId, sub.getId())) {
            sb.append(" | activeQuestionId=").append(sub.getId());
        }
        sb.append(" | 分值=").append(formatDecimal(score)).append("分\n");
        if (StringUtils.hasText(sub.getLocalMaterial())) {
            sb.append("- 局部补充材料:\n").append(sub.getLocalMaterial().trim()).append("\n");
        }
        appendQuestionMetaAndBody(sb, sub);
        return sb.toString();
    }

    private void appendQuestionMetaAndBody(StringBuilder sb, QuestionBankItemVO q) {
        sb.append("- 标签: 题型=").append(q.getQuestionType() != null ? q.getQuestionType().name() : "未分类")
                .append(" | 难度=").append(q.getDifficultyLevel() != null ? q.getDifficultyLevel().name() : "未标注");
        if (q.getDifficultyValue() != null) {
            sb.append("(P=").append(q.getDifficultyValue()).append(")");
        }
        sb.append(" | 认知=").append(q.getCognitiveLevel() != null ? q.getCognitiveLevel().name() : "未标注")
                .append(" | 思维=").append(q.getThinkingLevel() != null ? q.getThinkingLevel().name() : "未标注")
                .append(" | 情境=").append(q.getContextType() != null ? q.getContextType().name() : "未标注")
                .append("\n");
        if (!CollectionUtils.isEmpty(q.getKnowledgePointNames())) {
            sb.append("- 知识点: ").append(String.join("、", q.getKnowledgePointNames())).append("\n");
        }
        if (StringUtils.hasText(q.getCoreCompetencies())) {
            sb.append("- 核心素养: ").append(q.getCoreCompetencies().trim()).append("\n");
        }
        sb.append("- 题干:\n").append(safeText(q.getStem())).append("\n");
        if (StringUtils.hasText(q.getOptions()) && !"[]".equals(q.getOptions().trim())) {
            sb.append("- 选项: ").append(q.getOptions().trim()).append("\n");
        }
        sb.append("- 参考答案: ").append(safeText(q.getAnswer())).append("\n");
        if (StringUtils.hasText(q.getScoringRubric()) && !"[]".equals(q.getScoringRubric().trim())) {
            sb.append("- 评分细则: ").append(q.getScoringRubric().trim()).append("\n");
        }
        if (StringUtils.hasText(q.getAnalysis())) {
            sb.append("- 解析: ").append(q.getAnalysis().trim()).append("\n");
        }
    }

    private void collectQuestionImageSources(QuestionBankItemVO q, List<String> sources) {
        if (q == null) {
            return;
        }
        addIfHasText(sources, q.getLocalMaterial());
        addIfHasText(sources, q.getStem());
        addIfHasText(sources, q.getOptions());
        addIfHasText(sources, q.getAnalysis());
    }

    private void addIfHasText(List<String> list, String text) {
        if (StringUtils.hasText(text)) {
            list.add(text);
        }
    }

    private List<InlineImage> loadInlineImages(List<String> markdownSources) {
        if (CollectionUtils.isEmpty(markdownSources)) {
            return List.of();
        }
        Set<Long> fileIds = new LinkedHashSet<>();
        for (String source : markdownSources) {
            Matcher matcher = FILE_URL_PATTERN.matcher(source);
            while (matcher.find()) {
                try {
                    fileIds.add(Long.parseLong(matcher.group(1)));
                } catch (NumberFormatException ex) {
                    log.debug("忽略非法文件 ID: [raw={}]", matcher.group(1));
                }
            }
        }
        if (fileIds.isEmpty()) {
            return List.of();
        }

        List<InlineImage> result = new ArrayList<>();
        long accumulatedBytes = 0L;
        for (Long fileId : fileIds) {
            if (result.size() >= MAX_FOCUS_IMAGES) {
                log.info("聚焦题位插图数量超过上限 {}，其余插图仅保留 Markdown 引用", MAX_FOCUS_IMAGES);
                break;
            }
            InlineImage loaded = tryLoadSingleImage(fileId, accumulatedBytes);
            if (loaded != null) {
                accumulatedBytes += loaded.byteLength();
                result.add(loaded);
            }
        }
        return result;
    }

    private InlineImage tryLoadSingleImage(Long fileId, long accumulatedBytes) {
        try {
            Optional<FileRecord> recordOpt = fileRecordRepository.findById(fileId);
            if (recordOpt.isEmpty()) {
                log.debug("聚焦题插图记录不存在，降级为纯文本引用: [fileId={}]", fileId);
                return null;
            }
            FileRecord record = recordOpt.get();
            String mimeType = resolveImageMimeType(record);
            if (mimeType == null) {
                return null;
            }
            Resource resource = fileStorageService.getFileResource(record);
            if (resource == null || !resource.exists() || !resource.isReadable()) {
                return null;
            }
            byte[] bytes;
            try (InputStream is = resource.getInputStream()) {
                bytes = is.readAllBytes();
            }
            if (bytes.length == 0 || accumulatedBytes + bytes.length > MAX_FOCUS_IMAGE_TOTAL_BYTES) {
                log.debug("跳过聚焦题插图（空文件或超出 12 MiB 限额）: [fileId={}, bytes={}]", fileId, bytes.length);
                return null;
            }
            String base64 = Base64.getEncoder().encodeToString(bytes);
            String dataUri = "data:" + mimeType + ";base64," + base64;
            return new InlineImage(fileId, "/api/files/" + fileId, mimeType, dataUri, bytes.length);
        } catch (IOException | RuntimeException ex) {
            log.warn("读取聚焦题插图失败，已降级为文本引用: [fileId={}, error={}]", fileId, ex.getMessage());
            return null;
        }
    }

    private String resolveImageMimeType(FileRecord record) {
        String contentType = record.getContentType();
        if (StringUtils.hasText(contentType)) {
            String lower = contentType.trim().toLowerCase(Locale.ROOT);
            if ("image/jpg".equals(lower)) {
                return "image/jpeg";
            }
            if (EXTENSION_TO_MIME.containsValue(lower)) {
                return lower;
            }
        }
        String ext = record.getExtension();
        return StringUtils.hasText(ext)
                ? EXTENSION_TO_MIME.get(ext.trim().toLowerCase(Locale.ROOT))
                : null;
    }

    private boolean isSubHidden(PaperItemVO item, QuestionBankItemVO sub) {
        SubItemOverrideDTO override = SubItemOverrideDTO.resolveFor(
                item.getSubItemOverrides(), sub.getOriginalSubQuestionId(), sub.getId());
        return override != null && Boolean.TRUE.equals(override.getHidden());
    }

    private Long resolveSlotSubId(QuestionBankItemVO sub) {
        return sub.getOriginalSubQuestionId() != null ? sub.getOriginalSubQuestionId() : sub.getId();
    }

    private BigDecimal resolveStandaloneScore(PaperItemVO item, QuestionBankItemVO q) {
        if (item.getScore() != null) {
            return item.getScore();
        }
        return q.getRecommendedScore() != null ? q.getRecommendedScore() : BigDecimal.ZERO;
    }

    private BigDecimal resolveSubScore(PaperItemVO item, QuestionBankItemVO sub) {
        SubItemOverrideDTO override = SubItemOverrideDTO.resolveFor(
                item.getSubItemOverrides(), sub.getOriginalSubQuestionId(), sub.getId());
        if (override != null && override.getScore() != null) {
            return override.getScore();
        }
        return sub.getRecommendedScore() != null ? sub.getRecommendedScore() : BigDecimal.ZERO;
    }

    private String formatDecimal(BigDecimal value) {
        if (value == null) {
            return "未设置";
        }
        return value.stripTrailingZeros().toPlainString();
    }

    private String safeText(String value) {
        return StringUtils.hasText(value) ? value.trim() : "（空）";
    }

    /**
     * 整卷基线快照结果
     */
    public record BaselineSnapshot(
            String snapshotText,
            Map<String, String> itemHashes,
            PaperCompositionVO composition,
            SpecificationTableVO specification
    ) {
    }

    /**
     * 试卷增量变更结果
     */
    public record IncrementalDelta(
            String deltaText,
            Map<String, String> latestHashes,
            PaperCompositionVO composition,
            SpecificationTableVO specification,
            boolean hasChanges
    ) {
    }

    /**
     * 聚焦题位上下文载荷
     */
    public record FocusContextPayload(
            String focusText,
            List<InlineImage> images
    ) {
    }

    /**
     * 内联多模态图片（Base64 Data URI）
     */
    public record InlineImage(
            Long fileId,
            String url,
            String mimeType,
            String dataUri,
            int byteLength
    ) {
    }
}
