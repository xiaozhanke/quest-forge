package com.xiaozhanke.questforge.service.chat;

import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.exception.LlmClientException;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatFocusContextDTO;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatSendDTO;
import com.xiaozhanke.questforge.model.entity.PaperChatAttachment;
import com.xiaozhanke.questforge.model.entity.PaperChatMessage;
import com.xiaozhanke.questforge.model.entity.PaperChatSession;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatCitationVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatProposalVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatToolStepVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatUsageVO;
import com.xiaozhanke.questforge.service.PaperChatService;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamListener;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamRequest;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamResult;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.StreamCancellation;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ToolCall;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * 组卷 AI 命题助手流式对话编排引擎。
 *
 * <p>基于 JDK 21 虚拟线程异步驱动 {@link SseEmitter}，实现：
 * 1. KV Cache 友好的「静态系统前缀 + 冻结整卷基线快照 + 动态增量 Diff 尾注」多轮上下文组装；
 * 2. 思考模式与工具调用协同时严格回传 {@code reasoning_content}、{@code tool_calls} 与 {@code server_tool_calls}；
 * 3. 单轮最多 4 次 Tool Loop 自动执行只读查询或产出 Proposal 提案卡片，第 5 次不挂工具保障稳定收尾；
 * 4. 客户端断开或停止生成时通过 {@link StreamCancellation} 立即取消上游 DeepSeek HTTP 请求节省 Token。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
public class PaperChatOrchestrator {

    /**
     * 单次 SSE 连接超时时间（10 分钟）
     */
    private static final long SSE_TIMEOUT_MS = 10L * 60L * 1000L;

    /**
     * 单轮用户提问允许的最大工具调用循环次数
     */
    public static final int MAX_TOOL_LOOPS = 4;

    private final PaperChatService paperChatService;
    private final PaperContextSnapshotBuilder snapshotBuilder;
    private final PaperChatPromptBuilder promptBuilder;
    private final PaperChatToolRegistry toolRegistry;
    private final DeepSeekChatClient deepSeekChatClient;
    private final DeepSeekProperties deepSeekProperties;
    private final ObjectMapper objectMapper;
    private final Executor asyncExecutor;

