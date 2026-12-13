package com.xiaozhanke.questforge.service.llm;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.ItemType;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.PaperMetadata;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.QuestionOption;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.ScoringPoint;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.StructuredItem;
import com.xiaozhanke.questforge.service.llm.StructuredPaperResult.StructuredQuestion;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import com.xiaozhanke.questforge.exception.LlmClientException;
import com.xiaozhanke.questforge.util.EnumNormalizer;
import com.xiaozhanke.questforge.util.QuestionTextCleaner;
import com.xiaozhanke.questforge.util.JsonRepairUtils;

/**
 * 统一 LLM 试卷结构化拆题与多维标注编排服务。
 *
 * <p>完整串联：Markdown 分块 -> 头部元数据提取 -> 分块并发/有序拆题 ->
 * JSON 清洗与截断恢复 -> 枚举容错与选项前缀清洗 -> 跨块重叠合并去重。
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperStructuringService {

    /**
     * 限制单次试卷拆题对下游 LLM 的最大并发请求数，避免瞬间触发 429 限流
     */
    private static final int MAX_CONCURRENT_LLM_CALLS = 4;

    /**
     * 默认整卷单次直出最大 Markdown 字符数（依托 1M 上下文避免切碎情境综合大题）
     */
    public static final int DEFAULT_WHOLE_PAPER_MAX_CHARS = 40000;

    private final LlmClient llmClient;
    private final MarkdownChunker markdownChunker;
    private final PaperStructuringPromptBuilder promptBuilder;
    private final ObjectMapper objectMapper;

    /**
     * 对试卷 Markdown 执行结构化拆题与多维细目表预标注
     *
     * @param request 结构化请求参数
     * @return 清洗并合并去重后的结构化试卷输出
     */
    public StructuredPaperResult structurePaper(StructuringRequest request) {
        if (request == null || !StringUtils.hasText(request.getMarkdown())) {
            throw new IllegalArgumentException("待结构化解析的试卷 Markdown 内容不能为空");
        }

        String fullMarkdown = request.getMarkdown().trim();
        MarkdownChunker.ChunkPlan plan = markdownChunker.chunk(fullMarkdown);
        int wholePaperThreshold = request.getWholePaperMaxChars() != null && request.getWholePaperMaxChars() > 0
                ? request.getWholePaperMaxChars()
                : DEFAULT_WHOLE_PAPER_MAX_CHARS;
        boolean useWholePaperMode = fullMarkdown.length() <= wholePaperThreshold;

        log.info("Markdown 结构化策略: [chars={}, threshold={}, wholePaperMode={}, chunkCount={}, visionImages={}]",
                fullMarkdown.length(), wholePaperThreshold, useWholePaperMode, plan.getChunks().size(),
                request.getImages() != null ? request.getImages().size() : 0);

        PaperMetadata metadata = extractMetadata(plan.getHeaderContext(), request);
        List<StructuredItem> rawItems = useWholePaperMode
                ? extractWholePaperItems(fullMarkdown, request)
                : extractAllChunkItems(plan.getChunks(), request);
        List<StructuredItem> mergedItems = mergeAndDeduplicate(rawItems);

        return StructuredPaperResult.builder()
                .metadata(metadata)
                .items(mergedItems)
                .build();
    }

    /**
     * 提取试卷头部元数据，提取失败时降级保留预设学科提示而不中断主流程
     */
    private PaperMetadata extractMetadata(String headerContext, StructuringRequest request) {
        if (!StringUtils.hasText(headerContext)) {
            return PaperMetadata.builder().subject(request.getSubjectHint()).build();
        }
        try {
            String systemPrompt = promptBuilder.buildMetadataSystemPrompt();
            String userPrompt = promptBuilder.buildMetadataUserPrompt(headerContext, request.getSubjectHint());
            LlmRequest llmRequest = LlmRequest.builder()
                    .systemPrompt(systemPrompt)
                    .userPrompt(userPrompt)
                    .jsonSchemaName("paper_metadata")
                    .jsonSchema(PaperStructuringSchemas.metadataSchema())
                    .apiKey(request.getApiKey())
                    .baseUrl(request.getBaseUrl())
                    .model(request.getModel())
                    .reasoningEffort("none")
                    .maxOutputTokens(2048)
                    .build();
            String responseJson = llmClient.completeStructured(llmRequest);
            JsonNode root = JsonRepairUtils.parseWithRepair(responseJson, objectMapper);
            return convertMetadata(root, request);
        } catch (LlmClientException ex) {
            // 鉴权/余额等致命异常直接上抛，不静默吞掉
            if (ex.getStatusCode() == 401 || ex.getStatusCode() == 402) {
                throw ex;
            }
            log.warn("试卷元数据提取异常，降级为空元数据并继续正文拆题: {}", ex.getFriendlyMessage());
            return PaperMetadata.builder().subject(request.getSubjectHint()).build();
        }
    }

    /**
     * 常规长度试卷直接整卷带图结构化拆题，彻底避免跨分块腰斩情境综合大题
     */
    private List<StructuredItem> extractWholePaperItems(String fullMarkdown, StructuringRequest request) {
        String systemPrompt = promptBuilder.buildChunkSystemPrompt(
                request.getSubjectHint(),
                request.getKnowledgePointNames(),
                request.getCompetencyNames()
        );
        MarkdownChunker.MarkdownChunk wholeChunk = new MarkdownChunker.MarkdownChunk(0, "", fullMarkdown, false);
        return processSingleChunk(wholeChunk, systemPrompt, request);
    }

    /**
     * 按分块顺序并发拆解所有正文分块并保持原始顺序合并
     */
    private List<StructuredItem> extractAllChunkItems(
            List<MarkdownChunker.MarkdownChunk> chunks,
            StructuringRequest request) {
        if (CollectionUtils.isEmpty(chunks)) {
            return List.of();
        }

        String systemPrompt = promptBuilder.buildChunkSystemPrompt(
                request.getSubjectHint(),
                request.getKnowledgePointNames(),
                request.getCompetencyNames()
        );

        if (chunks.size() == 1) {
            return processSingleChunk(chunks.getFirst(), systemPrompt, request);
        }

        Semaphore limiter = new Semaphore(MAX_CONCURRENT_LLM_CALLS);
        List<ChunkItemsResult> indexedResults = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<ChunkItemsResult>> futures = chunks.stream()
                    .map(chunk -> CompletableFuture.supplyAsync(() -> {
                        boolean acquired = false;
                        try {
                            limiter.acquire();
                            acquired = true;
                            List<StructuredItem> items = processSingleChunk(chunk, systemPrompt, request);
                            return new ChunkItemsResult(chunk.getIndex(), items);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new LlmClientException(503, "结构化拆题任务被中断", ex);
                        } finally {
                            if (acquired) {
                                limiter.release();
                            }
                        }
                    }, executor))
                    .toList();

            for (CompletableFuture<ChunkItemsResult> future : futures) {
                indexedResults.add(unwrapFuture(future));
            }
        }

        return indexedResults.stream()
                .sorted(Comparator.comparingInt(ChunkItemsResult::index))
                .flatMap(r -> r.items().stream())
                .toList();
    }

    private ChunkItemsResult unwrapFuture(CompletableFuture<ChunkItemsResult> future) {
        try {
            return future.join();
        } catch (CompletionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new LlmClientException(500, "并发结构化拆题失败：" + ex.getMessage(), cause);
        }
    }

    /**
     * 处理单个 Markdown 分块（或整卷）：过滤本块实际引用的卷面插图 -> 调用多模态 LLM -> JSON 清洗与规范化
     */
    private List<StructuredItem> processSingleChunk(
            MarkdownChunker.MarkdownChunk chunk,
            String systemPrompt,
            StructuringRequest request) {
        String userPrompt = promptBuilder.buildChunkUserPrompt(chunk, request.getSubjectHint());
        List<LlmImageInput> chunkImages = filterImagesReferencedInText(chunk.getContent(), request.getImages());
        LlmRequest llmRequest = LlmRequest.builder()
                .systemPrompt(systemPrompt)
                .userPrompt(userPrompt)
                .images(chunkImages)
                .jsonSchemaName("structured_paper_items")
                .jsonSchema(PaperStructuringSchemas.itemsSchema())
                .apiKey(request.getApiKey())
                .baseUrl(request.getBaseUrl())
                .model(request.getModel())
                .reasoningEffort(request.getReasoningEffort())
                .maxOutputTokens(request.getMaxOutputTokens())
                .build();
        String rawResponse = llmClient.completeStructured(llmRequest);
        JsonNode root = JsonRepairUtils.parseWithRepair(rawResponse, objectMapper);
        JsonNode itemsNode = root.isArray() ? root : root.path("items");
        if (!itemsNode.isArray()) {
            log.warn("分块 [index={}, section={}] 未返回有效 items 数组", chunk.getIndex(), chunk.getSectionTitle());
            return List.of();
        }

        List<StructuredItem> result = new ArrayList<>();
        for (JsonNode itemNode : itemsNode) {
            if (itemNode == null || !itemNode.isObject()) {
                continue;
            }
            StructuredItem converted = convertItem(itemNode);
            if (converted != null) {
                result.add(converted);
            }
        }
        return result;
    }

    private List<LlmImageInput> filterImagesReferencedInText(String markdownText, List<LlmImageInput> allImages) {
        if (CollectionUtils.isEmpty(allImages) || !StringUtils.hasText(markdownText)) {
            return List.of();
        }
        List<LlmImageInput> matched = new ArrayList<>();
        for (LlmImageInput image : allImages) {
            if (image != null && StringUtils.hasText(image.fileUrl()) && markdownText.contains(image.fileUrl())) {
                matched.add(image);
            }
        }
        return matched;
    }

    private PaperMetadata convertMetadata(JsonNode root, StructuringRequest request) {
        if (root == null || !root.isObject()) {
            return PaperMetadata.builder().subject(request.getSubjectHint()).build();
        }
        return PaperMetadata.builder()
                .title(textOrNull(root, "title"))
                .year(textOrNull(root, "year"))
                .region(textOrNull(root, "region"))
                .subject(EnumNormalizer.parseSubject(textOrNull(root, "subject"), request.getSubjectHint()))
                .grade(EnumNormalizer.parseGrade(textOrNull(root, "grade")))
                .semester(EnumNormalizer.parseSemester(textOrNull(root, "semester")))
                .fullScore(decimalOrNull(root.get("fullScore")))
                .duration(integerOrNull(root.get("duration")))
                .paperType(EnumNormalizer.parsePaperType(textOrNull(root, "paperType")))
                .examNotice(normalizeExamNotice(textOrNull(root, "examNotice")))
                .build();
    }

    /**
     * 规范化卷首“考生注意”文本：统一换行符、去除多余空白行，并剥离重复的“考生注意：/注意事项：”标题前缀
     */
    private String normalizeExamNotice(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String unified = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        unified = unified.replaceFirst("^(?:\\*{1,2}|#{1,6}\\s*)?(?:考生注意|注意事项|考试说明)[:：]?\\s*(?:\\*{1,2})?\\n?", "");
        List<String> lines = unified.lines()
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
        return lines.isEmpty() ? null : String.join("\n", lines);
    }

    /**
     * 将大模型返回的单个 JSON 节点容错转换为强类型结构化项（大题栏目 / 情境题组 / 独立小题）
     */
    private StructuredItem convertItem(JsonNode node) {
        String rawType = textOrNull(node, "itemType");
        if (!StringUtils.hasText(rawType)) {
            rawType = textOrNull(node, "type");
        }
        ItemType itemType = resolveItemType(rawType, node);
        if (itemType == null) {
            return null;
        }

        return switch (itemType) {
            case SECTION -> {
                String name = textOrNull(node, "name");
                if (!StringUtils.hasText(name)) {
                    yield null;
                }
                yield StructuredItem.section(name, textOrNull(node, "description"));
            }
            case QUESTION_GROUP -> {
                List<StructuredQuestion> subQuestions = new ArrayList<>();
                JsonNode subsNode = node.path("subQuestions");
                if (subsNode.isArray()) {
                    for (JsonNode subNode : subsNode) {
                        if (subNode != null && subNode.isObject()) {
                            StructuredQuestion sq = convertQuestion(subNode);
                            if (StringUtils.hasText(sq.getStem()) || StringUtils.hasText(sq.getLocalMaterial())) {
                                subQuestions.add(sq);
                            }
                        }
                    }
                }
                String title = textOrNull(node, "title");
                String sharedMaterial = textOrNull(node, "sharedMaterial");
                if (!StringUtils.hasText(title) && !StringUtils.hasText(sharedMaterial) && subQuestions.isEmpty()) {
                    yield null;
                }
                yield StructuredItem.questionGroup(
                        title,
                        sharedMaterial,
                        EnumNormalizer.parseContextType(textOrNull(node, "contextType")),
                        subQuestions
                );
            }
            case STANDALONE_QUESTION -> {
                StructuredQuestion question = convertQuestion(node);
                if (!StringUtils.hasText(question.getStem())) {
                    yield null;
                }
                yield StructuredItem.standaloneQuestion(
                        EnumNormalizer.parseContextType(textOrNull(node, "contextType")),
                        question
                );
            }
        };
    }

    private ItemType resolveItemType(String rawType, JsonNode node) {
        if (StringUtils.hasText(rawType)) {
            String normalized = rawType.trim().toUpperCase();
            if ("SECTION".equals(normalized)) {
                return ItemType.SECTION;
            }
            if ("QUESTION_GROUP".equals(normalized) || "GROUP".equals(normalized) || "COMPOSITE".equals(normalized)) {
                return ItemType.QUESTION_GROUP;
            }
            if ("STANDALONE_QUESTION".equals(normalized) || "QUESTION".equals(normalized)) {
                return ItemType.STANDALONE_QUESTION;
            }
        }
        if (node.has("subQuestions") && node.get("subQuestions").isArray()) {
            return ItemType.QUESTION_GROUP;
        }
        if (node.has("stem")) {
            return ItemType.STANDALONE_QUESTION;
        }
        if (node.has("name")) {
            return ItemType.SECTION;
        }
        return null;
    }

    /**
     * 解析单道小题或子问 JSON 节点，完成选项、评分细则及各命题维度枚举的规范化映射
     */
    private StructuredQuestion convertQuestion(JsonNode node) {
        List<QuestionOption> options = parseOptions(node.path("options"));
        List<ScoringPoint> rubric = parseScoringRubric(node.path("scoringRubric"));
        BigDecimal difficultyValue = EnumNormalizer.normalizeDifficultyValue(decimalOrNull(node.get("difficultyValue")));
        QuestionType questionType = EnumNormalizer.parseQuestionType(textOrNull(node, "questionType"), !options.isEmpty());
        DifficultyLevel difficultyLevel = EnumNormalizer.parseDifficultyLevel(
                textOrNull(node, "difficultyLevel"), difficultyValue);
        String cleanedStem = QuestionTextCleaner.cleanQuestionStem(textOrNull(node, "stem"), toOptionMap(options));

        return StructuredQuestion.builder()
                .localMaterial(textOrNull(node, "localMaterial"))
                .questionNo(textOrNull(node, "questionNo"))
                .questionType(questionType)
                .stem(cleanedStem)
                .options(options)
                .answer(textOrNull(node, "answer"))
                .scoringRubric(rubric)
                .analysis(textOrNull(node, "analysis"))
                .score(decimalOrNull(node.get("score")))
                .difficultyValue(difficultyValue)
                .difficultyLevel(difficultyLevel)
                .cognitiveLevel(EnumNormalizer.parseCognitiveLevel(textOrNull(node, "cognitiveLevel")))
                .thinkingLevel(EnumNormalizer.parseThinkingLevel(textOrNull(node, "thinkingLevel")))
                .coreCompetencies(parseStringList(node.path("coreCompetencies")))
                .knowledgePointNames(parseStringList(node.path("knowledgePointNames")))
                .build();
    }

    private List<QuestionOption> parseOptions(JsonNode optionsNode) {
        List<QuestionOption> result = new ArrayList<>();
        if (!optionsNode.isArray()) {
            return result;
        }
        for (JsonNode optionNode : optionsNode) {
            if (!optionNode.isObject()) {
                continue;
            }
            String key = QuestionTextCleaner.cleanOptionKey(textOrNull(optionNode, "key"));
            String content = EnumNormalizer.cleanOptionContent(textOrNull(optionNode, "content"));
            if (StringUtils.hasText(key) || StringUtils.hasText(content)) {
                result.add(new QuestionOption(key, content));
            }
        }
        return result;
    }

    private Map<String, String> toOptionMap(List<QuestionOption> options) {
        if (CollectionUtils.isEmpty(options)) {
            return Map.of();
        }
        Map<String, String> map = new LinkedHashMap<>();
        for (QuestionOption option : options) {
            if (option != null && StringUtils.hasText(option.getKey()) && StringUtils.hasText(option.getContent())) {
                map.putIfAbsent(option.getKey(), option.getContent());
            }
        }
        return map;
    }

    private List<ScoringPoint> parseScoringRubric(JsonNode rubricNode) {
        List<ScoringPoint> result = new ArrayList<>();
        if (!rubricNode.isArray()) {
            return result;
        }
        for (JsonNode pointNode : rubricNode) {
            if (!pointNode.isObject()) {
                continue;
            }
            String point = textOrNull(pointNode, "point");
            BigDecimal score = decimalOrNull(pointNode.get("score"));
            if (StringUtils.hasText(point)) {
                result.add(new ScoringPoint(point.trim(), score));
            }
        }
        return result;
    }

    private List<String> parseStringList(JsonNode arrayNode) {
        List<String> list = new ArrayList<>();
        if (!arrayNode.isArray()) {
            return list;
        }
        for (JsonNode element : arrayNode) {
            String text = element.asText("");
            if (StringUtils.hasText(text)) {
                list.add(text.trim());
            }
        }
        return list;
    }

    /**
     * 跨分块重叠去重与同题组子题合并。
     *
     * <p>针对超长章节带重叠切分产生的重复节点：
     * <ul>
     *     <li>重复出现的同名大题栏目只保留首个；</li>
     *     <li>同一独立题若在相邻分块重复出现，保留信息更完整的一份；</li>
     *     <li>同一情境题组若跨越分块切分，合并其子题列表并对子题按题号/题干去重。</li>
     * </ul>
     */
    private List<StructuredItem> mergeAndDeduplicate(List<StructuredItem> rawItems) {
        if (CollectionUtils.isEmpty(rawItems)) {
            return List.of();
        }
        List<StructuredItem> merged = new ArrayList<>();
        Map<String, Integer> sectionIndexMap = new LinkedHashMap<>();
        Map<String, Integer> standaloneIndexMap = new LinkedHashMap<>();
        Map<String, Integer> groupIndexMap = new LinkedHashMap<>();

        for (StructuredItem item : rawItems) {
            if (item == null || item.getItemType() == null) {
                continue;
            }
            switch (item.getItemType()) {
                case SECTION -> {
                    String sectionKey = EnumNormalizer.normalizeFingerprint(item.getName());
                    if (!sectionIndexMap.containsKey(sectionKey)) {
                        sectionIndexMap.put(sectionKey, merged.size());
                        merged.add(item);
                    }
                }
                case STANDALONE_QUESTION -> {
                    String qKey = buildQuestionFingerprint(item.getQuestion());
                    Integer existingIdx = standaloneIndexMap.get(qKey);
                    if (existingIdx == null) {
                        standaloneIndexMap.put(qKey, merged.size());
                        merged.add(item);
                    } else {
                        StructuredItem existing = merged.get(existingIdx);
                        if (scoreQuestionCompleteness(item.getQuestion())
                                > scoreQuestionCompleteness(existing.getQuestion())) {
                            merged.set(existingIdx, item);
                        }
                    }
                }
                case QUESTION_GROUP -> {
                    String gKey = buildGroupFingerprint(item);
                    Integer existingIdx = groupIndexMap.get(gKey);
                    if (existingIdx == null) {
                        deduplicateSubQuestionsInPlace(item);
                        groupIndexMap.put(gKey, merged.size());
                        merged.add(item);
                    } else {
                        mergeQuestionGroup(merged.get(existingIdx), item);
                    }
                }
                default -> merged.add(item);
            }
        }
        clearRedundantSectionDescriptions(merged);
        return merged;
    }

    private void clearRedundantSectionDescriptions(List<StructuredItem> items) {
        for (int i = 0; i + 1 < items.size(); i++) {
            StructuredItem current = items.get(i);
            StructuredItem next = items.get(i + 1);
            if (current.getItemType() == ItemType.SECTION
                    && next.getItemType() == ItemType.QUESTION_GROUP
                    && QuestionTextCleaner.isRedundantSectionDescription(
                    current.getDescription(), next.getSharedMaterial())) {
                current.setDescription(null);
            }
        }
    }

    private void mergeQuestionGroup(StructuredItem target, StructuredItem incoming) {
        if (!StringUtils.hasText(target.getTitle()) && StringUtils.hasText(incoming.getTitle())) {
            target.setTitle(incoming.getTitle());
        }
        if (safeLength(incoming.getSharedMaterial()) > safeLength(target.getSharedMaterial())) {
            target.setSharedMaterial(incoming.getSharedMaterial());
        }
        if (!StringUtils.hasText(target.getContextType()) && StringUtils.hasText(incoming.getContextType())) {
            target.setContextType(incoming.getContextType());
        }
        List<StructuredQuestion> combined = new ArrayList<>();
        if (target.getSubQuestions() != null) {
            combined.addAll(target.getSubQuestions());
        }
        if (incoming.getSubQuestions() != null) {
            combined.addAll(incoming.getSubQuestions());
        }
        target.setSubQuestions(deduplicateQuestions(combined));
    }

    private void deduplicateSubQuestionsInPlace(StructuredItem group) {
        if (group.getSubQuestions() != null) {
            group.setSubQuestions(deduplicateQuestions(group.getSubQuestions()));
        }
    }

    private List<StructuredQuestion> deduplicateQuestions(List<StructuredQuestion> questions) {
        List<StructuredQuestion> result = new ArrayList<>();
        Map<String, Integer> indexMap = new LinkedHashMap<>();
        for (StructuredQuestion q : questions) {
            String key = buildQuestionFingerprint(q);
            Integer existingIdx = indexMap.get(key);
            if (existingIdx == null) {
                indexMap.put(key, result.size());
                result.add(q);
            } else if (scoreQuestionCompleteness(q) > scoreQuestionCompleteness(result.get(existingIdx))) {
                result.set(existingIdx, q);
            }
        }
        return result;
    }

    private String buildGroupFingerprint(StructuredItem group) {
        String materialFp = EnumNormalizer.normalizeFingerprint(group.getSharedMaterial());
        if (materialFp.length() > 40) {
            return "M:" + materialFp.substring(0, 40);
        }
        if (StringUtils.hasText(materialFp)) {
            return "M:" + materialFp;
        }
        return "T:" + EnumNormalizer.normalizeFingerprint(group.getTitle());
    }

    private String buildQuestionFingerprint(StructuredQuestion question) {
        if (question == null) {
            return "";
        }
        String stemFp = EnumNormalizer.normalizeFingerprint(question.getStem());
        String stemPrefix = stemFp.length() > 36 ? stemFp.substring(0, 36) : stemFp;
        String noFp = EnumNormalizer.normalizeFingerprint(question.getQuestionNo());
        return noFp + "#" + stemPrefix;
    }

    private int scoreQuestionCompleteness(StructuredQuestion q) {
        if (q == null) {
            return 0;
        }
        int score = safeLength(q.getStem()) + safeLength(q.getAnswer()) + safeLength(q.getAnalysis());
        if (q.getOptions() != null) {
            score += q.getOptions().size() * 10;
        }
        if (q.getScoringRubric() != null) {
            score += q.getScoringRubric().size() * 10;
        }
        if (q.getKnowledgePointNames() != null) {
            score += q.getKnowledgePointNames().size() * 5;
        }
        return score;
    }

    private int safeLength(String text) {
        return text == null ? 0 : text.length();
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            return null;
        }
        String text = child.asText();
        return StringUtils.hasText(text) ? text.trim() : null;
    }

    private BigDecimal decimalOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String text = node.asText("").trim();
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Integer integerOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isInt() || node.isLong()) {
            return node.intValue();
        }
        String text = node.asText("").trim();
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private record ChunkItemsResult(int index, List<StructuredItem> items) {
    }
}
