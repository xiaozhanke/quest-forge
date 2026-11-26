package com.xiaozhanke.questforge.blueprint;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.blueprint.BlueprintConfigDTO.DifficultyRatioTarget;
import com.xiaozhanke.questforge.blueprint.SpecificationTableVO.DimensionStatVO;
import com.xiaozhanke.questforge.blueprint.SpecificationTableVO.SectionSummaryVO;
import com.xiaozhanke.questforge.constant.enums.CognitiveLevel;
import com.xiaozhanke.questforge.constant.enums.ContextType;
import com.xiaozhanke.questforge.constant.enums.DifficultyLevel;
import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.PaperItemType;
import com.xiaozhanke.questforge.constant.enums.ThinkingLevel;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperQuestion;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.service.PaperService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 多维细目表蓝图引擎服务
 * <p>负责蓝图模板提供、试卷蓝图绑定、基于 PaperItem 的实时细目表统计与上海考试合规校验。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SpecificationTableService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal EASY_THRESHOLD = new BigDecimal("0.75");
    private static final BigDecimal HARD_THRESHOLD = new BigDecimal("0.45");
    private static final BigDecimal RATIO_TOLERANCE = new BigDecimal("10.0");

    private final PaperRepository paperRepository;
    private final PaperQuestionRepository paperQuestionRepository;
    private final KnowledgePointRepository knowledgePointRepository;
    private final PaperService paperService;
    private final ObjectMapper objectMapper;

    /**
     * 获取内置上海标准蓝图模板列表
     *
     * @return 蓝图模板列表
     */
    public List<BlueprintTemplateVO> listTemplates() {
        return BlueprintTemplateCatalog.listTemplates();
    }

    /**
     * 绑定或更新试卷的组卷蓝图配置与考试规格
     *
     * @param paperId 试卷 ID
     * @param dto     蓝图配置请求
     * @return 更新并实时重算后的整卷多维细目表
     */
    @Transactional(rollbackFor = Exception.class)
    public SpecificationTableVO bindBlueprint(Long paperId, BlueprintConfigDTO dto) {
        Paper paper = findPaperOrThrow(paperId);
        BlueprintConfigDTO merged = mergeWithTemplate(dto);

        try {
            paper.setBlueprintConfig(objectMapper.writeValueAsString(merged));
        } catch (JsonProcessingException ex) {
            throw new BusinessException("序列化试卷蓝图配置失败", ex);
        }

        if (merged.getExamSpec() != null) {
            paper.setExamSpec(merged.getExamSpec());
        }
        if (merged.getTargetFullScore() != null) {
            paper.setFullScore(merged.getTargetFullScore());
        }
        if (merged.getTargetDuration() != null) {
            paper.setDuration(merged.getTargetDuration());
        }
        paperRepository.save(paper);

        log.info("绑定试卷蓝图成功: [paperId={}, templateCode={}, examSpec={}]",
                paperId, merged.getTemplateCode(), paper.getExamSpec());
        return computeSpecification(paperId);
    }

    /**
     * 实时计算试卷的多维细目表与合规告警
     *
     * @param paperId 试卷 ID
     * @return 整卷多维细目表视图
     */
    @Transactional(readOnly = true)
    public SpecificationTableVO computeSpecification(Long paperId) {
        Paper paper = findPaperOrThrow(paperId);
        BlueprintConfigDTO blueprint = parseBlueprint(paper.getBlueprintConfig());
        PaperCompositionVO composition = paperService.getPaperComposition(paperId);

        List<SpecificationAlertVO> alerts = new ArrayList<>();
        List<SpecificationRowVO> rows = expandRows(paperId, composition, alerts);
        BigDecimal actualTotalScore = rows.stream()
                .map(SpecificationRowVO::getScore)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal targetFullScore = resolveTargetFullScore(paper, blueprint);
        boolean scoreClosedLoop = targetFullScore != null
                && targetFullScore.compareTo(BigDecimal.ZERO) > 0
                && actualTotalScore.compareTo(targetFullScore) == 0;

        BigDecimal estimatedP = computeWeightedPValue(rows, alerts);
        List<SectionSummaryVO> sectionSummaries = buildSectionSummaries(composition.getSections(), rows);

        List<DimensionStatVO> difficultyStats = buildDifficultyStats(rows, actualTotalScore, blueprint);
        List<DimensionStatVO> cognitiveStats = buildCognitiveStats(rows, actualTotalScore, blueprint);
        List<DimensionStatVO> thinkingStats = buildThinkingStats(rows, actualTotalScore);
        List<DimensionStatVO> contextStats = buildContextStats(rows, actualTotalScore);
        List<DimensionStatVO> competencyStats = buildCompetencyStats(rows, actualTotalScore, blueprint);
        List<DimensionStatVO> kpStats = buildKnowledgePointStats(rows, actualTotalScore);

        validateCompliance(
                rows, actualTotalScore, targetFullScore, estimatedP,
                difficultyStats, competencyStats, blueprint, alerts
        );

        int itemCount = !CollectionUtils.isEmpty(composition.getItems())
                ? composition.getItems().size()
                : rows.size();

        return SpecificationTableVO.builder()
                .paperId(paper.getId())
                .paperTitle(paper.getTitle())
                .subject(paper.getSubject())
                .examSpec(paper.getExamSpec())
                .blueprintConfig(blueprint)
                .targetFullScore(targetFullScore)
                .actualTotalScore(actualTotalScore)
                .scoreClosedLoop(scoreClosedLoop)
                .duration(resolveDuration(paper, blueprint))
                .totalItemCount(itemCount)
                .totalQuestionCount(rows.size())
                .estimatedDifficultyP(estimatedP)
                .sectionSummaries(sectionSummaries)
                .difficultyStats(difficultyStats)
                .cognitiveStats(cognitiveStats)
                .thinkingStats(thinkingStats)
                .contextStats(contextStats)
                .competencyStats(competencyStats)
                .knowledgePointStats(kpStats)
                .rows(rows)
                .alerts(alerts)
                .build();
    }

    private BlueprintConfigDTO mergeWithTemplate(BlueprintConfigDTO dto) {
        if (dto == null) {
            throw new InvalidOperationException("蓝图配置参数不能为空");
        }
        if (!StringUtils.hasText(dto.getTemplateCode())) {
            return dto;
        }
        BlueprintTemplateVO template = BlueprintTemplateCatalog.findByCode(dto.getTemplateCode())
                .orElseThrow(() -> new InvalidOperationException("未找到指定的蓝图模板: " + dto.getTemplateCode()));
        BlueprintConfigDTO base = template.getConfig();
        return BlueprintConfigDTO.builder()
                .templateCode(template.getCode())
                .templateName(StringUtils.hasText(dto.getTemplateName()) ? dto.getTemplateName() : base.getTemplateName())
                .examSpec(dto.getExamSpec() != null ? dto.getExamSpec() : base.getExamSpec())
                .targetFullScore(dto.getTargetFullScore() != null ? dto.getTargetFullScore() : base.getTargetFullScore())
                .targetDuration(dto.getTargetDuration() != null ? dto.getTargetDuration() : base.getTargetDuration())
                .targetDifficultyRatio(dto.getTargetDifficultyRatio() != null
                        ? dto.getTargetDifficultyRatio() : base.getTargetDifficultyRatio())
                .targetPValueMin(dto.getTargetPValueMin() != null ? dto.getTargetPValueMin() : base.getTargetPValueMin())
                .targetPValueMax(dto.getTargetPValueMax() != null ? dto.getTargetPValueMax() : base.getTargetPValueMax())
                .targetCognitiveRatio(dto.getTargetCognitiveRatio() != null
                        ? dto.getTargetCognitiveRatio() : base.getTargetCognitiveRatio())
                .requiredCompetencies(dto.getRequiredCompetencies() != null
                        ? dto.getRequiredCompetencies() : base.getRequiredCompetencies())
                .moduleRatioTargets(dto.getModuleRatioTargets() != null
                        ? dto.getModuleRatioTargets() : base.getModuleRatioTargets())
                .build();
    }

    private List<SpecificationRowVO> expandRows(Long paperId,
                                                PaperCompositionVO composition,
                                                List<SpecificationAlertVO> alerts) {
        List<PaperItemVO> items = composition.getItems();
        if (!CollectionUtils.isEmpty(items)) {
            Map<Long, ModuleType> kpModuleMap = loadKnowledgePointModules(items);
            List<SpecificationRowVO> rows = new ArrayList<>();
            for (PaperItemVO item : items) {
                if (item.getItemType() == PaperItemType.STANDALONE) {
                    expandStandaloneRow(item, kpModuleMap, rows);
                } else if (item.getItemType() == PaperItemType.GROUP) {
                    expandGroupRows(item, kpModuleMap, rows, alerts);
                }
            }
            return rows;
        }
        return expandLegacyPaperQuestions(paperId, composition.getSections());
    }

    private void expandStandaloneRow(PaperItemVO item,
                                     Map<Long, ModuleType> kpModuleMap,
                                     List<SpecificationRowVO> rows) {
        QuestionBankItemVO q = item.getQuestion();
        if (q == null) {
            return;
        }
        BigDecimal score = firstNonNull(item.getScore(), q.getRecommendedScore(), BigDecimal.ZERO);
        rows.add(buildRowFromBankQuestion(item, item.getDisplayNo(), null, q, score, kpModuleMap));
    }

    private void expandGroupRows(PaperItemVO item,
                                 Map<Long, ModuleType> kpModuleMap,
                                 List<SpecificationRowVO> rows,
                                 List<SpecificationAlertVO> alerts) {
        if (item.getGroup() == null || CollectionUtils.isEmpty(item.getGroup().getSubQuestions())) {
            return;
        }
        List<QuestionBankItemVO> allSubs = item.getGroup().getSubQuestions();
        Map<String, SubItemOverrideDTO> overrides = item.getSubItemOverrides();

        List<QuestionBankItemVO> visibleSubs = new ArrayList<>();
        for (QuestionBankItemVO sub : allSubs) {
            SubItemOverrideDTO override = overrides != null ? overrides.get(String.valueOf(sub.getId())) : null;
            if (override == null || !Boolean.TRUE.equals(override.getHidden())) {
                visibleSubs.add(sub);
            }
        }
        if (visibleSubs.isEmpty()) {
            return;
        }

        List<BigDecimal> subScores = resolveGroupSubScores(item, visibleSubs, overrides, alerts);
        String groupTitle = item.getGroup().getTitle();
        for (int i = 0; i < visibleSubs.size(); i++) {
            QuestionBankItemVO sub = visibleSubs.get(i);
            String rowDisplayNo = formatSubDisplayNo(item.getDisplayNo(), sub.getSubOrder(), i + 1);
            rows.add(buildRowFromBankQuestion(item, rowDisplayNo, groupTitle, sub, subScores.get(i), kpModuleMap));
        }
    }

    private List<BigDecimal> resolveGroupSubScores(PaperItemVO item,
                                                   List<QuestionBankItemVO> visibleSubs,
                                                   Map<String, SubItemOverrideDTO> overrides,
                                                   List<SpecificationAlertVO> alerts) {
        List<BigDecimal> rawScores = new ArrayList<>(visibleSubs.size());
        boolean allPresent = true;
        boolean allMissing = true;
        BigDecimal explicitSum = BigDecimal.ZERO;

        for (QuestionBankItemVO sub : visibleSubs) {
            SubItemOverrideDTO override = overrides != null ? overrides.get(String.valueOf(sub.getId())) : null;
            BigDecimal subScore = override != null && override.getScore() != null
                    ? override.getScore()
                    : sub.getRecommendedScore();
            if (subScore == null) {
                allPresent = false;
                rawScores.add(BigDecimal.ZERO);
            } else {
                allMissing = false;
                explicitSum = explicitSum.add(subScore);
                rawScores.add(subScore);
            }
        }

        BigDecimal groupItemScore = item.getScore();
        if (allMissing && groupItemScore != null && groupItemScore.compareTo(BigDecimal.ZERO) > 0) {
            return distributeEvenly(groupItemScore, visibleSubs.size());
        }
        if (allPresent && groupItemScore != null && groupItemScore.compareTo(explicitSum) != 0) {
            alerts.add(SpecificationAlertVO.builder()
                    .level("WARNING")
                    .code("GROUP_SCORE_MISMATCH")
                    .title("题组总分与子问分值之和不一致")
                    .message(String.format("题组【%s】编排总分 %.1f 分与各子问分值之和 %.1f 分不一致，细目表按子问分值之和统计",
                            item.getGroup().getTitle(), groupItemScore, explicitSum))
                    .build());
        }
        return rawScores;
    }

    private List<BigDecimal> distributeEvenly(BigDecimal total, int count) {
        BigDecimal each = total.divide(BigDecimal.valueOf(count), 1, RoundingMode.DOWN);
        List<BigDecimal> result = new ArrayList<>(count);
        BigDecimal allocated = BigDecimal.ZERO;
        for (int i = 0; i < count; i++) {
            if (i == count - 1) {
                result.add(total.subtract(allocated));
            } else {
                result.add(each);
                allocated = allocated.add(each);
            }
        }
        return result;
    }

    private SpecificationRowVO buildRowFromBankQuestion(PaperItemVO item,
                                                        String displayNo,
                                                        String groupTitle,
                                                        QuestionBankItemVO q,
                                                        BigDecimal score,
                                                        Map<Long, ModuleType> kpModuleMap) {
        DifficultyLevel difficultyLevel = resolveDifficultyLevel(q.getDifficultyLevel(), q.getDifficultyValue());
        List<String> competencies = parseStringListJson(q.getCoreCompetencies());
        List<String> kpNames = q.getKnowledgePointNames() != null ? q.getKnowledgePointNames() : List.of();
        List<String> moduleTypes = resolveModuleLabels(q.getKnowledgePointIds(), kpModuleMap);

        return SpecificationRowVO.builder()
                .itemId(item.getId())
                .sectionName(StringUtils.hasText(item.getSectionName()) ? item.getSectionName() : "默认栏目")
                .displayNo(displayNo)
                .itemType(item.getItemType())
                .groupTitle(groupTitle)
                .questionId(q.getId())
                .questionType(q.getQuestionType())
                .questionTypeLabel(q.getQuestionType() != null ? q.getQuestionType().getDescription() : "未分类")
                .score(score)
                .difficultyValue(q.getDifficultyValue())
                .difficultyLevel(difficultyLevel)
                .difficultyLevelLabel(difficultyLevel != null ? difficultyLevel.getDescription() : "未标注")
                .cognitiveLevel(q.getCognitiveLevel())
                .cognitiveLevelLabel(formatCognitiveLabel(q.getCognitiveLevel()))
                .thinkingLevel(q.getThinkingLevel())
                .thinkingLevelLabel(q.getThinkingLevel() != null ? q.getThinkingLevel().getDescription() : "未标注")
                .contextType(q.getContextType())
                .contextTypeLabel(q.getContextType() != null ? q.getContextType().getDescription() : "未标注")
                .coreCompetencies(competencies)
                .knowledgePoints(kpNames)
                .moduleTypes(moduleTypes)
                .stemPreview(abbreviate(q.getStem(), 80))
                .build();
    }

    private List<SpecificationRowVO> expandLegacyPaperQuestions(Long paperId, List<PaperSectionVO> sections) {
        List<PaperQuestion> legacyList = paperQuestionRepository.findByPaperIdOrderBySortOrderAsc(paperId);
        if (CollectionUtils.isEmpty(legacyList)) {
            return Collections.emptyList();
        }
        Map<Long, String> sectionNameMap = sections == null
                ? Collections.emptyMap()
                : sections.stream().collect(Collectors.toMap(PaperSectionVO::getId,
                s -> s.getName() != null ? s.getName() : "默认栏目", (a, b) -> a));

        List<SpecificationRowVO> rows = new ArrayList<>(legacyList.size());
        int index = 1;
        for (PaperQuestion pq : legacyList) {
            DifficultyLevel difficultyLevel = resolveDifficultyLevel(pq.getDifficultyLevel(), pq.getDifficultyValue());
            String displayNo = StringUtils.hasText(pq.getQuestionNo()) ? pq.getQuestionNo() : String.valueOf(index);
            rows.add(SpecificationRowVO.builder()
                    .itemId(pq.getId())
                    .sectionName(pq.getSectionId() != null
                            ? sectionNameMap.getOrDefault(pq.getSectionId(), "默认栏目")
                            : "默认栏目")
                    .displayNo(displayNo)
                    .itemType(PaperItemType.STANDALONE)
                    .questionId(pq.getId())
                    .questionType(pq.getQuestionType())
                    .questionTypeLabel(pq.getQuestionType() != null ? pq.getQuestionType().getDescription() : "未分类")
                    .score(pq.getScore() != null ? pq.getScore() : BigDecimal.ZERO)
                    .difficultyValue(pq.getDifficultyValue())
                    .difficultyLevel(difficultyLevel)
                    .difficultyLevelLabel(difficultyLevel != null ? difficultyLevel.getDescription() : "未标注")
                    .cognitiveLevel(pq.getCognitiveLevel())
                    .cognitiveLevelLabel(formatCognitiveLabel(pq.getCognitiveLevel()))
                    .thinkingLevel(pq.getThinkingLevel())
                    .thinkingLevelLabel(pq.getThinkingLevel() != null ? pq.getThinkingLevel().getDescription() : "未标注")
                    .contextType(null)
                    .contextTypeLabel("未标注")
                    .coreCompetencies(List.of())
                    .knowledgePoints(List.of())
                    .moduleTypes(List.of())
                    .stemPreview(abbreviate(pq.getStem(), 80))
                    .build());
            index++;
        }
        return rows;
    }

    private BigDecimal computeWeightedPValue(List<SpecificationRowVO> rows, List<SpecificationAlertVO> alerts) {
        if (rows.isEmpty()) {
            return null;
        }
        BigDecimal weightedSum = BigDecimal.ZERO;
        BigDecimal scoreSum = BigDecimal.ZERO;
        int missingPCount = 0;

        for (SpecificationRowVO row : rows) {
            BigDecimal pVal = row.getDifficultyValue();
            if (pVal == null) {
                pVal = fallbackPValue(row.getDifficultyLevel());
                if (row.getDifficultyValue() == null) {
                    missingPCount++;
                }
            }
            if (pVal == null) {
                continue;
            }
            BigDecimal weight = row.getScore() != null && row.getScore().compareTo(BigDecimal.ZERO) > 0
                    ? row.getScore()
                    : BigDecimal.ONE;
            weightedSum = weightedSum.add(pVal.multiply(weight));
            scoreSum = scoreSum.add(weight);
        }

        if (missingPCount > 0) {
            alerts.add(SpecificationAlertVO.builder()
                    .level("INFO")
                    .code("MISSING_P_VALUE")
                    .title("部分试题缺少精确预估 P 值")
                    .message("有 " + missingPCount + " 道试题未设置精确 P 值，系统已按难度等级中位参考值参与整卷估算")
                    .build());
        }
        if (scoreSum.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return weightedSum.divide(scoreSum, 2, RoundingMode.HALF_UP);
    }

    private List<SectionSummaryVO> buildSectionSummaries(List<PaperSectionVO> sections, List<SpecificationRowVO> rows) {
        Map<String, SectionAccumulator> accMap = new LinkedHashMap<>();
        if (sections != null) {
            for (PaperSectionVO sec : sections) {
                String name = StringUtils.hasText(sec.getName()) ? sec.getName() : "未命名大题";
                accMap.putIfAbsent(name, new SectionAccumulator(sec.getId(), name));
            }
        }
        for (SpecificationRowVO row : rows) {
            String secName = StringUtils.hasText(row.getSectionName()) ? row.getSectionName() : "默认栏目";
            SectionAccumulator acc = accMap.computeIfAbsent(secName, k -> new SectionAccumulator(null, k));
            acc.add(row.getScore());
        }
        return accMap.values().stream()
                .map(acc -> SectionSummaryVO.builder()
                        .sectionId(acc.sectionId)
                        .sectionName(acc.sectionName)
                        .questionCount(acc.count)
                        .totalScore(acc.score)
                        .build())
                .toList();
    }

    private List<DimensionStatVO> buildDifficultyStats(List<SpecificationRowVO> rows,
                                                       BigDecimal totalScore,
                                                       BlueprintConfigDTO blueprint) {
        Map<String, StatAccumulator> accMap = new LinkedHashMap<>();
        DifficultyRatioTarget ratioTarget = blueprint != null ? blueprint.getTargetDifficultyRatio() : null;
        accMap.put(DifficultyLevel.EASY.name(), new StatAccumulator(
                DifficultyLevel.EASY.name(), DifficultyLevel.EASY.getDescription(),
                ratioTarget != null && ratioTarget.getEasy() != null ? BigDecimal.valueOf(ratioTarget.getEasy()) : null
        ));
        accMap.put(DifficultyLevel.MEDIUM.name(), new StatAccumulator(
                DifficultyLevel.MEDIUM.name(), DifficultyLevel.MEDIUM.getDescription(),
                ratioTarget != null && ratioTarget.getMedium() != null
                        ? BigDecimal.valueOf(ratioTarget.getMedium()) : null
        ));
        accMap.put(DifficultyLevel.HARD.name(), new StatAccumulator(
                DifficultyLevel.HARD.name(), DifficultyLevel.HARD.getDescription(),
                ratioTarget != null && ratioTarget.getHard() != null ? BigDecimal.valueOf(ratioTarget.getHard()) : null
        ));

        for (SpecificationRowVO row : rows) {
            String code = row.getDifficultyLevel() != null ? row.getDifficultyLevel().name() : "UNSET";
            String label = row.getDifficultyLevel() != null ? row.getDifficultyLevel().getDescription() : "未标注";
            accMap.computeIfAbsent(code, k -> new StatAccumulator(k, label, null)).add(row.getScore());
        }
        return toDimensionStats(accMap, totalScore);
    }

    private List<DimensionStatVO> buildCognitiveStats(List<SpecificationRowVO> rows,
                                                      BigDecimal totalScore,
                                                      BlueprintConfigDTO blueprint) {
        Map<String, Integer> targets = blueprint != null && blueprint.getTargetCognitiveRatio() != null
                ? blueprint.getTargetCognitiveRatio() : Collections.emptyMap();
        Map<String, StatAccumulator> accMap = new LinkedHashMap<>();
        for (CognitiveLevel level : CognitiveLevel.values()) {
            Integer target = targets.get(level.name());
            accMap.put(level.name(), new StatAccumulator(
                    level.name(),
                    formatCognitiveLabel(level),
                    target != null ? BigDecimal.valueOf(target) : null
            ));
        }
        for (SpecificationRowVO row : rows) {
            String code = row.getCognitiveLevel() != null ? row.getCognitiveLevel().name() : "UNSET";
            String label = row.getCognitiveLevel() != null ? formatCognitiveLabel(row.getCognitiveLevel()) : "未标注";
            accMap.computeIfAbsent(code, k -> new StatAccumulator(k, label, null)).add(row.getScore());
        }
        return toDimensionStats(accMap, totalScore);
    }

    private List<DimensionStatVO> buildThinkingStats(List<SpecificationRowVO> rows, BigDecimal totalScore) {
        Map<String, StatAccumulator> accMap = new LinkedHashMap<>();
        for (ThinkingLevel level : ThinkingLevel.values()) {
            accMap.put(level.name(), new StatAccumulator(level.name(), level.getDescription(), null));
        }
        for (SpecificationRowVO row : rows) {
            String code = row.getThinkingLevel() != null ? row.getThinkingLevel().name() : "UNSET";
            String label = row.getThinkingLevel() != null ? row.getThinkingLevel().getDescription() : "未标注";
            accMap.computeIfAbsent(code, k -> new StatAccumulator(k, label, null)).add(row.getScore());
        }
        return toDimensionStats(accMap, totalScore);
    }

    private List<DimensionStatVO> buildContextStats(List<SpecificationRowVO> rows, BigDecimal totalScore) {
        Map<String, StatAccumulator> accMap = new LinkedHashMap<>();
        for (ContextType type : ContextType.values()) {
            accMap.put(type.name(), new StatAccumulator(type.name(), type.getDescription(), null));
        }
        for (SpecificationRowVO row : rows) {
            String code = row.getContextType() != null ? row.getContextType().name() : "UNSET";
            String label = row.getContextType() != null ? row.getContextType().getDescription() : "未标注";
            accMap.computeIfAbsent(code, k -> new StatAccumulator(k, label, null)).add(row.getScore());
        }
        return toDimensionStats(accMap, totalScore);
    }

    private List<DimensionStatVO> buildCompetencyStats(List<SpecificationRowVO> rows,
                                                       BigDecimal totalScore,
                                                       BlueprintConfigDTO blueprint) {
        Map<String, StatAccumulator> accMap = new LinkedHashMap<>();
        if (blueprint != null && !CollectionUtils.isEmpty(blueprint.getRequiredCompetencies())) {
            for (String required : blueprint.getRequiredCompetencies()) {
                if (StringUtils.hasText(required)) {
                    String trimmed = required.trim();
                    accMap.putIfAbsent(trimmed, new StatAccumulator(trimmed, trimmed, null));
                }
            }
        }
        for (SpecificationRowVO row : rows) {
            if (CollectionUtils.isEmpty(row.getCoreCompetencies())) {
                continue;
            }
            for (String comp : row.getCoreCompetencies()) {
                if (StringUtils.hasText(comp)) {
                    String trimmed = comp.trim();
                    accMap.computeIfAbsent(trimmed, k -> new StatAccumulator(k, k, null)).add(row.getScore());
                }
            }
        }
        return toDimensionStats(accMap, totalScore);
    }

    private List<DimensionStatVO> buildKnowledgePointStats(List<SpecificationRowVO> rows, BigDecimal totalScore) {
        Map<String, StatAccumulator> accMap = new LinkedHashMap<>();
        for (SpecificationRowVO row : rows) {
            if (CollectionUtils.isEmpty(row.getKnowledgePoints())) {
                continue;
            }
            for (String kpName : row.getKnowledgePoints()) {
                if (StringUtils.hasText(kpName)) {
                    String trimmed = kpName.trim();
                    accMap.computeIfAbsent(trimmed, k -> new StatAccumulator(k, k, null)).add(row.getScore());
                }
            }
        }
        return toDimensionStats(accMap, totalScore);
    }

    private List<DimensionStatVO> toDimensionStats(Map<String, StatAccumulator> accMap, BigDecimal totalScore) {
        return accMap.values().stream()
                .map(acc -> DimensionStatVO.builder()
                        .code(acc.code)
                        .label(acc.label)
                        .questionCount(acc.count)
                        .score(acc.score)
                        .actualRatio(calculatePercent(acc.score, totalScore))
                        .targetRatio(acc.targetRatio)
                        .build())
                .toList();
    }

    private void validateCompliance(List<SpecificationRowVO> rows,
                                    BigDecimal actualTotalScore,
                                    BigDecimal targetFullScore,
                                    BigDecimal estimatedP,
                                    List<DimensionStatVO> difficultyStats,
                                    List<DimensionStatVO> competencyStats,
                                    BlueprintConfigDTO blueprint,
                                    List<SpecificationAlertVO> alerts) {
        if (rows.isEmpty()) {
            alerts.add(SpecificationAlertVO.builder()
                    .level("WARNING")
                    .code("EMPTY_PAPER")
                    .title("试卷尚未编排试题")
                    .message("当前试卷下暂无有效编排试题，请从题库或试题篮添加独立题或情境题组")
                    .build());
            return;
        }

        if (targetFullScore != null && targetFullScore.compareTo(BigDecimal.ZERO) > 0
                && actualTotalScore.compareTo(targetFullScore) != 0) {
            BigDecimal diff = actualTotalScore.subtract(targetFullScore);
            String diffText = diff.compareTo(BigDecimal.ZERO) > 0 ? "+" + diff : diff.toString();
            alerts.add(SpecificationAlertVO.builder()
                    .level("ERROR")
                    .code("SCORE_MISMATCH")
                    .title("卷面总分未闭环")
                    .message(String.format("当前卷面实际总分为 %.1f 分，与目标满分 %.1f 分存在偏差（%s 分）",
                            actualTotalScore, targetFullScore, diffText))
                    .build());
        }

        if (blueprint == null) {
            return;
        }

        for (DimensionStatVO stat : difficultyStats) {
            if (stat.getTargetRatio() != null && stat.getActualRatio() != null
                    && stat.getActualRatio().subtract(stat.getTargetRatio()).abs().compareTo(RATIO_TOLERANCE) > 0) {
                alerts.add(SpecificationAlertVO.builder()
                        .level("WARNING")
                        .code("DIFFICULTY_RATIO_DEVIATION")
                        .title("难易比例偏离蓝图目标")
                        .message(String.format("【%s】实际占比为 %.1f%%，与蓝图目标 %.1f%% 偏离超过 10 个百分点",
                                stat.getLabel(), stat.getActualRatio(), stat.getTargetRatio()))
                        .build());
            }
        }

        if (estimatedP != null && blueprint.getTargetPValueMin() != null && blueprint.getTargetPValueMax() != null
                && (estimatedP.compareTo(blueprint.getTargetPValueMin()) < 0
                || estimatedP.compareTo(blueprint.getTargetPValueMax()) > 0)) {
            alerts.add(SpecificationAlertVO.builder()
                    .level("WARNING")
                    .code("P_VALUE_OUT_OF_RANGE")
                    .title("整卷预估 P 值超出蓝图建议区间")
                    .message(String.format("当前整卷加权预估 P 值为 %.2f，建议控制在 %.2f ~ %.2f 之间",
                            estimatedP, blueprint.getTargetPValueMin(), blueprint.getTargetPValueMax()))
                    .build());
        }

        List<String> missingCompetencies = competencyStats.stream()
                .filter(stat -> stat.getQuestionCount() == 0)
                .map(DimensionStatVO::getLabel)
                .toList();
        if (!missingCompetencies.isEmpty()) {
            alerts.add(SpecificationAlertVO.builder()
                    .level("WARNING")
                    .code("COMPETENCY_MISSING")
                    .title("核心素养覆盖不完整")
                    .message("以下蓝图要求的核心素养当前尚未覆盖：" + String.join("、", missingCompetencies))
                    .build());
        }
    }

    private BigDecimal calculatePercent(BigDecimal part, BigDecimal total) {
        if (total == null || total.compareTo(BigDecimal.ZERO) <= 0 || part == null) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }
        return part.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP);
    }

    private BlueprintConfigDTO parseBlueprint(String rawJson) {
        if (!StringUtils.hasText(rawJson)) {
            return null;
        }
        try {
            return objectMapper.readValue(rawJson, BlueprintConfigDTO.class);
        } catch (JsonProcessingException ex) {
            log.warn("解析试卷 blueprintConfig JSON 失败: [error={}]", ex.getMessage());
            return null;
        }
    }

    private BigDecimal resolveTargetFullScore(Paper paper, BlueprintConfigDTO blueprint) {
        if (blueprint != null && blueprint.getTargetFullScore() != null) {
            return blueprint.getTargetFullScore();
        }
        return paper.getFullScore();
    }

    private Integer resolveDuration(Paper paper, BlueprintConfigDTO blueprint) {
        if (paper.getDuration() != null) {
            return paper.getDuration();
        }
        return blueprint != null ? blueprint.getTargetDuration() : null;
    }

    private Map<Long, ModuleType> loadKnowledgePointModules(List<PaperItemVO> items) {
        Set<Long> kpIds = new LinkedHashSet<>();
        for (PaperItemVO item : items) {
            if (item.getQuestion() != null && !CollectionUtils.isEmpty(item.getQuestion().getKnowledgePointIds())) {
                kpIds.addAll(item.getQuestion().getKnowledgePointIds());
            }
            if (item.getGroup() != null && !CollectionUtils.isEmpty(item.getGroup().getSubQuestions())) {
                for (QuestionBankItemVO sub : item.getGroup().getSubQuestions()) {
                    if (!CollectionUtils.isEmpty(sub.getKnowledgePointIds())) {
                        kpIds.addAll(sub.getKnowledgePointIds());
                    }
                }
            }
        }
        if (kpIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return knowledgePointRepository.findAllById(kpIds).stream()
                .filter(kp -> kp.getModuleType() != null)
                .collect(Collectors.toMap(KnowledgePoint::getId, KnowledgePoint::getModuleType, (a, b) -> a));
    }

    private List<String> resolveModuleLabels(List<Long> kpIds, Map<Long, ModuleType> kpModuleMap) {
        if (CollectionUtils.isEmpty(kpIds) || kpModuleMap.isEmpty()) {
            return List.of();
        }
        return kpIds.stream()
                .map(kpModuleMap::get)
                .filter(Objects::nonNull)
                .map(ModuleType::getDescription)
                .distinct()
                .toList();
    }

    private List<String> parseStringListJson(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("[")) {
            try {
                List<String> list = objectMapper.readValue(trimmed, new TypeReference<List<String>>() {
                });
                return list.stream().filter(StringUtils::hasText).map(String::trim).distinct().toList();
            } catch (JsonProcessingException ex) {
                log.debug("解析核心素养 JSON 数组失败，退回分隔符解析: [raw={}]", trimmed);
            }
        }
        return Arrays.stream(trimmed.split("[,，、]"))
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();
    }

    private DifficultyLevel resolveDifficultyLevel(DifficultyLevel explicit, BigDecimal pValue) {
        if (explicit != null) {
            return explicit;
        }
        if (pValue == null) {
            return null;
        }
        if (pValue.compareTo(EASY_THRESHOLD) >= 0) {
            return DifficultyLevel.EASY;
        }
        if (pValue.compareTo(HARD_THRESHOLD) <= 0) {
            return DifficultyLevel.HARD;
        }
        return DifficultyLevel.MEDIUM;
    }

    private BigDecimal fallbackPValue(DifficultyLevel level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case EASY -> new BigDecimal("0.85");
            case MEDIUM -> new BigDecimal("0.60");
            case HARD -> new BigDecimal("0.35");
        };
    }

    private String formatCognitiveLabel(CognitiveLevel level) {
        if (level == null) {
            return "未标注";
        }
        return level.getCode() + " " + level.getDescription();
    }

    private String formatSubDisplayNo(String groupDisplayNo, Integer subOrder, int fallbackIndex) {
        int order = subOrder != null && subOrder > 0 ? subOrder : fallbackIndex;
        if (StringUtils.hasText(groupDisplayNo)) {
            return groupDisplayNo + "(" + order + ")";
        }
        return "(" + order + ")";
    }

    private String abbreviate(String text, int maxLength) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= maxLength ? clean : clean.substring(0, maxLength) + "...";
    }

    private BigDecimal firstNonNull(BigDecimal... values) {
        for (BigDecimal v : values) {
            if (v != null) {
                return v;
            }
        }
        return BigDecimal.ZERO;
    }

    private Paper findPaperOrThrow(Long id) {
        return paperRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("试卷不存在或已被删除"));
    }

    private static final class SectionAccumulator {
        private final Long sectionId;
        private final String sectionName;
        private int count;
        private BigDecimal score = BigDecimal.ZERO;

        private SectionAccumulator(Long sectionId, String sectionName) {
            this.sectionId = sectionId;
            this.sectionName = sectionName;
        }

        private void add(BigDecimal itemScore) {
            this.count++;
            if (itemScore != null) {
                this.score = this.score.add(itemScore);
            }
        }
    }

    private static final class StatAccumulator {
        private final String code;
        private final String label;
        private final BigDecimal targetRatio;
        private int count;
        private BigDecimal score = BigDecimal.ZERO;

        private StatAccumulator(String code, String label, BigDecimal targetRatio) {
            this.code = code;
            this.label = label;
            this.targetRatio = targetRatio;
        }

        private void add(BigDecimal itemScore) {
            this.count++;
            if (itemScore != null) {
                this.score = this.score.add(itemScore);
            }
        }
    }

}
