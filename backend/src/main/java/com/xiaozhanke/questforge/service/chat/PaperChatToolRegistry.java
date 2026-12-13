package com.xiaozhanke.questforge.service.chat;

import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.ContextType;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.enums.ThinkingLevel;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.QuestionQueryDTO;
import com.xiaozhanke.questforge.model.entity.KnowledgePoint;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.model.vo.SpecificationRowVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;
import com.xiaozhanke.questforge.repository.KnowledgePointRepository;
import com.xiaozhanke.questforge.service.QuestionBankService;
import com.xiaozhanke.questforge.service.SpecificationTableService;
import com.xiaozhanke.questforge.util.EnumNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 组卷 AI 命题助手工具注册表与安全执行器。
 *
 * <p>严格区分两类工具以保障公共题库安全：
 * 1. 只读查询工具（3 个）：{@code get_paper_specification}、{@code search_question_bank}、{@code get_question_detail}，
 * 由后端 Tool Loop 自动执行并回传结果；
 * 2. 写操作提案工具（4 个）：{@code propose_update_question}、{@code propose_update_group_material}、
 * {@code propose_create_question}、{@code propose_replace_from_bank}，绝不直接改写题库或试卷，
 * 仅完成枚举归一化、槽位校验与 {@code baseHash} 防脏写摘要生成，产出待教师确认的 Proposal 提案卡片。
 *
 * @author xiaozhanke
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaperChatToolRegistry {

    public static final String TOOL_GET_PAPER_SPECIFICATION = "get_paper_specification";
    public static final String TOOL_SEARCH_QUESTION_BANK = "search_question_bank";
    public static final String TOOL_GET_QUESTION_DETAIL = "get_question_detail";

    public static final String TOOL_PROPOSE_UPDATE_QUESTION = "propose_update_question";
    public static final String TOOL_PROPOSE_UPDATE_GROUP_MATERIAL = "propose_update_group_material";
    public static final String TOOL_PROPOSE_CREATE_QUESTION = "propose_create_question";
    public static final String TOOL_PROPOSE_REPLACE_FROM_BANK = "propose_replace_from_bank";

    public static final String TOOL_WEB_SEARCH = "deepseek_web_search";
    public static final String TOOL_READ_URL = "deepseek_read_url";

    public static final String PROPOSAL_UPDATE_QUESTION = "UPDATE_QUESTION";
    public static final String PROPOSAL_UPDATE_GROUP_MATERIAL = "UPDATE_GROUP_MATERIAL";
    public static final String PROPOSAL_CREATE_QUESTION = "CREATE_QUESTION";
    public static final String PROPOSAL_REPLACE_FROM_BANK = "REPLACE_FROM_BANK";

    private static final int DEFAULT_SEARCH_LIMIT = 8;
    private static final int MAX_SEARCH_LIMIT = 8;
    private static final int PREVIEW_MAX_CHARS = 180;

    /**
     * 与合法 JSON 转义字母（b/f/n/r/t）冲突的常见 LaTeX 命令前缀，用于修复工具参数中的单反斜杠漏转义
     */
    private static final Pattern COLLIDING_LATEX_CMD_PATTERN = Pattern.compile(
            "^(?:frac|forall|flat|text|textbf|textit|times|theta|triangle|tfrac|tau|tan|to"
                    + "|rightarrow|right|rho|rm|beta|begin|bar|boxed|big|binom|neq|nabla|nu)(?![a-zA-Z])"
    );

    private static final List<String> QUESTION_TYPE_ENUM = List.of(
            "SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE",
            "FILL_IN_THE_BLANK", "NUMBER_SELECTION", "ESSAY"
    );
    private static final List<String> DIFFICULTY_ENUM = List.of("EASY", "MEDIUM", "HARD");
    private static final List<String> COGNITIVE_ENUM = List.of("REMEMBER", "UNDERSTAND", "APPLY", "ANALYZE");
    private static final List<String> THINKING_ENUM = List.of("LEVEL_1", "LEVEL_2", "LEVEL_3");
    private static final List<String> CONTEXT_ENUM = List.of(
            "PURE_DISCIPLINE", "PERSONAL_LIFE", "SOCIAL_PRODUCTION", "ACADEMIC_FRONTIER"
    );

    private final SpecificationTableService specificationTableService;
    private final QuestionBankService questionBankService;
    private final KnowledgePointRepository knowledgePointRepository;
    private final PaperContextSnapshotBuilder snapshotBuilder;
    private final ObjectMapper objectMapper;

    /**
     * 构建发送给 DeepSeek {@code /chat/completions} 的 {@code tools} 数组
     *
     * @param webSearchEnabled 是否开启 DeepSeek 内置联网搜索与读链接工具
     * @return 工具定义列表
     */
    public List<Map<String, Object>> buildToolDefinitions(boolean webSearchEnabled) {
        List<Map<String, Object>> tools = new ArrayList<>();
        tools.add(buildGetPaperSpecTool());
        tools.add(buildSearchQuestionBankTool());
        tools.add(buildGetQuestionDetailTool());
        tools.add(buildProposeUpdateQuestionTool());
        tools.add(buildProposeUpdateGroupMaterialTool());
        tools.add(buildProposeCreateQuestionTool());
        tools.add(buildProposeReplaceFromBankTool());
        if (webSearchEnabled) {
            tools.add(Map.of("type", TOOL_WEB_SEARCH));
            tools.add(Map.of("type", TOOL_READ_URL));
        }
        return tools;
    }

    /**
     * 获取面向前端 SSE {@code tool_status} 展示的中文进度文案
     *
     * @param toolName 工具名称
     * @return 中文状态说明
     */
    public String resolveToolLabel(String toolName) {
        if (!StringUtils.hasText(toolName)) {
            return "正在执行工具调用...";
        }
        return switch (toolName) {
            case TOOL_GET_PAPER_SPECIFICATION -> "正在分析当前多维细目表...";
            case TOOL_SEARCH_QUESTION_BANK -> "正在检索题库候选试题...";
            case TOOL_GET_QUESTION_DETAIL -> "正在读取试题完整详情...";
            case TOOL_PROPOSE_UPDATE_QUESTION -> "正在生成试题精修提案...";
            case TOOL_PROPOSE_UPDATE_GROUP_MATERIAL -> "正在生成情境材料改写提案...";
            case TOOL_PROPOSE_CREATE_QUESTION -> "正在生成新增试题提案...";
            case TOOL_PROPOSE_REPLACE_FROM_BANK -> "正在生成题库换题提案...";
            case TOOL_WEB_SEARCH -> "正在联网检索最新资料...";
            case TOOL_READ_URL -> "正在阅读参考网页内容...";
            default -> "正在执行工具 " + toolName + "...";
        };
    }

    /**
     * 执行单个自定义工具调用（只读工具查库返回 JSON；提案工具校验参数并生成 Proposal，不落库改母题）
     *
     * @param paperId          当前试卷 ID
     * @param composition      当前最新试卷编排视图
     * @param toolName         工具名称
     * @param rawArgumentsJson 模型传入的 JSON 参数文本
     * @return 工具执行结果（含回传给模型的 output 与可选生成的提案）
     */
    public ToolExecutionResult execute(Long paperId,
                                       PaperCompositionVO composition,
                                       String toolName,
                                       String rawArgumentsJson) {
        JsonNode args;
        try {
            args = StringUtils.hasText(rawArgumentsJson)
                    ? objectMapper.readTree(repairLatexEscapesInRawJson(rawArgumentsJson))
                    : objectMapper.createObjectNode();
        } catch (JacksonException ex) {
            log.warn("工具调用参数 JSON 解析失败: [toolName={}, error={}]", toolName, ex.getMessage());
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "工具参数 JSON 格式非法，请检查后重试：" + ex.getMessage()
            )));
        }

        return switch (toolName) {
            case TOOL_GET_PAPER_SPECIFICATION -> executeGetPaperSpecification(paperId);
            case TOOL_SEARCH_QUESTION_BANK -> executeSearchQuestionBank(composition, args);
            case TOOL_GET_QUESTION_DETAIL -> executeGetQuestionDetail(args);
            case TOOL_PROPOSE_UPDATE_QUESTION -> executeProposeUpdateQuestion(composition, args);
            case TOOL_PROPOSE_UPDATE_GROUP_MATERIAL -> executeProposeUpdateGroupMaterial(composition, args);
            case TOOL_PROPOSE_CREATE_QUESTION -> executeProposeCreateQuestion(composition, args);
            case TOOL_PROPOSE_REPLACE_FROM_BANK -> executeProposeReplaceFromBank(composition, args);
            default -> ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "未知工具名称: " + toolName
            )));
        };
    }

    private ToolExecutionResult executeGetPaperSpecification(Long paperId) {
        SpecificationTableVO spec = specificationTableService.computeSpecification(paperId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paperId", String.valueOf(spec.getPaperId()));
        result.put("paperTitle", spec.getPaperTitle());
        result.put("subject", spec.getSubject() != null ? spec.getSubject().name() : null);
        result.put("paperType", spec.getPaperType() != null ? spec.getPaperType().name() : null);
        result.put("targetFullScore", spec.getTargetFullScore());
        result.put("actualTotalScore", spec.getActualTotalScore());
        result.put("scoreClosedLoop", spec.isScoreClosedLoop());
        result.put("duration", spec.getDuration());
        result.put("totalItemCount", spec.getTotalItemCount());
        result.put("totalQuestionCount", spec.getTotalQuestionCount());
        result.put("estimatedDifficultyP", spec.getEstimatedDifficultyP());
        result.put("sectionSummaries", spec.getSectionSummaries());
        result.put("difficultyStats", spec.getDifficultyStats());
        result.put("cognitiveStats", spec.getCognitiveStats());
        result.put("thinkingStats", spec.getThinkingStats());
        result.put("contextStats", spec.getContextStats());
        result.put("competencyStats", spec.getCompetencyStats());
        result.put("knowledgePointStats", spec.getKnowledgePointStats());
        result.put("alerts", spec.getAlerts());

        List<Map<String, Object>> compactRows = new ArrayList<>();
        if (!CollectionUtils.isEmpty(spec.getRows())) {
            for (SpecificationRowVO row : spec.getRows()) {
                Map<String, Object> rowMap = new LinkedHashMap<>();
                rowMap.put("itemId", row.getItemId() != null ? String.valueOf(row.getItemId()) : null);
                rowMap.put("displayNo", row.getDisplayNo());
                rowMap.put("sectionName", row.getSectionName());
                rowMap.put("questionId", row.getQuestionId() != null ? String.valueOf(row.getQuestionId()) : null);
                rowMap.put("questionType", row.getQuestionType() != null ? row.getQuestionType().name() : null);
                rowMap.put("score", row.getScore());
                rowMap.put("difficultyLevel", row.getDifficultyLevel() != null ? row.getDifficultyLevel().name() : null);
                rowMap.put("difficultyValue", row.getDifficultyValue());
                rowMap.put("cognitiveLevel", row.getCognitiveLevel() != null ? row.getCognitiveLevel().name() : null);
                rowMap.put("knowledgePoints", row.getKnowledgePoints());
                rowMap.put("coreCompetencies", row.getCoreCompetencies());
                compactRows.add(rowMap);
            }
        }
        result.put("rows", compactRows);
        return ToolExecutionResult.readOnly(toJson(result));
    }

    private ToolExecutionResult executeSearchQuestionBank(PaperCompositionVO composition, JsonNode args) {
        QuestionQueryDTO query = new QuestionQueryDTO();
        Subject defaultSubject = composition != null ? composition.getSubject() : null;
        Subject subject = EnumNormalizer.parseSubject(getText(args, "subject"), defaultSubject);
        query.setSubject(subject);

        String rawType = getText(args, "questionType");
        if (StringUtils.hasText(rawType)) {
            query.setQuestionType(EnumNormalizer.parseQuestionType(rawType, false));
        }
        DifficultyLevel diff = EnumNormalizer.parseDifficultyLevel(getText(args, "difficultyLevel"), null);
        if (diff != null) {
            query.setDifficultyLevel(diff);
        }
        CognitiveLevel cognitive = EnumNormalizer.parseCognitiveLevel(getText(args, "cognitiveLevel"));
        if (cognitive != null) {
            query.setCognitiveLevel(cognitive);
        }

        String keyword = getText(args, "keyword");
        String kpName = getText(args, "knowledgePointName");
        if (StringUtils.hasText(kpName)) {
            Long matchedKpId = matchKnowledgePointId(subject, kpName);
            if (matchedKpId != null) {
                query.setKnowledgePointId(matchedKpId);
            } else if (!StringUtils.hasText(keyword)) {
                keyword = kpName;
            }
        }
        if (StringUtils.hasText(keyword)) {
            query.setKeyword(keyword.trim());
        }

        int limit = resolveSearchLimit(args);
        PageRequest pageable = PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "updateTime"));
        String targetType = getText(args, "targetType");
        if ("GROUP".equalsIgnoreCase(targetType)) {
            PageResult<QuestionGroupVO> page = questionBankService.queryGroups(query, pageable);
            List<Map<String, Object>> groups = new ArrayList<>();
            for (QuestionGroupVO g : page.getContent()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("groupId", String.valueOf(g.getId()));
                item.put("title", g.getTitle());
                item.put("contextType", g.getContextType() != null ? g.getContextType().name() : null);
                item.put("sharedMaterialPreview", abbreviate(g.getSharedMaterial(), PREVIEW_MAX_CHARS));
                item.put("subQuestionCount", g.getSubQuestions() != null ? g.getSubQuestions().size() : 0);
                item.put("sourceYear", g.getSourceYear());
                item.put("sourceRegion", g.getSourceRegion());
                groups.add(item);
            }
            return ToolExecutionResult.readOnly(toJson(Map.of(
                    "targetType", "GROUP",
                    "total", page.getTotalElements(),
                    "items", groups
            )));
        }

        PageResult<QuestionBankItemVO> page = questionBankService.queryQuestions(query, pageable);
        List<Map<String, Object>> questions = new ArrayList<>();
        for (QuestionBankItemVO q : page.getContent()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("questionId", String.valueOf(q.getId()));
            item.put("groupId", q.getGroupId() != null ? String.valueOf(q.getGroupId()) : null);
            item.put("groupTitle", q.getGroupTitle());
            item.put("questionType", q.getQuestionType() != null ? q.getQuestionType().name() : null);
            item.put("stemPreview", abbreviate(q.getStem(), PREVIEW_MAX_CHARS));
            item.put("recommendedScore", q.getRecommendedScore());
            item.put("difficultyLevel", q.getDifficultyLevel() != null ? q.getDifficultyLevel().name() : null);
            item.put("difficultyValue", q.getDifficultyValue());
            item.put("cognitiveLevel", q.getCognitiveLevel() != null ? q.getCognitiveLevel().name() : null);
            item.put("thinkingLevel", q.getThinkingLevel() != null ? q.getThinkingLevel().name() : null);
            item.put("contextType", q.getContextType() != null ? q.getContextType().name() : null);
            item.put("knowledgePointNames", q.getKnowledgePointNames());
            item.put("coreCompetencies", q.getCoreCompetencies());
            item.put("sourceYear", q.getSourceYear());
            item.put("sourceRegion", q.getSourceRegion());
            questions.add(item);
        }
        return ToolExecutionResult.readOnly(toJson(Map.of(
                "targetType", "QUESTION",
                "total", page.getTotalElements(),
                "items", questions
        )));
    }

    private ToolExecutionResult executeGetQuestionDetail(JsonNode args) {
        Long groupId = getLong(args, "groupId");
        Long questionId = getLong(args, "questionId");
        if (groupId == null && questionId == null) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "必须提供 questionId 或 groupId 至少其一"
            )));
        }
        try {
            if (groupId != null) {
                QuestionGroupVO group = questionBankService.getGroup(groupId);
                return ToolExecutionResult.readOnly(toJson(buildGroupDetailMap(group)));
            }
            QuestionBankItemVO question = questionBankService.getQuestion(questionId);
            return ToolExecutionResult.readOnly(toJson(buildQuestionDetailMap(question)));
        } catch (ResourceNotFoundException ex) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", ex.getMessage()
            )));
        }
    }

    private ToolExecutionResult executeProposeUpdateQuestion(PaperCompositionVO composition, JsonNode args) {
        Long targetPaperItemId = getLong(args, "targetPaperItemId");
        Long targetSubQuestionId = getLong(args, "targetSubQuestionId");
        String summary = getText(args, "summary");
        String stem = getText(args, "stem");
        String answer = getText(args, "answer");
        String analysis = getText(args, "analysis");

        if (targetPaperItemId == null || !StringUtils.hasText(stem) || !StringUtils.hasText(answer)) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "propose_update_question 缺少必要参数（targetPaperItemId / stem / answer）"
            )));
        }

        PaperItemVO targetItem = snapshotBuilder.findPaperItem(composition, targetPaperItemId);
        if (targetItem == null) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "当前试卷中未找到 targetPaperItemId=" + targetPaperItemId
            )));
        }

        QuestionBankItemVO targetQuestion;
        Long resolvedSlotSubId = null;
        if (targetItem.getItemType() == PaperItemType.STANDALONE) {
            targetQuestion = targetItem.getQuestion();
        } else {
            if (targetSubQuestionId == null) {
                return ToolExecutionResult.error(toJson(Map.of(
                        "ok", false,
                        "error", "目标项属于情境题组，精修其中子问必须提供 targetSubQuestionId"
                )));
            }
            targetQuestion = snapshotBuilder.findSubQuestion(targetItem, targetSubQuestionId);
            if (targetQuestion != null) {
                resolvedSlotSubId = targetQuestion.getOriginalSubQuestionId() != null
                        ? targetQuestion.getOriginalSubQuestionId()
                        : targetQuestion.getId();
            }
        }
        if (targetQuestion == null) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "未在当前试卷定位到目标试题（paperItemId=" + targetPaperItemId
                            + ", subQuestionId=" + targetSubQuestionId + "）"
            )));
        }

        String baseHash = PaperContextSnapshotBuilder.computeQuestionBaseHash(targetQuestion);
        String normalizedOptionsJson = normalizeOptionsJson(args.get("options"));
        boolean hasOptions = StringUtils.hasText(normalizedOptionsJson) && !"[]".equals(normalizedOptionsJson);
        QuestionType questionType = StringUtils.hasText(getText(args, "questionType"))
                ? EnumNormalizer.parseQuestionType(getText(args, "questionType"), hasOptions)
                : targetQuestion.getQuestionType();
        BigDecimal difficultyValue = EnumNormalizer.normalizeDifficultyValue(getDecimal(args, "difficultyValue"));
        DifficultyLevel difficultyLevel = EnumNormalizer.parseDifficultyLevel(
                getText(args, "difficultyLevel"),
                difficultyValue != null ? difficultyValue : targetQuestion.getDifficultyValue()
        );
        CognitiveLevel cognitiveLevel = EnumNormalizer.parseCognitiveLevel(getText(args, "cognitiveLevel"));
        ThinkingLevel thinkingLevel = EnumNormalizer.parseThinkingLevel(getText(args, "thinkingLevel"));
        ContextType contextType = parseContextTypeEnum(getText(args, "contextType"));
        String scoringRubricJson = normalizeScoringRubricJson(args.get("scoringRubric"));
        List<String> kpNames = getStringList(args, "knowledgePointNames");
        List<String> competencies = getStringList(args, "coreCompetencies");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetPaperItemId", String.valueOf(targetItem.getId()));
        if (resolvedSlotSubId != null) {
            payload.put("targetSubQuestionId", String.valueOf(resolvedSlotSubId));
        }
        String displayNo = getText(args, "displayNo");
        if (StringUtils.hasText(displayNo)) {
            payload.put("displayNo", displayNo.trim());
        } else if (StringUtils.hasText(targetItem.getDisplayNo())) {
            payload.put("displayNo", targetItem.getDisplayNo());
        }
        if (questionType != null) {
            payload.put("questionType", questionType.name());
        }
        String localMaterial = getText(args, "localMaterial");
        if (StringUtils.hasText(localMaterial)) {
            payload.put("localMaterial", localMaterial.trim());
        }
        payload.put("stem", stem.trim());
        if (normalizedOptionsJson != null) {
            payload.put("options", normalizedOptionsJson);
        }
        payload.put("answer", answer.trim());
        payload.put("analysis", StringUtils.hasText(analysis) ? analysis.trim() : "");
        if (scoringRubricJson != null) {
            payload.put("scoringRubric", scoringRubricJson);
        }
        if (difficultyLevel != null) {
            payload.put("difficultyLevel", difficultyLevel.name());
        }
        if (difficultyValue != null) {
            payload.put("difficultyValue", difficultyValue);
        }
        if (cognitiveLevel != null) {
            payload.put("cognitiveLevel", cognitiveLevel.name());
        }
        if (thinkingLevel != null) {
            payload.put("thinkingLevel", thinkingLevel.name());
        }
        if (contextType != null) {
            payload.put("contextType", contextType.name());
        }
        if (!kpNames.isEmpty()) {
            payload.put("knowledgePointNames", kpNames);
            List<Long> matchedIds = resolveKnowledgePointIds(composition.getSubject(), kpNames);
            if (!matchedIds.isEmpty()) {
                payload.put("knowledgePointIds", matchedIds.stream().map(String::valueOf).toList());
            }
        }
        if (!competencies.isEmpty()) {
            payload.put("coreCompetencies", competencies);
        }
        payload.put("originalSnapshot", buildOriginalQuestionSnapshot(targetQuestion));

        String resolvedSummary = StringUtils.hasText(summary) ? summary.trim() : "精修试题内容";
        GeneratedProposal proposal = new GeneratedProposal(
                newProposalId(),
                PROPOSAL_UPDATE_QUESTION,
                "PENDING",
                resolvedSummary,
                baseHash,
                payload
        );
        return ToolExecutionResult.proposal(buildProposalAck(proposal), proposal);
    }

    private ToolExecutionResult executeProposeUpdateGroupMaterial(PaperCompositionVO composition, JsonNode args) {
        Long targetPaperItemId = getLong(args, "targetPaperItemId");
        String summary = getText(args, "summary");
        String overrideTitle = getText(args, "overrideTitle");
        String overrideSharedMaterial = getText(args, "overrideSharedMaterial");

        if (targetPaperItemId == null || !StringUtils.hasText(overrideSharedMaterial)) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "propose_update_group_material 缺少必要参数（targetPaperItemId / overrideSharedMaterial）"
            )));
        }

        PaperItemVO targetItem = snapshotBuilder.findPaperItem(composition, targetPaperItemId);
        if (targetItem == null || targetItem.getItemType() != PaperItemType.GROUP || targetItem.getGroup() == null) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "当前试卷中未找到情境题组项 targetPaperItemId=" + targetPaperItemId
            )));
        }

        QuestionGroupVO group = targetItem.getGroup();
        String baseHash = PaperContextSnapshotBuilder.computeGroupMaterialBaseHash(
                group.getTitle(), group.getSharedMaterial());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetPaperItemId", String.valueOf(targetItem.getId()));
        if (StringUtils.hasText(overrideTitle)) {
            payload.put("overrideTitle", overrideTitle.trim());
        }
        payload.put("overrideSharedMaterial", overrideSharedMaterial.trim());
        payload.put("originalTitle", group.getTitle());
        payload.put("originalSharedMaterial", group.getSharedMaterial());

        String resolvedSummary = StringUtils.hasText(summary) ? summary.trim() : "改写题组情境背景材料";
        GeneratedProposal proposal = new GeneratedProposal(
                newProposalId(),
                PROPOSAL_UPDATE_GROUP_MATERIAL,
                "PENDING",
                resolvedSummary,
                baseHash,
                payload
        );
        return ToolExecutionResult.proposal(buildProposalAck(proposal), proposal);
    }

    private ToolExecutionResult executeProposeCreateQuestion(PaperCompositionVO composition, JsonNode args) {
        String summary = getText(args, "summary");
        String stem = getText(args, "stem");
        String answer = getText(args, "answer");
        String analysis = getText(args, "analysis");
        BigDecimal score = getDecimal(args, "score");

        if (!StringUtils.hasText(stem) || !StringUtils.hasText(answer)) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "propose_create_question 缺少必要参数（stem / answer）"
            )));
        }

        Long targetSectionId = getLong(args, "targetSectionId");
        PaperSectionVO matchedSection = findSection(composition, targetSectionId);
        if (matchedSection == null && composition != null && !CollectionUtils.isEmpty(composition.getSections())) {
            matchedSection = composition.getSections().getFirst();
        }

        String normalizedOptionsJson = normalizeOptionsJson(args.get("options"));
        boolean hasOptions = StringUtils.hasText(normalizedOptionsJson) && !"[]".equals(normalizedOptionsJson);
        QuestionType questionType = EnumNormalizer.parseQuestionType(getText(args, "questionType"), hasOptions);
        BigDecimal difficultyValue = EnumNormalizer.normalizeDifficultyValue(getDecimal(args, "difficultyValue"));
        DifficultyLevel difficultyLevel = EnumNormalizer.parseDifficultyLevel(
                getText(args, "difficultyLevel"), difficultyValue);
        if (difficultyLevel == null) {
            difficultyLevel = DifficultyLevel.MEDIUM;
        }
        CognitiveLevel cognitiveLevel = EnumNormalizer.parseCognitiveLevel(getText(args, "cognitiveLevel"));
        if (cognitiveLevel == null) {
            cognitiveLevel = CognitiveLevel.UNDERSTAND;
        }
        ThinkingLevel thinkingLevel = EnumNormalizer.parseThinkingLevel(getText(args, "thinkingLevel"));
        ContextType contextType = parseContextTypeEnum(getText(args, "contextType"));
        String scoringRubricJson = normalizeScoringRubricJson(args.get("scoringRubric"));
        List<String> kpNames = getStringList(args, "knowledgePointNames");
        List<String> competencies = getStringList(args, "coreCompetencies");

        Map<String, Object> payload = new LinkedHashMap<>();
        if (matchedSection != null) {
            payload.put("targetSectionId", String.valueOf(matchedSection.getId()));
            payload.put("targetSectionName", matchedSection.getName());
        } else if (targetSectionId != null) {
            payload.put("targetSectionId", String.valueOf(targetSectionId));
        }
        String insertAfter = getText(args, "insertAfterDisplayNo");
        if (StringUtils.hasText(insertAfter)) {
            payload.put("insertAfterDisplayNo", insertAfter.trim());
        }
        payload.put("score", score != null && score.compareTo(BigDecimal.ZERO) > 0 ? score : BigDecimal.TWO);
        payload.put("questionType", questionType.name());
        payload.put("stem", stem.trim());
        if (normalizedOptionsJson != null) {
            payload.put("options", normalizedOptionsJson);
        }
        payload.put("answer", answer.trim());
        payload.put("analysis", StringUtils.hasText(analysis) ? analysis.trim() : "");
        if (scoringRubricJson != null) {
            payload.put("scoringRubric", scoringRubricJson);
        }
        payload.put("difficultyLevel", difficultyLevel.name());
        if (difficultyValue != null) {
            payload.put("difficultyValue", difficultyValue);
        }
        payload.put("cognitiveLevel", cognitiveLevel.name());
        if (thinkingLevel != null) {
            payload.put("thinkingLevel", thinkingLevel.name());
        }
        if (contextType != null) {
            payload.put("contextType", contextType.name());
        }
        if (!kpNames.isEmpty()) {
            payload.put("knowledgePointNames", kpNames);
            List<Long> matchedIds = resolveKnowledgePointIds(
                    composition != null ? composition.getSubject() : null, kpNames);
            if (!matchedIds.isEmpty()) {
                payload.put("knowledgePointIds", matchedIds.stream().map(String::valueOf).toList());
            }
        }
        if (!competencies.isEmpty()) {
            payload.put("coreCompetencies", competencies);
        }

        String resolvedSummary = StringUtils.hasText(summary) ? summary.trim() : "新增一道原创试题";
        GeneratedProposal proposal = new GeneratedProposal(
                newProposalId(),
                PROPOSAL_CREATE_QUESTION,
                "PENDING",
                resolvedSummary,
                null,
                payload
        );
        return ToolExecutionResult.proposal(buildProposalAck(proposal), proposal);
    }

    private ToolExecutionResult executeProposeReplaceFromBank(PaperCompositionVO composition, JsonNode args) {
        Long targetPaperItemId = getLong(args, "targetPaperItemId");
        Long targetSubQuestionId = getLong(args, "targetSubQuestionId");
        Long candidateQuestionId = getLong(args, "candidateQuestionId");
        Long candidateGroupId = getLong(args, "candidateGroupId");
        String reason = getText(args, "reason");

        if (targetPaperItemId == null || (candidateQuestionId == null && candidateGroupId == null)) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "propose_replace_from_bank 需要提供 targetPaperItemId 以及 candidateQuestionId 或 candidateGroupId"
            )));
        }

        PaperItemVO targetItem = snapshotBuilder.findPaperItem(composition, targetPaperItemId);
        if (targetItem == null) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "当前试卷中未找到 targetPaperItemId=" + targetPaperItemId
            )));
        }

        Map<String, Object> candidatePreview = new LinkedHashMap<>();
        try {
            if (candidateGroupId != null) {
                QuestionGroupVO candidateGroup = questionBankService.getGroup(candidateGroupId);
                candidatePreview.put("title", candidateGroup.getTitle());
                candidatePreview.put("sharedMaterialPreview",
                        abbreviate(candidateGroup.getSharedMaterial(), PREVIEW_MAX_CHARS));
                candidatePreview.put("subQuestionCount",
                        candidateGroup.getSubQuestions() != null ? candidateGroup.getSubQuestions().size() : 0);
                candidatePreview.put("contextType",
                        candidateGroup.getContextType() != null ? candidateGroup.getContextType().name() : null);
            } else {
                QuestionBankItemVO candidateQ = questionBankService.getQuestion(candidateQuestionId);
                candidatePreview.put("stemPreview", abbreviate(candidateQ.getStem(), PREVIEW_MAX_CHARS));
                candidatePreview.put("questionType",
                        candidateQ.getQuestionType() != null ? candidateQ.getQuestionType().name() : null);
                candidatePreview.put("difficultyLevel",
                        candidateQ.getDifficultyLevel() != null ? candidateQ.getDifficultyLevel().name() : null);
                candidatePreview.put("cognitiveLevel",
                        candidateQ.getCognitiveLevel() != null ? candidateQ.getCognitiveLevel().name() : null);
                candidatePreview.put("knowledgePointNames", candidateQ.getKnowledgePointNames());
            }
        } catch (ResourceNotFoundException ex) {
            return ToolExecutionResult.error(toJson(Map.of(
                    "ok", false,
                    "error", "候选母题或题组不存在：" + ex.getMessage()
            )));
        }

        String baseHash = resolveReplaceSlotBaseHash(targetItem, targetSubQuestionId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("targetPaperItemId", String.valueOf(targetItem.getId()));
        if (targetSubQuestionId != null) {
            QuestionBankItemVO sub = snapshotBuilder.findSubQuestion(targetItem, targetSubQuestionId);
            Long slotId = sub != null && sub.getOriginalSubQuestionId() != null
                    ? sub.getOriginalSubQuestionId()
                    : targetSubQuestionId;
            payload.put("targetSubQuestionId", String.valueOf(slotId));
        }
        if (candidateQuestionId != null) {
            payload.put("candidateQuestionId", String.valueOf(candidateQuestionId));
        }
        if (candidateGroupId != null) {
            payload.put("candidateGroupId", String.valueOf(candidateGroupId));
        }
        String resolvedReason = StringUtils.hasText(reason) ? reason.trim() : "替换为题库匹配母题";
        payload.put("reason", resolvedReason);
        payload.put("candidatePreview", candidatePreview);

        GeneratedProposal proposal = new GeneratedProposal(
                newProposalId(),
                PROPOSAL_REPLACE_FROM_BANK,
                "PENDING",
                resolvedReason,
                baseHash,
                payload
        );
        return ToolExecutionResult.proposal(buildProposalAck(proposal), proposal);
    }

    private String resolveReplaceSlotBaseHash(PaperItemVO targetItem, Long targetSubQuestionId) {
        if (targetItem.getItemType() == PaperItemType.STANDALONE && targetItem.getQuestion() != null) {
            return PaperContextSnapshotBuilder.computeQuestionBaseHash(targetItem.getQuestion());
        }
        if (targetItem.getItemType() == PaperItemType.GROUP && targetItem.getGroup() != null) {
            if (targetSubQuestionId != null) {
                QuestionBankItemVO sub = snapshotBuilder.findSubQuestion(targetItem, targetSubQuestionId);
                if (sub != null) {
                    return PaperContextSnapshotBuilder.computeQuestionBaseHash(sub);
                }
            }
            return PaperContextSnapshotBuilder.computeGroupMaterialBaseHash(
                    targetItem.getGroup().getTitle(), targetItem.getGroup().getSharedMaterial());
        }
        return null;
    }

    private Map<String, Object> buildOriginalQuestionSnapshot(QuestionBankItemVO q) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("stem", q.getStem());
        snapshot.put("options", q.getOptions());
        snapshot.put("answer", q.getAnswer());
        snapshot.put("analysis", q.getAnalysis());
        snapshot.put("scoringRubric", q.getScoringRubric());
        snapshot.put("difficultyLevel", q.getDifficultyLevel() != null ? q.getDifficultyLevel().name() : null);
        snapshot.put("cognitiveLevel", q.getCognitiveLevel() != null ? q.getCognitiveLevel().name() : null);
        return snapshot;
    }

    private Map<String, Object> buildQuestionDetailMap(QuestionBankItemVO q) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("questionId", String.valueOf(q.getId()));
        map.put("groupId", q.getGroupId() != null ? String.valueOf(q.getGroupId()) : null);
        map.put("groupTitle", q.getGroupTitle());
        map.put("sharedMaterial", q.getSharedMaterial());
        map.put("localMaterial", q.getLocalMaterial());
        map.put("subject", q.getSubject() != null ? q.getSubject().name() : null);
        map.put("questionType", q.getQuestionType() != null ? q.getQuestionType().name() : null);
        map.put("stem", q.getStem());
        map.put("options", q.getOptions());
        map.put("answer", q.getAnswer());
        map.put("scoringRubric", q.getScoringRubric());
        map.put("analysis", q.getAnalysis());
        map.put("recommendedScore", q.getRecommendedScore());
        map.put("difficultyValue", q.getDifficultyValue());
        map.put("difficultyLevel", q.getDifficultyLevel() != null ? q.getDifficultyLevel().name() : null);
        map.put("cognitiveLevel", q.getCognitiveLevel() != null ? q.getCognitiveLevel().name() : null);
        map.put("thinkingLevel", q.getThinkingLevel() != null ? q.getThinkingLevel().name() : null);
        map.put("contextType", q.getContextType() != null ? q.getContextType().name() : null);
        map.put("coreCompetencies", q.getCoreCompetencies());
        map.put("knowledgePointNames", q.getKnowledgePointNames());
        return map;
    }

    private Map<String, Object> buildGroupDetailMap(QuestionGroupVO group) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("groupId", String.valueOf(group.getId()));
        map.put("title", group.getTitle());
        map.put("subject", group.getSubject() != null ? group.getSubject().name() : null);
        map.put("contextType", group.getContextType() != null ? group.getContextType().name() : null);
        map.put("sharedMaterial", group.getSharedMaterial());
        List<Map<String, Object>> subs = new ArrayList<>();
        if (!CollectionUtils.isEmpty(group.getSubQuestions())) {
            for (QuestionBankItemVO sub : group.getSubQuestions()) {
                subs.add(buildQuestionDetailMap(sub));
            }
        }
        map.put("subQuestions", subs);
        return map;
    }

    private String normalizeOptionsJson(JsonNode optionsNode) {
        if (optionsNode == null || optionsNode.isNull()) {
            return null;
        }
        JsonNode arrayNode = optionsNode;
        if (optionsNode.isString()) {
            String raw = optionsNode.asString().trim();
            if (!StringUtils.hasText(raw)) {
                return null;
            }
            try {
                arrayNode = objectMapper.readTree(raw);
            } catch (JacksonException ex) {
                log.debug("options 字符串非标准 JSON，保留原文: [error={}]", ex.getMessage());
                return raw;
            }
        }
        if (!arrayNode.isArray()) {
            return null;
        }
        List<Map<String, String>> normalized = new ArrayList<>();
        int index = 0;
        for (JsonNode item : arrayNode) {
            if (item == null || item.isNull()) {
                continue;
            }
            String key;
            String content;
            if (item.isString()) {
                key = String.valueOf((char) ('A' + index));
                content = EnumNormalizer.cleanOptionContent(item.asString());
            } else {
                String rawKey = getText(item, "key");
                key = StringUtils.hasText(rawKey)
                        ? rawKey.trim().toUpperCase(Locale.ROOT)
                        : String.valueOf((char) ('A' + index));
                content = EnumNormalizer.cleanOptionContent(getText(item, "content"));
            }
            if (StringUtils.hasText(content)) {
                Map<String, String> opt = new LinkedHashMap<>();
                opt.put("key", key);
                opt.put("content", content);
                normalized.add(opt);
            }
            index++;
        }
        return toJson(normalized);
    }

    private String normalizeScoringRubricJson(JsonNode rubricNode) {
        if (rubricNode == null || rubricNode.isNull()) {
            return null;
        }
        if (rubricNode.isString()) {
            String raw = rubricNode.asString().trim();
            return StringUtils.hasText(raw) ? raw : null;
        }
        if (rubricNode.isArray()) {
            return toJson(rubricNode);
        }
        return null;
    }

    private ContextType parseContextTypeEnum(String raw) {
        String normalized = EnumNormalizer.parseContextType(raw);
        if (!StringUtils.hasText(normalized)) {
            return null;
        }
        try {
            return ContextType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            log.debug("忽略无法解析的情境类型: [raw={}]", raw);
            return null;
        }
    }

    private PaperSectionVO findSection(PaperCompositionVO composition, Long sectionId) {
        if (composition == null || sectionId == null || CollectionUtils.isEmpty(composition.getSections())) {
            return null;
        }
        for (PaperSectionVO sec : composition.getSections()) {
            if (Objects.equals(sec.getId(), sectionId)) {
                return sec;
            }
        }
        return null;
    }

    private Long matchKnowledgePointId(Subject subject, String kpName) {
        if (!StringUtils.hasText(kpName)) {
            return null;
        }
        String target = kpName.trim().toLowerCase(Locale.ROOT);
        List<KnowledgePoint> candidates = subject != null
                ? knowledgePointRepository.findBySubjectOrderByLevelAscSortOrderAsc(subject)
                : knowledgePointRepository.findAllByOrderBySubjectAscLevelAscSortOrderAsc();
        Long fuzzyMatch = null;
        for (KnowledgePoint kp : candidates) {
            if (!StringUtils.hasText(kp.getName())) {
                continue;
            }
            String nameLower = kp.getName().trim().toLowerCase(Locale.ROOT);
            if (nameLower.equals(target)) {
                return kp.getId();
            }
            if (fuzzyMatch == null && (nameLower.contains(target) || target.contains(nameLower))) {
                fuzzyMatch = kp.getId();
            }
        }
        return fuzzyMatch;
    }

    private List<Long> resolveKnowledgePointIds(Subject subject, List<String> kpNames) {
        if (CollectionUtils.isEmpty(kpNames)) {
            return List.of();
        }
        List<KnowledgePoint> candidates = subject != null
                ? knowledgePointRepository.findBySubjectOrderByLevelAscSortOrderAsc(subject)
                : knowledgePointRepository.findAllByOrderBySubjectAscLevelAscSortOrderAsc();
        if (candidates.isEmpty()) {
            return List.of();
        }
        Set<Long> matched = new LinkedHashSet<>();
        for (String name : kpNames) {
            String target = name.trim().toLowerCase(Locale.ROOT);
            for (KnowledgePoint kp : candidates) {
                if (StringUtils.hasText(kp.getName()) && kp.getName().trim().toLowerCase(Locale.ROOT).equals(target)) {
                    matched.add(kp.getId());
                    break;
                }
            }
        }
        return new ArrayList<>(matched);
    }

    private int resolveSearchLimit(JsonNode args) {
        if (args != null && args.has("limit") && args.get("limit").isNumber()) {
            int val = args.get("limit").asInt(DEFAULT_SEARCH_LIMIT);
            return Math.max(1, Math.min(MAX_SEARCH_LIMIT, val));
        }
        return DEFAULT_SEARCH_LIMIT;
    }

    private String buildProposalAck(GeneratedProposal proposal) {
        return toJson(Map.of(
                "ok", true,
                "proposalId", proposal.proposalId(),
                "type", proposal.type(),
                "message", "已生成变更提案（待教师在右侧卡片确认应用）。请在正文中简述修改思路、命题意图与教学依据，不要重复粘贴原始 JSON。"
        ));
    }

    private String newProposalId() {
        return "p_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    // ==================== OpenAI Function JSON Schema 定义 ====================

    private Map<String, Object> buildGetPaperSpecTool() {
        return functionTool(
                TOOL_GET_PAPER_SPECIFICATION,
                "拉取当前试卷最新多维细目表，包括目标满分与实际总分、难易比例、认知层级、核心素养覆盖、知识点分布以及全部合规告警。",
                Map.of(),
                List.of()
        );
    }

    private Map<String, Object> buildSearchQuestionBankTool() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("keyword", stringProp("关键词（匹配题干、解析或情境材料）"));
        props.put("subject", stringProp("学科枚举（如 PHYSICS/BIOLOGY/MATH/CHEMISTRY），缺省使用当前试卷学科"));
        props.put("questionType", enumProp("题型筛选", QUESTION_TYPE_ENUM));
        props.put("difficultyLevel", enumProp("难度等级筛选", DIFFICULTY_ENUM));
        props.put("cognitiveLevel", enumProp("认知水平筛选（A=REMEMBER, B=UNDERSTAND, C=APPLY, D=ANALYZE）", COGNITIVE_ENUM));
        props.put("knowledgePointName", stringProp("知识点名称关键词"));
        props.put("targetType", enumProp("检索对象类型：QUESTION（母题）或 GROUP（情境题组）", List.of("QUESTION", "GROUP")));
        props.put("limit", Map.of("type", "integer", "description", "返回条数上限（1~8，默认 8）"));
        return functionTool(
                TOOL_SEARCH_QUESTION_BANK,
                "按学科、关键词、题型、难度、认知层级或知识点检索题库中前 8 条匹配母题或情境题组摘要。",
                props,
                List.of()
        );
    }

    private Map<String, Object> buildGetQuestionDetailTool() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("questionId", stringProp("母题 ID（查询独立母题或单个子题完整详情时传入）"));
        props.put("groupId", stringProp("情境题组 ID（查询完整题组背景材料与全部子题时传入）"));
        return functionTool(
                TOOL_GET_QUESTION_DETAIL,
                "按 questionId 或 groupId 读取题库母题/情境题组的完整题干、选项、答案、解析、评分细则与标签。",
                props,
                List.of()
        );
    }

    private Map<String, Object> buildProposeUpdateQuestionTool() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("targetPaperItemId", stringProp("目标试卷编排项 paperItemId（必填）"));
        props.put("targetSubQuestionId", stringProp("若修改情境题组内的某个子问，填写该子问的 targetSubQuestionId"));
        props.put("displayNo", stringProp("卷面题号（可选，用于卡片展示）"));
        props.put("summary", stringProp("一句话概述本次精修要点（必填）"));
        props.put("questionType", enumProp("题型枚举（如需调整题型）", QUESTION_TYPE_ENUM));
        props.put("localMaterial", stringProp("题组子问前的局部补充材料（可选）"));
        props.put("stem", stringProp("修改后的纯题干正文（Markdown + LaTeX，选择题不得在题干末尾重复 A/B/C/D 选项）"));
        props.put("options", optionsArrayProp());
        props.put("answer", stringProp("修改后的标准参考答案"));
        props.put("analysis", stringProp("修改后的详细解析"));
        props.put("scoringRubric", scoringRubricArrayProp());
        props.put("difficultyLevel", enumProp("修改后的难度等级", DIFFICULTY_ENUM));
        props.put("difficultyValue", numberProp("预估难度系数 P 值（0.00~1.00，P 越大越容易）"));
        props.put("cognitiveLevel", enumProp("认知水平", COGNITIVE_ENUM));
        props.put("thinkingLevel", enumProp("思维层级", THINKING_ENUM));
        props.put("contextType", enumProp("情境类型", CONTEXT_ENUM));
        props.put("knowledgePointNames", stringArrayProp("涉及的知识点名称列表"));
        props.put("coreCompetencies", stringArrayProp("涉及的学科核心素养标签列表"));
        return functionTool(
                TOOL_PROPOSE_UPDATE_QUESTION,
                "生成单道试题（独立题或题组子问）的精修变更提案卡片供教师一键写时复制应用到本卷，不会修改公共原母题。",
                props,
                List.of("targetPaperItemId", "summary", "stem", "answer", "analysis")
        );
    }

    private Map<String, Object> buildProposeUpdateGroupMaterialTool() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("targetPaperItemId", stringProp("目标情境题组的 paperItemId（必填）"));
        props.put("summary", stringProp("一句话概述情境材料改写要点（必填）"));
        props.put("overrideTitle", stringProp("本卷覆写的新情境主题标题（可选）"));
        props.put("overrideSharedMaterial", stringProp("本卷覆写的新共享背景材料（Markdown + LaTeX，保留原有有效图片链接）"));
        return functionTool(
                TOOL_PROPOSE_UPDATE_GROUP_MATERIAL,
                "生成情境题组共享背景材料/标题的本卷覆写提案卡片（仅覆写当前试卷，不改公共原题组）。",
                props,
                List.of("targetPaperItemId", "summary", "overrideSharedMaterial")
        );
    }

    private Map<String, Object> buildProposeCreateQuestionTool() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("targetSectionId", stringProp("要插入的大题栏目 sectionId（参考试卷快照中的大题栏目清单）"));
        props.put("insertAfterDisplayNo", stringProp("希望插入在哪一道题号之后（可选，缺省追加到该大题末尾）"));
        props.put("score", numberProp("该题在当前试卷中的分值（正数）"));
        props.put("summary", stringProp("一句话概述新增试题的命题意图与定位（必填）"));
        props.put("questionType", enumProp("题型枚举（必填）", QUESTION_TYPE_ENUM));
        props.put("stem", stringProp("纯题干正文（Markdown + LaTeX，选择题选项请放 options 字段）"));
        props.put("options", optionsArrayProp());
        props.put("answer", stringProp("标准参考答案"));
        props.put("analysis", stringProp("详细解题思路与依据解析"));
        props.put("scoringRubric", scoringRubricArrayProp());
        props.put("difficultyLevel", enumProp("难度等级（必填）", DIFFICULTY_ENUM));
        props.put("difficultyValue", numberProp("预估难度系数 P 值（0.00~1.00）"));
        props.put("cognitiveLevel", enumProp("认知水平（必填）", COGNITIVE_ENUM));
        props.put("thinkingLevel", enumProp("思维层级", THINKING_ENUM));
        props.put("contextType", enumProp("情境类型", CONTEXT_ENUM));
        props.put("knowledgePointNames", stringArrayProp("涉及的知识点名称列表"));
        props.put("coreCompetencies", stringArrayProp("涉及的学科核心素养标签列表"));
        return functionTool(
                TOOL_PROPOSE_CREATE_QUESTION,
                "生成新增原创试题提案卡片，待教师确认后落库为个人草稿题并插入当前试卷指定大题栏位。",
                props,
                List.of("targetSectionId", "score", "summary", "questionType", "stem",
                        "answer", "analysis", "difficultyLevel", "cognitiveLevel")
        );
    }

    private Map<String, Object> buildProposeReplaceFromBankTool() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("targetPaperItemId", stringProp("要被替换的试卷编排项 paperItemId（必填）"));
        props.put("targetSubQuestionId", stringProp("若仅替换情境题组中的某个子问，填入该子问 targetSubQuestionId"));
        props.put("candidateQuestionId", stringProp("题库候选母题 questionId（替换独立题或子问时必填）"));
        props.put("candidateGroupId", stringProp("题库候选情境题组 groupId（整体替换情境题组时必填）"));
        props.put("reason", stringProp("推荐换题的依据与优势说明（必填）"));
        return functionTool(
                TOOL_PROPOSE_REPLACE_FROM_BANK,
                "生成使用题库已有母题/题组替换当前试卷指定槽位的提案卡片（请先通过 search_question_bank 检索确认真实 ID）。",
                props,
                List.of("targetPaperItemId", "reason")
        );
    }

    private Map<String, Object> functionTool(String name,
                                             String description,
                                             Map<String, Object> properties,
                                             List<String> required) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", "object");
        parameters.put("properties", properties);
        if (!CollectionUtils.isEmpty(required)) {
            parameters.put("required", required);
        }
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", name);
        function.put("description", description);
        function.put("parameters", parameters);

        Map<String, Object> wrapper = new LinkedHashMap<>();
        wrapper.put("type", "function");
        wrapper.put("function", function);
        return wrapper;
    }

    private Map<String, Object> stringProp(String description) {
        return Map.of("type", "string", "description", description);
    }

    private Map<String, Object> numberProp(String description) {
        return Map.of("type", "number", "description", description);
    }

    private Map<String, Object> enumProp(String description, List<String> enumValues) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "string");
        prop.put("enum", enumValues);
        prop.put("description", description);
        return prop;
    }

    private Map<String, Object> stringArrayProp(String description) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "array");
        prop.put("items", Map.of("type", "string"));
        prop.put("description", description);
        return prop;
    }

    private Map<String, Object> optionsArrayProp() {
        Map<String, Object> itemProps = new LinkedHashMap<>();
        itemProps.put("key", stringProp("选项字母（如 A/B/C/D）"));
        itemProps.put("content", stringProp("选项正文（不含 A. 等前缀）"));
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("type", "object");
        items.put("properties", itemProps);
        items.put("required", List.of("key", "content"));

        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "array");
        prop.put("items", items);
        prop.put("description", "仅单选题/多选题提供选项数组，非选择题留空或传空数组");
        return prop;
    }

    private Map<String, Object> scoringRubricArrayProp() {
        Map<String, Object> itemProps = new LinkedHashMap<>();
        itemProps.put("point", stringProp("采分点得分依据"));
        itemProps.put("score", numberProp("该采分点分值"));
        Map<String, Object> items = new LinkedHashMap<>();
        items.put("type", "object");
        items.put("properties", itemProps);
        items.put("required", List.of("point", "score"));

        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "array");
        prop.put("items", items);
        prop.put("description", "主观题/探究题/多空题的分步采分点数组，客观题可留空");
        return prop;
    }

    // ==================== JSON 读取与格式化辅助方法 ====================

    private String getText(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        JsonNode val = node.get(field);
        return val.isString() ? val.asString() : val.toString();
    }

    private Long getLong(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        JsonNode val = node.get(field);
        if (val.isIntegralNumber()) {
            return val.asLong();
        }
        if (val.isString()) {
            String raw = val.asString().trim();
            if (!StringUtils.hasText(raw)) {
                return null;
            }
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException ex) {
                log.debug("解析 Long 参数失败: [field={}, raw={}]", field, raw);
                return null;
            }
        }
        return null;
    }

    private BigDecimal getDecimal(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        JsonNode val = node.get(field);
        if (val.isNumber()) {
            return val.decimalValue();
        }
        if (val.isString()) {
            String raw = val.asString().trim();
            if (!StringUtils.hasText(raw)) {
                return null;
            }
            try {
                return new BigDecimal(raw);
            } catch (NumberFormatException ex) {
                log.debug("解析 BigDecimal 参数失败: [field={}, raw={}]", field, raw);
                return null;
            }
        }
        return null;
    }

    private List<String> getStringList(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return Collections.emptyList();
        }
        JsonNode val = node.get(field);
        if (!val.isArray()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<>();
        for (JsonNode item : val) {
            if (item != null && !item.isNull()) {
                String text = item.isString() ? item.asString().trim() : item.toString().trim();
                if (StringUtils.hasText(text)) {
                    list.add(text);
                }
            }
        }
        return list;
    }

    private String abbreviate(String text, int maxLength) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String singleLine = text.replaceAll("\\s+", " ").trim();
        if (singleLine.length() <= maxLength) {
            return singleLine;
        }
        return singleLine.substring(0, maxLength) + "...";
    }

    /**
     * 修复模型在工具 JSON 字符串参数中漏写双反斜杠的 LaTeX 命令（如 {@code \mathrm{Ca^{2+}}}、
     * {@code \frac{1}{2}}、{@code \times}），避免 JSON 解析报错或误解析为 ASCII 控制字符。
     *
     * <p>严格遵循 RFC 8259：保留合法的引号、反斜杠、斜杠、Unicode 十六进制转义及普通控制符转义，
     * 仅对非法转义（如 {@code \m}、{@code \c}）和明确命中 LaTeX 命令前缀的转义补全为双反斜杠。</p>
     */
    static String repairLatexEscapesInRawJson(String rawJson) {
        if (!StringUtils.hasText(rawJson) || rawJson.indexOf('\\') < 0) {
            return rawJson;
        }
        StringBuilder sb = new StringBuilder(rawJson.length() + 16);
        boolean inString = false;
        int len = rawJson.length();
        for (int i = 0; i < len; i++) {
            char c = rawJson.charAt(i);
            if (!inString) {
                sb.append(c);
                if (c == '"') {
                    inString = true;
                }
                continue;
            }
            if (c == '"') {
                inString = false;
                sb.append(c);
                continue;
            }
            if (c == '\\' && i + 1 < len) {
                char next = rawJson.charAt(i + 1);
                if (isAlwaysValidJsonEscape(rawJson, i + 1, next)) {
                    sb.append(c).append(next);
                    i++;
                    continue;
                }
                if (isControlEscapeChar(next)) {
                    String tail = rawJson.substring(i + 1, Math.min(len, i + 16));
                    if (COLLIDING_LATEX_CMD_PATTERN.matcher(tail).find()) {
                        sb.append("\\\\").append(next);
                    } else {
                        sb.append(c).append(next);
                    }
                    i++;
                    continue;
                }
                // 非法 JSON 转义字符（如 \m in \mathrm、\c in \ce），补全为双反斜杠
                sb.append("\\\\").append(next);
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean isAlwaysValidJsonEscape(String rawJson, int nextIdx, char next) {
        if (next == '"' || next == '\\' || next == '/') {
            return true;
        }
        if (next == 'u' && nextIdx + 4 < rawJson.length()) {
            for (int k = 1; k <= 4; k++) {
                char hex = rawJson.charAt(nextIdx + k);
                boolean isHex = (hex >= '0' && hex <= '9')
                        || (hex >= 'a' && hex <= 'f')
                        || (hex >= 'A' && hex <= 'F');
                if (!isHex) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private static boolean isControlEscapeChar(char ch) {
        return ch == 'b' || ch == 'f' || ch == 'n' || ch == 'r' || ch == 't';
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            log.error("序列化工具结果 JSON 失败: [error={}]", ex.getMessage());
            return "{\"ok\":false,\"error\":\"序列化工具返回失败\"}";
        }
    }

    /**
     * 工具单次执行结果
     */
    public record ToolExecutionResult(
            boolean success,
            String output,
            GeneratedProposal proposal
    ) {
        public static ToolExecutionResult readOnly(String output) {
            return new ToolExecutionResult(true, output, null);
        }

        public static ToolExecutionResult proposal(String output, GeneratedProposal proposal) {
            return new ToolExecutionResult(true, output, proposal);
        }

        public static ToolExecutionResult error(String output) {
            return new ToolExecutionResult(false, output, null);
        }
    }

    /**
     * 归一化后的待确认变更提案
     */
    public record GeneratedProposal(
            String proposalId,
            String type,
            String status,
            String summary,
            String baseHash,
            Map<String, Object> payload
    ) {
    }
}