    @Autowired
    public PaperChatOrchestrator(PaperChatService paperChatService,
                                 PaperContextSnapshotBuilder snapshotBuilder,
                                 PaperChatPromptBuilder promptBuilder,
                                 PaperChatToolRegistry toolRegistry,
                                 DeepSeekChatClient deepSeekChatClient,
                                 DeepSeekProperties deepSeekProperties,
                                 ObjectMapper objectMapper) {
        this(paperChatService, snapshotBuilder, promptBuilder, toolRegistry,
                deepSeekChatClient, deepSeekProperties, objectMapper,
                Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * 可注入受控执行器的构造器（供单元测试同步确定性验证 SSE 事件流）
     */
    PaperChatOrchestrator(PaperChatService paperChatService,
                          PaperContextSnapshotBuilder snapshotBuilder,
                          PaperChatPromptBuilder promptBuilder,
                          PaperChatToolRegistry toolRegistry,
                          DeepSeekChatClient deepSeekChatClient,
                          DeepSeekProperties deepSeekProperties,
                          ObjectMapper objectMapper,
                          Executor asyncExecutor) {
        this.paperChatService = paperChatService;
        this.snapshotBuilder = snapshotBuilder;
        this.promptBuilder = promptBuilder;
        this.toolRegistry = toolRegistry;
        this.deepSeekChatClient = deepSeekChatClient;
        this.deepSeekProperties = deepSeekProperties;
        this.objectMapper = objectMapper;
        this.asyncExecutor = asyncExecutor;
    }

    /**
     * 校验前置权限与凭证，同步落库本轮提问后，启动虚拟线程异步执行 SSE 流式对话与工具循环
     *
     * @param paperId   试卷 ID
     * @param sessionId 会话 ID
     * @param dto       发送消息请求参数
     * @return SSE 流发射器
     */
    public SseEmitter streamMessage(Long paperId, Long sessionId, PaperChatSendDTO dto) {
        String owner = paperChatService.requireCurrentUsername();
        PaperChatSession existingSession = paperChatService.getOwnedSession(paperId, sessionId, owner);
        String apiKey = paperChatService.requireUserApiKey(owner);

        Map<String, String> previousHashes = paperChatService.parseSyncedHashes(
                existingSession.getSyncedItemHashesJson());
        PaperContextSnapshotBuilder.IncrementalDelta delta =
                snapshotBuilder.buildIncrementalDelta(paperId, previousHashes);

        PaperChatFocusContextDTO focusDto = dto.getFocusContext();
        PaperContextSnapshotBuilder.FocusContextPayload focusPayload = focusDto != null
                ? snapshotBuilder.buildFocusContext(
                        delta.composition(),
                        focusDto.getPaperItemId(),
                        focusDto.getSubQuestionId(),
                        focusDto.getDisplayNo())
                : new PaperContextSnapshotBuilder.FocusContextPayload("", List.of());

        PaperChatService.PreparedTurnContext prepared =
                paperChatService.prepareUserTurn(paperId, sessionId, owner, dto, delta);

        boolean thinkingEnabled = Boolean.TRUE.equals(prepared.session().getThinkingEnabled());
        boolean webSearchEnabled = Boolean.TRUE.equals(prepared.session().getWebSearchEnabled());
        boolean shouldGenerateTitle = !StringUtils.hasText(prepared.session().getTitle())
                || PaperChatService.DEFAULT_SESSION_TITLE.equals(prepared.session().getTitle().trim());
        String reasoningEffort = StringUtils.hasText(dto.getReasoningEffort())
                ? dto.getReasoningEffort().trim()
                : deepSeekProperties.getReasoningEffort();

        List<Map<String, Object>> messages = buildInitialMessages(prepared, focusPayload);

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        StreamCancellation cancellation = new StreamCancellation();
        emitter.onCompletion(cancellation::cancel);
        emitter.onTimeout(() -> {
            cancellation.cancel();
            emitter.complete();
        });
        emitter.onError(ex -> cancellation.cancel());

        TurnExecutionContext execCtx = new TurnExecutionContext(
                paperId,
                prepared.session(),
                prepared.currentUserMessage().getId(),
                prepared.assistantMessageId(),
                prepared.nextSeqNo(),
                apiKey,
                thinkingEnabled,
                webSearchEnabled,
                shouldGenerateTitle,
                buildFallbackTitle(dto),
                reasoningEffort,
                delta.composition(),
                messages
        );

        asyncExecutor.execute(() -> runTurnAsync(execCtx, emitter, cancellation));
        return emitter;
    }

    private void runTurnAsync(TurnExecutionContext ctx, SseEmitter emitter, StreamCancellation cancellation) {
        sendEvent(emitter, cancellation, "message_start", Map.of(
                "userMessageId", String.valueOf(ctx.userMessageId),
                "assistantMessageId", String.valueOf(ctx.assistantMessageId)
        ));

        int nextSeqNo = ctx.initialNextSeqNo;
        List<PaperChatProposalVO> collectedProposals = new ArrayList<>();
        Map<String, PaperChatCitationVO> collectedCitations = new LinkedHashMap<>();
        List<Map<String, Object>> lastServerToolCalls = new ArrayList<>();
        List<Map<String, Object>> lastRawAnnotations = new ArrayList<>();
        StringBuilder finalContent = new StringBuilder();
        StringBuilder finalReasoning = new StringBuilder();
        StringBuilder roundContent = new StringBuilder();
        StringBuilder roundReasoning = new StringBuilder();
        PaperChatUsageVO aggregatedUsage = null;
        boolean titleAlreadyUpdated = !ctx.shouldGenerateTitle;

        try {
            boolean finished = false;
            for (int round = 0; round <= MAX_TOOL_LOOPS && !finished && !cancellation.isCancelled(); round++) {
                boolean allowTools = round < MAX_TOOL_LOOPS;
                // DeepSeek 服务端约束：自定义业务工具与内置联网搜索仅在思考模式下可同时启用
                boolean effectiveWebSearch = ctx.webSearchEnabled && ctx.thinkingEnabled;
                List<Map<String, Object>> tools = allowTools
                        ? toolRegistry.buildToolDefinitions(effectiveWebSearch)
                        : List.of();

                roundContent.setLength(0);
                roundReasoning.setLength(0);
                Set<String> announcedServerTools = new LinkedHashSet<>();
                boolean enableTitle = !titleAlreadyUpdated;

                ChatStreamRequest request = ChatStreamRequest.builder()
                        .apiKey(ctx.apiKey)
                        .baseUrl(deepSeekProperties.getBaseUrl())
                        .model(resolveModel(ctx.session))
                        .messages(ctx.messages)
                        .tools(tools)
                        .thinkingEnabled(ctx.thinkingEnabled)
                        .reasoningEffort(ctx.reasoningEffort)
                        .enableTitle(enableTitle)
                        .safetyCheckLevel("high")
                        .includeUsage(true)
                        .build();

                final boolean[] titleUpdatedInRound = {false};
                ChatStreamListener listener = new ChatStreamListener() {
                    @Override
                    public void onThinkingDelta(String delta) {
                        roundReasoning.append(delta);
                        sendEvent(emitter, cancellation, "thinking_delta", Map.of("delta", delta));
                    }

                    @Override
                    public void onContentDelta(String delta) {
                        roundContent.append(delta);
                        sendEvent(emitter, cancellation, "content_delta", Map.of("delta", delta));
                    }

                    @Override
                    public void onServerToolBlock(JsonNode block) {
                        String toolName = resolveServerToolName(block);
                        if (StringUtils.hasText(toolName) && announcedServerTools.add(toolName)) {
                            sendEvent(emitter, cancellation, "tool_status", PaperChatToolStepVO.builder()
                                    .tool(toolName)
                                    .label(toolRegistry.resolveToolLabel(toolName))
                                    .status("running")
                                    .build());
                        }
                    }

                    @Override
                    public void onCitation(PaperChatCitationVO citation) {
                        if (citation != null && StringUtils.hasText(citation.getUrl())) {
                            collectedCitations.putIfAbsent(citation.getUrl(), citation);
                        }
                    }

                    @Override
                    public void onTitle(String title) {
                        if (StringUtils.hasText(title)) {
                            titleUpdatedInRound[0] = true;
                            paperChatService.updateSessionTitle(ctx.session.getId(), title);
                            sendEvent(emitter, cancellation, "title_updated", Map.of("title", title));
                        }
                    }
                };

                ChatStreamResult result = deepSeekChatClient.streamChat(request, listener, cancellation);
                if (titleUpdatedInRound[0] || StringUtils.hasText(result.generatedTitle())) {
                    if (!titleUpdatedInRound[0] && StringUtils.hasText(result.generatedTitle())) {
                        paperChatService.updateSessionTitle(ctx.session.getId(), result.generatedTitle());
                        sendEvent(emitter, cancellation, "title_updated", Map.of("title", result.generatedTitle()));
                    }
                    titleAlreadyUpdated = true;
                }

                aggregatedUsage = mergeUsage(aggregatedUsage, result.usage());
                for (PaperChatCitationVO citation : result.citations()) {
                    if (citation != null && StringUtils.hasText(citation.getUrl())) {
                        collectedCitations.putIfAbsent(citation.getUrl(), citation);
                    }
                }
                for (String serverTool : announcedServerTools) {
                    sendEvent(emitter, cancellation, "tool_status", PaperChatToolStepVO.builder()
                            .tool(serverTool)
                            .label(toolRegistry.resolveToolLabel(serverTool))
                            .status("completed")
                            .build());
                }

                if (cancellation.isCancelled() || result.cancelled()) {
                    appendNonEmpty(finalContent, result.content());
                    appendNonEmpty(finalReasoning, result.reasoningContent());
                    break;
                }

                if (allowTools && result.hasToolCalls()) {
                    // 工具循环中间轮次：严格保留 reasoning_content + tool_calls + server_tool_calls
                    List<Map<String, Object>> rawToolCalls = result.toolCalls().stream()
                            .map(ToolCall::toRequestMap)
                            .toList();
                    Map<String, Object> roundServerBlocks = buildServerBlocksWrapper(
                            result.serverToolCalls(), result.rawAnnotations(), result.citations());

                    ctx.messages.add(result.toAssistantMessageMap(true));

                    List<PaperChatService.ToolOutputRecord> toolOutputs = new ArrayList<>();
                    for (ToolCall tc : result.toolCalls()) {
                        if (cancellation.isCancelled()) {
                            break;
                        }
                        String label = toolRegistry.resolveToolLabel(tc.name());
                        sendEvent(emitter, cancellation, "tool_status", PaperChatToolStepVO.builder()
                                .callId(tc.id())
                                .tool(tc.name())
                                .label(label)
                                .status("running")
                                .build());

                        PaperChatToolRegistry.ToolExecutionResult execRes = toolRegistry.execute(
                                ctx.paperId, ctx.latestComposition, tc.name(), tc.arguments());

                        toolOutputs.add(new PaperChatService.ToolOutputRecord(tc.id(), tc.name(), execRes.output()));
                        ctx.messages.add(buildToolMessageMap(tc.id(), execRes.output()));

                        if (execRes.proposal() != null) {
                            PaperChatProposalVO proposalVo = toProposalVo(execRes.proposal());
                            collectedProposals.add(proposalVo);
                            sendEvent(emitter, cancellation, "proposal", proposalVo);
                        }

                        sendEvent(emitter, cancellation, "tool_status", PaperChatToolStepVO.builder()
                                .callId(tc.id())
                                .tool(tc.name())
                                .label(label)
                                .status(execRes.success() ? "completed" : "failed")
                                .build());
                    }

                    nextSeqNo = paperChatService.appendToolRoundMessages(
                            ctx.session.getId(),
                            nextSeqNo,
                            result.content(),
                            result.reasoningContent(),
                            rawToolCalls,
                            roundServerBlocks,
                            toolOutputs
                    );
                    roundContent.setLength(0);
                    roundReasoning.setLength(0);
                    continue;
                }

                // 最终收尾回复轮次
                finalContent.setLength(0);
                finalContent.append(result.content() != null ? result.content() : "");
                finalReasoning.setLength(0);
                finalReasoning.append(result.reasoningContent() != null ? result.reasoningContent() : "");
                roundContent.setLength(0);
                roundReasoning.setLength(0);
                lastServerToolCalls = new ArrayList<>(result.serverToolCalls());
                lastRawAnnotations = new ArrayList<>(result.rawAnnotations());
                finished = true;
            }

            List<PaperChatCitationVO> finalCitations = new ArrayList<>(collectedCitations.values());
            if (!finalCitations.isEmpty() && !cancellation.isCancelled()) {
                sendEvent(emitter, cancellation, "citations", Map.of("items", finalCitations));
            }
            if (aggregatedUsage != null && !cancellation.isCancelled()) {
                sendEvent(emitter, cancellation, "usage", aggregatedUsage);
            }

            Map<String, Object> finalServerWrapper = buildServerBlocksWrapper(
                    lastServerToolCalls, lastRawAnnotations, finalCitations);
            paperChatService.finalizeAssistantMessage(
                    ctx.session.getId(),
                    ctx.assistantMessageId,
                    nextSeqNo,
                    finalContent.toString(),
                    finalReasoning.toString(),
                    finalServerWrapper,
                    collectedProposals,
                    aggregatedUsage
            );

            if (!titleAlreadyUpdated && !cancellation.isCancelled() && StringUtils.hasText(ctx.fallbackTitle)) {
                paperChatService.updateSessionTitle(ctx.session.getId(), ctx.fallbackTitle);
                sendEvent(emitter, cancellation, "title_updated", Map.of("title", ctx.fallbackTitle));
            }

            if (!cancellation.isCancelled()) {
                sendEvent(emitter, cancellation, "done", Map.of(
                        "assistantMessageId", String.valueOf(ctx.assistantMessageId)
                ));
                emitter.complete();
            }
        } catch (LlmClientException ex) {
            log.warn("试卷 AI 对话上游模型调用失败: [paperId={}, sessionId={}, status={}, message={}]",
                    ctx.paperId, ctx.session.getId(), ex.getStatusCode(), ex.getFriendlyMessage());
            appendNonEmpty(finalContent, roundContent.toString());
            appendNonEmpty(finalReasoning, roundReasoning.toString());
            persistPartialOnFailure(ctx, nextSeqNo, finalContent.toString(), finalReasoning.toString(),
                    collectedProposals, aggregatedUsage);
            sendEvent(emitter, cancellation, "error", Map.of(
                    "code", ex.getStatusCode(),
                    "message", ex.getFriendlyMessage()
            ));
            completeQuietly(emitter);
        } catch (Exception ex) {
            log.error("试卷 AI 对话编排发生未预期异常: [paperId={}, sessionId={}]",
                    ctx.paperId, ctx.session.getId(), ex);
            appendNonEmpty(finalContent, roundContent.toString());
            appendNonEmpty(finalReasoning, roundReasoning.toString());
            persistPartialOnFailure(ctx, nextSeqNo, finalContent.toString(), finalReasoning.toString(),
                    collectedProposals, aggregatedUsage);
            sendEvent(emitter, cancellation, "error", Map.of(
                    "code", 500,
                    "message", "AI 命题助手服务暂时异常，请稍后重试。"
            ));
            completeQuietly(emitter);
        }
    }

    /**
     * 组装 KV Cache 友好的多轮 messages 列表：
     * Message 0（静态系统前缀） + Message 1/2（冻结基线快照） + 历史消息精确回放 + 当前轮增量/聚焦/附件/插图消息
     */
    List<Map<String, Object>> buildInitialMessages(PaperChatService.PreparedTurnContext prepared,
                                                   PaperContextSnapshotBuilder.FocusContextPayload focusPayload) {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.of(
                "role", "system",
                "content", promptBuilder.getStaticSystemPrompt()
        ));
        messages.add(Map.of(
                "role", "user",
                "content", promptBuilder.buildBaselineUserMessage(prepared.session().getBaselineSnapshotText())
        ));
        messages.add(Map.of(
                "role", "assistant",
                "content", promptBuilder.getBaselineAssistantAck()
        ));

        for (PaperChatMessage historyMsg : prepared.historyMessages()) {
            Map<String, Object> mapped = toReplayMessageMap(historyMsg, prepared.attachmentMap());
            if (mapped != null) {
                messages.add(mapped);
            }
        }

        messages.add(buildCurrentUserMessageMap(
                prepared.currentUserMessage(),
                prepared.currentAttachments(),
                focusPayload
        ));
        return messages;
    }

    private Map<String, Object> toReplayMessageMap(PaperChatMessage msg,
                                                   Map<Long, PaperChatAttachment> attachmentMap) {
        String role = msg.getRole();
        if ("user".equals(role)) {
            String text = composeUserText(msg.getContextDeltaText(), formatStoredFocusText(msg.getFocusContextJson()),
                    msg.getContent());
            List<PaperChatAttachment> attachments = resolveStoredAttachments(msg.getAttachmentIdsJson(), attachmentMap);
            if (attachments.isEmpty()) {
                return Map.of("role", "user", "content", text);
            }
            List<Map<String, Object>> parts = new ArrayList<>();
            parts.add(Map.of("type", "text", "text", text));
            for (PaperChatAttachment attach : attachments) {
                parts.add(Map.of("type", "file", "file_id", attach.getDeepseekFileId()));
            }
            return Map.of("role", "user", "content", parts);
        }

        if ("assistant".equals(role)) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("role", "assistant");
            map.put("content", msg.getContent() != null ? msg.getContent() : "");

            List<Map<String, Object>> toolCalls = parseListOfMaps(msg.getToolCallsJson());
            if (!toolCalls.isEmpty()) {
                // 含自定义 tool_calls 的历史轮次必须回传 reasoning_content 与 tool_calls
                if (StringUtils.hasText(msg.getReasoningContent())) {
                    map.put("reasoning_content", msg.getReasoningContent());
                }
                map.put("tool_calls", toolCalls);
            }
            List<Map<String, Object>> serverToolCalls = extractServerToolCalls(msg.getServerToolBlocksJson());
            if (!serverToolCalls.isEmpty()) {
                map.put("server_tool_calls", serverToolCalls);
            }
            return map;
        }

        if ("tool".equals(role)) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("role", "tool");
            map.put("tool_call_id", msg.getToolCallId() != null ? msg.getToolCallId() : "");
            map.put("content", msg.getContent() != null ? msg.getContent() : "");
            return map;
        }
        return null;
    }

    private Map<String, Object> buildCurrentUserMessageMap(PaperChatMessage currentUserMsg,
                                                           List<PaperChatAttachment> currentAttachments,
                                                           PaperContextSnapshotBuilder.FocusContextPayload focus) {
        String focusText = focus != null ? focus.focusText() : "";
        String text = composeUserText(currentUserMsg.getContextDeltaText(), focusText, currentUserMsg.getContent());
        List<PaperContextSnapshotBuilder.InlineImage> images =
                focus != null && focus.images() != null ? focus.images() : List.of();

        if (CollectionUtils.isEmpty(currentAttachments) && images.isEmpty()) {
            return Map.of("role", "user", "content", text);
        }

        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(Map.of("type", "text", "text", text));
        for (PaperChatAttachment attach : currentAttachments) {
            parts.add(Map.of("type", "file", "file_id", attach.getDeepseekFileId()));
        }
        for (PaperContextSnapshotBuilder.InlineImage image : images) {
            parts.add(Map.of(
                    "type", "image_url",
                    "image_url", Map.of("url", image.dataUri())
            ));
        }
        return Map.of("role", "user", "content", parts);
    }

    private String composeUserText(String deltaText, String focusText, String userContent) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(deltaText)) {
            sb.append(deltaText.trim()).append("\n\n");
        }
        if (StringUtils.hasText(focusText)) {
            sb.append(focusText.trim()).append("\n\n");
        }
        sb.append(userContent != null ? userContent.trim() : "");
        return sb.toString();
    }

    private String formatStoredFocusText(String focusContextJson) {
        if (!StringUtils.hasText(focusContextJson)) {
            return "";
        }
        try {
            PaperChatFocusContextDTO dto = objectMapper.readValue(focusContextJson, PaperChatFocusContextDTO.class);
            if (dto == null || dto.getPaperItemId() == null) {
                return "";
            }
            StringBuilder sb = new StringBuilder("[当前聚焦题位] targetPaperItemId=").append(dto.getPaperItemId());
            if (dto.getSubQuestionId() != null) {
                sb.append(", targetSubQuestionId=").append(dto.getSubQuestionId());
            }
            if (StringUtils.hasText(dto.getDisplayNo())) {
                sb.append(", 题号=").append(dto.getDisplayNo());
            }
            return sb.toString();
        } catch (JacksonException ex) {
            return "";
        }
    }

    private List<PaperChatAttachment> resolveStoredAttachments(String attachmentIdsJson,
                                                               Map<Long, PaperChatAttachment> attachmentMap) {
        if (!StringUtils.hasText(attachmentIdsJson) || CollectionUtils.isEmpty(attachmentMap)) {
            return List.of();
        }
        try {
            List<Long> ids = objectMapper.readValue(attachmentIdsJson, new TypeReference<List<Long>>() {
            });
            if (CollectionUtils.isEmpty(ids)) {
                return List.of();
            }
            List<PaperChatAttachment> list = new ArrayList<>();
            for (Long id : ids) {
                PaperChatAttachment entity = attachmentMap.get(id);
                if (entity != null) {
                    list.add(entity);
                }
            }
            return list;
        } catch (JacksonException ex) {
            return List.of();
        }
    }

    private Map<String, Object> buildToolMessageMap(String toolCallId, String output) {
        Map<String, Object> msg = new LinkedHashMap<>();
        msg.put("role", "tool");
        msg.put("tool_call_id", toolCallId != null ? toolCallId : "");
        msg.put("content", output != null ? output : "");
        return msg;
    }

    private PaperChatProposalVO toProposalVo(PaperChatToolRegistry.GeneratedProposal generated) {
        return PaperChatProposalVO.builder()
                .proposalId(generated.proposalId())
                .type(generated.type())
                .status(generated.status())
                .summary(generated.summary())
                .baseHash(generated.baseHash())
                .payload(generated.payload())
                .build();
    }

    private Map<String, Object> buildServerBlocksWrapper(List<Map<String, Object>> serverToolCalls,
                                                         List<Map<String, Object>> rawAnnotations,
                                                         List<PaperChatCitationVO> citations) {
        Map<String, Object> wrapper = new LinkedHashMap<>();
        if (!CollectionUtils.isEmpty(serverToolCalls)) {
            wrapper.put("serverToolCalls", serverToolCalls);
        }
        if (!CollectionUtils.isEmpty(rawAnnotations)) {
            wrapper.put("annotations", rawAnnotations);
        }
        if (!CollectionUtils.isEmpty(citations)) {
            wrapper.put("citations", citations);
        }
        return wrapper.isEmpty() ? null : wrapper;
    }

    private List<Map<String, Object>> parseListOfMaps(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            List<Map<String, Object>> parsed = objectMapper.readValue(
                    json, new TypeReference<List<Map<String, Object>>>() {
                    });
            return parsed != null ? parsed : List.of();
        } catch (JacksonException ex) {
            return List.of();
        }
    }

    private List<Map<String, Object>> extractServerToolCalls(String serverJson) {
        if (!StringUtils.hasText(serverJson)) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(serverJson);
            JsonNode node = root.get("serverToolCalls");
            if (node == null || !node.isArray() || node.isEmpty()) {
                return List.of();
            }
            return objectMapper.convertValue(node, new TypeReference<List<Map<String, Object>>>() {
            });
        } catch (JacksonException ex) {
            return List.of();
        }
    }

    private String resolveServerToolName(JsonNode block) {
        if (block == null || block.isNull()) {
            return null;
        }
        String type = block.path("type").asString("");
        if (StringUtils.hasText(type)) {
            return type;
        }
        String name = block.path("name").asString("");
        return StringUtils.hasText(name) ? name : null;
    }

    private PaperChatUsageVO mergeUsage(PaperChatUsageVO prev, PaperChatUsageVO current) {
        if (current == null) {
            return prev;
        }
        if (prev == null) {
            return current;
        }
        return PaperChatUsageVO.builder()
                .promptTokens(current.getPromptTokens() != null ? current.getPromptTokens() : prev.getPromptTokens())
                .cacheHitTokens(current.getCacheHitTokens() != null
                        ? current.getCacheHitTokens()
                        : prev.getCacheHitTokens())
                .cacheMissTokens(current.getCacheMissTokens() != null
                        ? current.getCacheMissTokens()
                        : prev.getCacheMissTokens())
                .completionTokens(sumNullable(prev.getCompletionTokens(), current.getCompletionTokens()))
                .reasoningTokens(sumNullable(prev.getReasoningTokens(), current.getReasoningTokens()))
                .totalTokens(sumNullable(prev.getTotalTokens(), current.getTotalTokens()))
                .build();
    }

    private Integer sumNullable(Integer a, Integer b) {
        if (a == null && b == null) {
            return null;
        }
        return (a != null ? a : 0) + (b != null ? b : 0);
    }

    private void persistPartialOnFailure(TurnExecutionContext ctx,
                                         int nextSeqNo,
                                         String partialContent,
                                         String partialReasoning,
                                         List<PaperChatProposalVO> proposals,
                                         PaperChatUsageVO usage) {
        try {
            paperChatService.finalizeAssistantMessage(
                    ctx.session.getId(),
                    ctx.assistantMessageId,
                    nextSeqNo,
                    partialContent,
                    partialReasoning,
                    null,
                    proposals,
                    usage
            );
        } catch (Exception ex) {
            log.warn("异常收尾持久化部分助手消息失败: [messageId={}, error={}]",
                    ctx.assistantMessageId, ex.getMessage());
        }
    }

    private void sendEvent(SseEmitter emitter, StreamCancellation cancellation, String eventName, Object data) {
        if (cancellation.isCancelled()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            log.debug("SSE 推送中断（客户端已断开连接）: [event={}, error={}]", eventName, ex.getMessage());
            cancellation.cancel();
        }
    }

    private void completeQuietly(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (Exception ex) {
            log.debug("关闭 SSE 连接忽略异常: {}", ex.getMessage());
        }
    }

    private void appendNonEmpty(StringBuilder sb, String value) {
        if (StringUtils.hasText(value)) {
            if (!sb.isEmpty()) {
                sb.append("\n");
            }
            sb.append(value);
        }
    }

    private String resolveModel(PaperChatSession session) {
        if (StringUtils.hasText(session.getModel())) {
            return session.getModel().trim();
        }
        return StringUtils.hasText(deepSeekProperties.getModel())
                ? deepSeekProperties.getModel().trim()
                : DeepSeekChatClient.DEFAULT_MODEL;
    }

    private String buildFallbackTitle(PaperChatSendDTO dto) {
        StringBuilder sb = new StringBuilder();
        PaperChatFocusContextDTO focus = dto.getFocusContext();
        if (focus != null && StringUtils.hasText(focus.getDisplayNo())) {
            sb.append("第").append(focus.getDisplayNo().trim()).append("题 · ");
        }
        String content = dto.getContent() != null ? dto.getContent().replaceAll("\\s+", " ").trim() : "";
        if (!content.isEmpty()) {
            sb.append(content);
        }
        String raw = sb.toString().trim();
        if (raw.isEmpty()) {
            return null;
        }
        int maxLen = 24;
        return raw.length() > maxLen ? raw.substring(0, maxLen) + "…" : raw;
    }

    private record TurnExecutionContext(
            Long paperId,
            PaperChatSession session,
            Long userMessageId,
            Long assistantMessageId,
            int initialNextSeqNo,
            String apiKey,
            boolean thinkingEnabled,
            boolean webSearchEnabled,
            boolean shouldGenerateTitle,
            String fallbackTitle,
            String reasoningEffort,
            PaperCompositionVO latestComposition,
            List<Map<String, Object>> messages
    ) {
    }
}
