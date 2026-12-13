package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.chat.CreatePaperChatSessionDTO;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatFocusContextDTO;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatSendDTO;
import com.xiaozhanke.questforge.model.dto.chat.UpdateProposalStatusDTO;
import com.xiaozhanke.questforge.model.entity.PaperChatAttachment;
import com.xiaozhanke.questforge.model.entity.PaperChatMessage;
import com.xiaozhanke.questforge.model.entity.PaperChatSession;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatAttachmentVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatCitationVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatMessageVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatProposalVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatSessionVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatToolStepVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatUsageVO;
import com.xiaozhanke.questforge.repository.PaperChatAttachmentRepository;
import com.xiaozhanke.questforge.repository.PaperChatMessageRepository;
import com.xiaozhanke.questforge.repository.PaperChatSessionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import com.xiaozhanke.questforge.service.chat.PaperChatToolRegistry;
import com.xiaozhanke.questforge.service.chat.PaperContextSnapshotBuilder;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient;
import com.xiaozhanke.questforge.service.llm.DeepSeekFileClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 试卷 AI 命题助手核心业务服务。
 *
 * <p>负责对话会话 CRUD、严格基于 {@code owner_username} 的会话与附件隔离、
 * 参考文件转发上传至 DeepSeek Files API、提案状态回写以及流式编排所需的短事务持久化操作。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaperChatService {

    /**
     * 新建会话默认标题（首轮将由 DeepSeek 自动回填覆盖）
     */
    public static final String DEFAULT_SESSION_TITLE = "新对话";

    /**
     * 预分配最终助手回复消息的序号偏移量，避免与中间工具调用消息序号冲突
     */
    private static final int ASSISTANT_PLACEHOLDER_SEQ_OFFSET = 100;
    private static final int MAX_TITLE_LENGTH = 120;

    private final PaperRepository paperRepository;
    private final PaperChatSessionRepository sessionRepository;
    private final PaperChatMessageRepository messageRepository;
    private final PaperChatAttachmentRepository attachmentRepository;
    private final PaperContextSnapshotBuilder snapshotBuilder;
    private final PaperChatToolRegistry toolRegistry;
    private final UserAiCredentialService userAiCredentialService;
    private final DeepSeekFileClient deepSeekFileClient;
    private final DeepSeekProperties deepSeekProperties;
    private final AuthenticationHelper authenticationHelper;
    private final ObjectMapper objectMapper;

    /**
     * 查询当前用户在指定试卷下的所有活跃会话（按更新时间倒序）
     *
     * @param paperId 试卷 ID
     * @return 会话列表
     */
    @Transactional(readOnly = true)
    public List<PaperChatSessionVO> listSessions(Long paperId) {
        ensurePaperExists(paperId);
        String owner = requireCurrentUsername();
        List<PaperChatSession> sessions =
                sessionRepository.findByPaperIdAndOwnerUsernameOrderByUpdateTimeDesc(paperId, owner);
        if (sessions.isEmpty()) {
            return List.of();
        }
        return sessions.stream()
                .map(session -> toSessionVo(session, messageRepository.countBySessionId(session.getId())))
                .toList();
    }

    /**
     * 创建新会话并冻结当前整卷基线快照（保障后续多轮对话 KV Cache 前缀命中）
     *
     * @param paperId 试卷 ID
     * @param dto     可选初始会话参数
     * @return 新创建的会话视图
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperChatSessionVO createSession(Long paperId, CreatePaperChatSessionDTO dto) {
        ensurePaperExists(paperId);
        String owner = requireCurrentUsername();

        PaperContextSnapshotBuilder.BaselineSnapshot baseline = snapshotBuilder.buildBaselineSnapshot(paperId);

        PaperChatSession session = new PaperChatSession();
        session.setPaperId(paperId);
        session.setOwnerUsername(owner);
        String title = dto != null && StringUtils.hasText(dto.getTitle())
                ? truncateTitle(dto.getTitle().trim())
                : DEFAULT_SESSION_TITLE;
        session.setTitle(title);
        session.setModel(resolveDefaultModel());
        session.setThinkingEnabled(dto == null || dto.getThinkingEnabled() == null
                ? Boolean.TRUE
                : dto.getThinkingEnabled());
        session.setWebSearchEnabled(dto == null || dto.getWebSearchEnabled() == null
                ? Boolean.TRUE
                : dto.getWebSearchEnabled());
        session.setBaselineSnapshotText(baseline.snapshotText());
        session.setSyncedItemHashesJson(writeJson(baseline.itemHashes(), "{}"));

        PaperChatSession saved = sessionRepository.save(session);
        log.info("创建试卷 AI 对话会话成功: [paperId={}, sessionId={}, owner={}]", paperId, saved.getId(), owner);
        return toSessionVo(saved, 0L);
    }

    /**
     * 软删除指定会话及其消息记录（严格校验归属权）
     *
     * @param paperId   试卷 ID
     * @param sessionId 会话 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(Long paperId, Long sessionId) {
        String owner = requireCurrentUsername();
        PaperChatSession session = findOwnedSessionOrThrow(paperId, sessionId, owner);
        messageRepository.deleteBySessionId(session.getId());
        sessionRepository.delete(session);
        log.info("软删除试卷 AI 对话会话成功: [paperId={}, sessionId={}, owner={}]", paperId, sessionId, owner);
    }

    /**
     * 拉取会话完整展示消息记录（自动将多轮中间工具调用合并进对应助手回复的 toolSteps 中）
     *
     * @param paperId   试卷 ID
     * @param sessionId 会话 ID
     * @return 消息视图列表
     */
    @Transactional(readOnly = true)
    public List<PaperChatMessageVO> listMessages(Long paperId, Long sessionId) {
        String owner = requireCurrentUsername();
        findOwnedSessionOrThrow(paperId, sessionId, owner);
        List<PaperChatMessage> rawMessages = messageRepository.findBySessionIdOrderBySeqNoAsc(sessionId);
        if (rawMessages.isEmpty()) {
            return List.of();
        }
        Map<Long, PaperChatAttachment> attachmentMap = loadAttachmentsForMessages(rawMessages, owner);
        return aggregateMessagesForDisplay(rawMessages, attachmentMap);
    }

    /**
     * 上传参考文件并同步转发至 DeepSeek Files API 完成解析
     *
     * @param paperId 试卷 ID
     * @param file    上传的参考文件
     * @param purpose 可选解析用途（text_recognition / rich_layout_recognition）
     * @return 附件元数据视图
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperChatAttachmentVO uploadAttachment(Long paperId, MultipartFile file, String purpose) {
        ensurePaperExists(paperId);
        String owner = requireCurrentUsername();
        if (file == null || file.isEmpty()) {
            throw new InvalidOperationException("上传的参考文件不能为空");
        }

        String apiKey = requireUserApiKey(owner);
        String originalFilename = StringUtils.hasText(file.getOriginalFilename())
                ? file.getOriginalFilename().trim()
                : "reference.bin";
        String contentType = StringUtils.hasText(file.getContentType())
                ? file.getContentType().trim()
                : "application/octet-stream";

        byte[] fileBytes;
        try {
            fileBytes = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException("读取上传文件内容失败", ex);
        }

        DeepSeekFileClient.UploadedFileResult uploaded = deepSeekFileClient.uploadAndParse(
                fileBytes,
                originalFilename,
                contentType,
                purpose,
                apiKey,
                deepSeekProperties.getBaseUrl()
        );

        PaperChatAttachment entity = new PaperChatAttachment();
        entity.setPaperId(paperId);
        entity.setOwnerUsername(owner);
        entity.setOriginalFilename(originalFilename);
        entity.setContentType(contentType);
        entity.setFileSize(file.getSize());
        entity.setParsePurpose(uploaded.purpose());
        entity.setDeepseekFileId(uploaded.fileId());
        PaperChatAttachment saved = attachmentRepository.save(entity);

        log.info("试卷 AI 对话参考文件上传解析成功: [paperId={}, attachmentId={}, owner={}, fileId={}]",
                paperId, saved.getId(), owner, saved.getDeepseekFileId());
        return toAttachmentVo(saved);
    }

    /**
     * 更新指定消息中某个变更提案的状态（APPLIED / DISMISSED / PENDING）
     *
     * @param paperId    试卷 ID
     * @param sessionId  会话 ID
     * @param messageId  消息 ID
     * @param proposalId 提案 ID
     * @param dto        状态更新参数
     * @return 更新后的提案视图
     */
    @Transactional(rollbackFor = Exception.class)
    public PaperChatProposalVO updateProposalStatus(Long paperId,
                                                    Long sessionId,
                                                    Long messageId,
                                                    String proposalId,
                                                    UpdateProposalStatusDTO dto) {
        String owner = requireCurrentUsername();
        findOwnedSessionOrThrow(paperId, sessionId, owner);

        PaperChatMessage message = messageRepository.findByIdAndSessionId(messageId, sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("对话消息不存在或无权访问"));
        List<PaperChatProposalVO> proposals = readProposals(message.getProposalsJson());
        PaperChatProposalVO target = null;
        for (PaperChatProposalVO item : proposals) {
            if (Objects.equals(item.getProposalId(), proposalId)) {
                target = item;
                break;
            }
        }
        if (target == null) {
            throw new ResourceNotFoundException("未找到指定的变更提案: " + proposalId);
        }

        target.setStatus(dto.getStatus());
        if (dto.getAppliedQuestionId() != null) {
            target.setAppliedQuestionId(dto.getAppliedQuestionId());
        }
        if (dto.getAppliedPaperItemId() != null) {
            target.setAppliedPaperItemId(dto.getAppliedPaperItemId());
        }

        message.setProposalsJson(writeJson(proposals, "[]"));
        messageRepository.save(message);
        log.info("更新 AI 提案状态成功: [paperId={}, sessionId={}, messageId={}, proposalId={}, status={}]",
                paperId, sessionId, messageId, proposalId, dto.getStatus());
        return target;
    }

    /**
     * 读取已校验归属权的会话（供编排器同步预检阶段使用）
     *
     * @param paperId       试卷 ID
     * @param sessionId     会话 ID
     * @param ownerUsername 当前用户名
     * @return 会话实体
     */
    @Transactional(readOnly = true)
    public PaperChatSession getOwnedSession(Long paperId, Long sessionId, String ownerUsername) {
        return findOwnedSessionOrThrow(paperId, sessionId, ownerUsername);
    }

    /**
     * 在短事务内落库用户消息与最终助手占位消息，并返回完整历史上下文与附件映射
     *
     * @param paperId       试卷 ID
     * @param sessionId     会话 ID
     * @param ownerUsername 当前用户名
     * @param dto           用户发送参数
     * @param delta         本轮增量变更结果
     * @return 准备完成的单轮上下文快照
     */
    @Transactional(rollbackFor = Exception.class)
    public PreparedTurnContext prepareUserTurn(Long paperId,
                                               Long sessionId,
                                               String ownerUsername,
                                               PaperChatSendDTO dto,
                                               PaperContextSnapshotBuilder.IncrementalDelta delta) {
        PaperChatSession session = findOwnedSessionOrThrow(paperId, sessionId, ownerUsername);
        List<PaperChatAttachment> currentAttachments = validateAndLoadAttachments(
                dto.getAttachmentIds(), paperId, ownerUsername);

        if (dto.getThinkingEnabled() != null) {
            session.setThinkingEnabled(dto.getThinkingEnabled());
        }
        if (dto.getWebSearchEnabled() != null) {
            session.setWebSearchEnabled(dto.getWebSearchEnabled());
        }
        if (delta != null && delta.latestHashes() != null) {
            session.setSyncedItemHashesJson(writeJson(delta.latestHashes(), "{}"));
        }
        sessionRepository.save(session);

        List<PaperChatMessage> historyMessages = messageRepository.findBySessionIdOrderBySeqNoAsc(sessionId);
        int lastSeqNo = historyMessages.isEmpty() ? 0 : historyMessages.getLast().getSeqNo();
        int userSeqNo = lastSeqNo + 1;

        PaperChatMessage userMsg = new PaperChatMessage();
        userMsg.setSessionId(sessionId);
        userMsg.setSeqNo(userSeqNo);
        userMsg.setRole("user");
        userMsg.setContent(dto.getContent().trim());
        if (!currentAttachments.isEmpty()) {
            List<Long> attachIds = currentAttachments.stream().map(PaperChatAttachment::getId).toList();
            userMsg.setAttachmentIdsJson(writeJson(attachIds, null));
        }
        if (dto.getFocusContext() != null) {
            userMsg.setFocusContextJson(writeJson(dto.getFocusContext(), null));
        }
        if (delta != null && StringUtils.hasText(delta.deltaText())) {
            userMsg.setContextDeltaText(delta.deltaText());
        }
        PaperChatMessage savedUserMsg = messageRepository.save(userMsg);

        PaperChatMessage assistantPlaceholder = new PaperChatMessage();
        assistantPlaceholder.setSessionId(sessionId);
        assistantPlaceholder.setSeqNo(userSeqNo + ASSISTANT_PLACEHOLDER_SEQ_OFFSET);
        assistantPlaceholder.setRole("assistant");
        assistantPlaceholder.setContent("");
        PaperChatMessage savedAssistantMsg = messageRepository.save(assistantPlaceholder);

        Map<Long, PaperChatAttachment> allAttachments = new LinkedHashMap<>(
                loadAttachmentsForMessages(historyMessages, ownerUsername));
        for (PaperChatAttachment attach : currentAttachments) {
            allAttachments.put(attach.getId(), attach);
        }

        return new PreparedTurnContext(
                session,
                historyMessages,
                savedUserMsg,
                savedAssistantMsg.getId(),
                userSeqNo + 1,
                allAttachments,
                currentAttachments
        );
    }

    /**
     * 在短事务内持久化一轮工具调用循环的中间 {@code assistant(tool_calls)} 消息与紧随其后的 {@code tool} 消息
     *
     * @param sessionId           会话 ID
     * @param startSeqNo          起始序号
     * @param assistantContent    该轮模型附带正文（可能为空）
     * @param reasoningContent    该轮思考过程原文（多轮回传必需）
     * @param toolCalls           该轮模型请求的工具调用列表
     * @param serverBlocksWrapper 服务端工具块与引用包装对象（可为空）
     * @param toolOutputs         工具执行输出列表
     * @return 下一条可用消息序号
     */
    @Transactional(rollbackFor = Exception.class)
    public int appendToolRoundMessages(Long sessionId,
                                       int startSeqNo,
                                       String assistantContent,
                                       String reasoningContent,
                                       List<Map<String, Object>> toolCalls,
                                       Map<String, Object> serverBlocksWrapper,
                                       List<ToolOutputRecord> toolOutputs) {
        int seq = startSeqNo;
        PaperChatMessage assistantToolMsg = new PaperChatMessage();
        assistantToolMsg.setSessionId(sessionId);
        assistantToolMsg.setSeqNo(seq++);
        assistantToolMsg.setRole("assistant");
        assistantToolMsg.setContent(assistantContent != null ? assistantContent : "");
        if (StringUtils.hasText(reasoningContent)) {
            assistantToolMsg.setReasoningContent(reasoningContent);
        }
        if (!CollectionUtils.isEmpty(toolCalls)) {
            assistantToolMsg.setToolCallsJson(writeJson(toolCalls, null));
        }
        if (!CollectionUtils.isEmpty(serverBlocksWrapper)) {
            assistantToolMsg.setServerToolBlocksJson(writeJson(serverBlocksWrapper, null));
        }
        messageRepository.save(assistantToolMsg);

        for (ToolOutputRecord output : toolOutputs) {
            PaperChatMessage toolMsg = new PaperChatMessage();
            toolMsg.setSessionId(sessionId);
            toolMsg.setSeqNo(seq++);
            toolMsg.setRole("tool");
            toolMsg.setToolCallId(output.toolCallId());
            toolMsg.setToolName(output.toolName());
            toolMsg.setContent(output.content());
            messageRepository.save(toolMsg);
        }
        return seq;
    }

    /**
     * 在短事务内回写最终助手回复（含聚合思考、引用、提案卡片与 Token 统计）并归位其连续序号
     *
     * @param sessionId           会话 ID
     * @param assistantMessageId  预创建的最终助手消息 ID
     * @param finalSeqNo          最终连续序号
     * @param content             回复正文
     * @param reasoningContent    最终轮思考内容
     * @param serverBlocksWrapper 服务端工具块与引用包装对象
     * @param proposals           本轮产生的全部提案卡片
     * @param usage               本轮聚合 Token 用量
     */
    @Transactional(rollbackFor = Exception.class)
    public void finalizeAssistantMessage(Long sessionId,
                                         Long assistantMessageId,
                                         int finalSeqNo,
                                         String content,
                                         String reasoningContent,
                                         Map<String, Object> serverBlocksWrapper,
                                         List<PaperChatProposalVO> proposals,
                                         PaperChatUsageVO usage) {
        PaperChatMessage msg = messageRepository.findByIdAndSessionId(assistantMessageId, sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("待更新的助手消息不存在"));
        msg.setSeqNo(finalSeqNo);
        msg.setContent(content != null ? content : "");
        if (StringUtils.hasText(reasoningContent)) {
            msg.setReasoningContent(reasoningContent);
        }
        if (!CollectionUtils.isEmpty(serverBlocksWrapper)) {
            msg.setServerToolBlocksJson(writeJson(serverBlocksWrapper, null));
        }
        if (!CollectionUtils.isEmpty(proposals)) {
            msg.setProposalsJson(writeJson(proposals, null));
        }
        if (usage != null) {
            msg.setUsageJson(writeJson(usage, null));
        }
        messageRepository.save(msg);
    }

    /**
     * 在短事务内更新会话自动生成的标题
     *
     * @param sessionId 会话 ID
     * @param title     新标题
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateSessionTitle(Long sessionId, String title) {
        if (!StringUtils.hasText(title)) {
            return;
        }
        sessionRepository.findById(sessionId).ifPresent(session -> {
            session.setTitle(truncateTitle(title.trim()));
            sessionRepository.save(session);
        });
    }

    /**
     * 解析会话已同步的题目哈希表 JSON
     */
    public Map<String, String> parseSyncedHashes(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyMap();
        }
        try {
            Map<String, String> parsed = objectMapper.readValue(json, new TypeReference<Map<String, String>>() {
            });
            return parsed != null ? parsed : Collections.emptyMap();
        } catch (JacksonException ex) {
            log.warn("解析会话 syncedItemHashesJson 失败，将按空映射重建增量: [error={}]", ex.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * 获取当前登录用户名，未登录时抛出非法状态异常
     */
    public String requireCurrentUsername() {
        return authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new InvalidOperationException("请先登录后再使用 AI 命题助手"));
    }

    /**
     * 读取指定用户的 DeepSeek API Key，未配置时抛出清晰业务提示（400）
     */
    public String requireUserApiKey(String username) {
        return userAiCredentialService.getApiKey(username)
                .filter(StringUtils::hasText)
                .orElseThrow(() -> new InvalidOperationException(
                        "您尚未配置 DeepSeek API Key，请前往「个人中心 → API 密钥设置」配置后再试。"));
    }

    private void ensurePaperExists(Long paperId) {
        if (paperId == null || !paperRepository.existsById(paperId)) {
            throw new ResourceNotFoundException("试卷不存在或已被删除");
        }
    }

    private PaperChatSession findOwnedSessionOrThrow(Long paperId, Long sessionId, String ownerUsername) {
        return sessionRepository.findByIdAndPaperIdAndOwnerUsername(sessionId, paperId, ownerUsername)
                .orElseThrow(() -> new ResourceNotFoundException("对话会话不存在或无权访问"));
    }

    private List<PaperChatAttachment> validateAndLoadAttachments(List<Long> attachmentIds,
                                                                 Long paperId,
                                                                 String ownerUsername) {
        if (CollectionUtils.isEmpty(attachmentIds)) {
            return List.of();
        }
        Set<Long> uniqueIds = new LinkedHashSet<>();
        for (Long id : attachmentIds) {
            if (id != null) {
                uniqueIds.add(id);
            }
        }
        if (uniqueIds.isEmpty()) {
            return List.of();
        }
        List<PaperChatAttachment> found = attachmentRepository.findByIdInAndPaperIdAndOwnerUsername(
                uniqueIds, paperId, ownerUsername);
        if (found.size() != uniqueIds.size()) {
            throw new InvalidOperationException("包含不存在或无权引用的参考文件附件");
        }
        Map<Long, PaperChatAttachment> byId = found.stream()
                .collect(Collectors.toMap(PaperChatAttachment::getId, a -> a, (a, b) -> a));
        List<PaperChatAttachment> ordered = new ArrayList<>(uniqueIds.size());
        for (Long id : uniqueIds) {
            ordered.add(byId.get(id));
        }
        return ordered;
    }

    private Map<Long, PaperChatAttachment> loadAttachmentsForMessages(List<PaperChatMessage> messages,
                                                                      String ownerUsername) {
        Set<Long> allIds = new LinkedHashSet<>();
        for (PaperChatMessage msg : messages) {
            allIds.addAll(readAttachmentIds(msg.getAttachmentIdsJson()));
        }
        if (allIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return attachmentRepository.findByIdInAndOwnerUsername(allIds, ownerUsername).stream()
                .collect(Collectors.toMap(PaperChatAttachment::getId, a -> a, (a, b) -> a));
    }

    /**
     * 将数据库原始消息序列聚合为面向前端渲染的对话气泡序列：
     * 保留 user 消息，将连续的工具循环中间 assistant(tool_calls)/tool 消息折叠为最终 assistant 消息的 toolSteps、citations 与完整思考过程。
     */
    private List<PaperChatMessageVO> aggregateMessagesForDisplay(List<PaperChatMessage> rawMessages,
                                                                 Map<Long, PaperChatAttachment> attachmentMap) {
        List<PaperChatMessageVO> result = new ArrayList<>();
        List<PaperChatToolStepVO> pendingSteps = new ArrayList<>();
        List<String> pendingReasonings = new ArrayList<>();
        Map<String, PaperChatCitationVO> pendingCitations = new LinkedHashMap<>();

        for (PaperChatMessage msg : rawMessages) {
            if ("user".equals(msg.getRole())) {
                pendingSteps.clear();
                pendingReasonings.clear();
                pendingCitations.clear();
                result.add(toUserMessageVo(msg, attachmentMap));
                continue;
            }
            if ("tool".equals(msg.getRole())) {
                markToolStepCompleted(pendingSteps, msg.getToolCallId(), msg.getToolName());
                continue;
            }
            if ("assistant".equals(msg.getRole())) {
                if (hasCustomToolCalls(msg.getToolCallsJson())) {
                    if (StringUtils.hasText(msg.getReasoningContent())) {
                        pendingReasonings.add(msg.getReasoningContent().trim());
                    }
                    appendToolStepsFromJson(pendingSteps, msg.getToolCallsJson());
                    collectCitationsFromServerJson(pendingCitations, msg.getServerToolBlocksJson());
                    continue;
                }
                PaperChatMessageVO vo = toAssistantMessageVo(msg, pendingSteps, pendingReasonings, pendingCitations);
                result.add(vo);
                pendingSteps.clear();
                pendingReasonings.clear();
                pendingCitations.clear();
            }
        }
        return result;
    }

    private PaperChatMessageVO toUserMessageVo(PaperChatMessage msg, Map<Long, PaperChatAttachment> attachmentMap) {
        PaperChatMessageVO vo = initBaseMessageVo(msg);
        List<Long> attachIds = readAttachmentIds(msg.getAttachmentIdsJson());
        if (!attachIds.isEmpty()) {
            List<PaperChatAttachmentVO> attachments = new ArrayList<>();
            for (Long id : attachIds) {
                PaperChatAttachment entity = attachmentMap.get(id);
                if (entity != null) {
                    attachments.add(toAttachmentVo(entity));
                }
            }
            vo.setAttachments(attachments);
        }
        vo.setFocusContext(readFocusContext(msg.getFocusContextJson()));
        return vo;
    }

    private PaperChatMessageVO toAssistantMessageVo(PaperChatMessage msg,
                                                    List<PaperChatToolStepVO> pendingSteps,
                                                    List<String> pendingReasonings,
                                                    Map<String, PaperChatCitationVO> pendingCitations) {
        PaperChatMessageVO vo = initBaseMessageVo(msg);
        List<String> mergedReasonings = new ArrayList<>(pendingReasonings);
        if (StringUtils.hasText(msg.getReasoningContent())) {
            mergedReasonings.add(msg.getReasoningContent().trim());
        }
        if (!mergedReasonings.isEmpty()) {
            vo.setReasoningContent(String.join("\n\n", mergedReasonings));
        }
        if (!pendingSteps.isEmpty()) {
            vo.setToolSteps(new ArrayList<>(pendingSteps));
        }

        Map<String, PaperChatCitationVO> mergedCitations = new LinkedHashMap<>(pendingCitations);
        collectCitationsFromServerJson(mergedCitations, msg.getServerToolBlocksJson());
        if (!mergedCitations.isEmpty()) {
            vo.setCitations(new ArrayList<>(mergedCitations.values()));
        }

        List<PaperChatProposalVO> proposals = readProposals(msg.getProposalsJson());
        if (!proposals.isEmpty()) {
            vo.setProposals(proposals);
        }
        vo.setUsage(readUsage(msg.getUsageJson()));
        return vo;
    }

    private PaperChatMessageVO initBaseMessageVo(PaperChatMessage msg) {
        PaperChatMessageVO vo = new PaperChatMessageVO();
        vo.setId(msg.getId());
        vo.setCreateUser(msg.getCreateUser());
        vo.setCreateTime(msg.getCreateTime());
        vo.setUpdateUser(msg.getUpdateUser());
        vo.setUpdateTime(msg.getUpdateTime());
        vo.setSessionId(msg.getSessionId());
        vo.setSeqNo(msg.getSeqNo());
        vo.setRole(msg.getRole());
        vo.setContent(msg.getContent());
        vo.setToolCallId(msg.getToolCallId());
        vo.setToolName(msg.getToolName());
        return vo;
    }

    private PaperChatSessionVO toSessionVo(PaperChatSession session, Long messageCount) {
        PaperChatSessionVO vo = new PaperChatSessionVO();
        vo.setId(session.getId());
        vo.setCreateUser(session.getCreateUser());
        vo.setCreateTime(session.getCreateTime());
        vo.setUpdateUser(session.getUpdateUser());
        vo.setUpdateTime(session.getUpdateTime());
        vo.setPaperId(session.getPaperId());
        vo.setOwnerUsername(session.getOwnerUsername());
        vo.setTitle(session.getTitle());
        vo.setModel(session.getModel());
        vo.setThinkingEnabled(session.getThinkingEnabled());
        vo.setWebSearchEnabled(session.getWebSearchEnabled());
        vo.setMessageCount(messageCount);
        return vo;
    }

    private PaperChatAttachmentVO toAttachmentVo(PaperChatAttachment entity) {
        return PaperChatAttachmentVO.builder()
                .id(entity.getId())
                .paperId(entity.getPaperId())
                .originalFilename(entity.getOriginalFilename())
                .contentType(entity.getContentType())
                .fileSize(entity.getFileSize())
                .parsePurpose(entity.getParsePurpose())
                .deepseekFileId(entity.getDeepseekFileId())
                .createTime(entity.getCreateTime())
                .build();
    }

    private boolean hasCustomToolCalls(String toolCallsJson) {
        if (!StringUtils.hasText(toolCallsJson)) {
            return false;
        }
        try {
            JsonNode node = objectMapper.readTree(toolCallsJson);
            return node.isArray() && !node.isEmpty();
        } catch (JacksonException ex) {
            return false;
        }
    }

    private void appendToolStepsFromJson(List<PaperChatToolStepVO> steps, String toolCallsJson) {
        try {
            JsonNode arr = objectMapper.readTree(toolCallsJson);
            if (!arr.isArray()) {
                return;
            }
            for (JsonNode tc : arr) {
                String callId = tc.path("id").asString("");
                String name = tc.path("function").path("name").asString("");
                steps.add(PaperChatToolStepVO.builder()
                        .callId(callId)
                        .tool(name)
                        .label(toolRegistry.resolveToolLabel(name))
                        .status("completed")
                        .build());
            }
        } catch (JacksonException ex) {
            log.debug("解析历史 toolCallsJson 忽略异常: {}", ex.getMessage());
        }
    }

    private void markToolStepCompleted(List<PaperChatToolStepVO> steps, String toolCallId, String toolName) {
        for (PaperChatToolStepVO step : steps) {
            if (StringUtils.hasText(toolCallId) && toolCallId.equals(step.getCallId())) {
                step.setStatus("completed");
                return;
            }
        }
        if (StringUtils.hasText(toolName)) {
            steps.add(PaperChatToolStepVO.builder()
                    .callId(toolCallId)
                    .tool(toolName)
                    .label(toolRegistry.resolveToolLabel(toolName))
                    .status("completed")
                    .build());
        }
    }

    private void collectCitationsFromServerJson(Map<String, PaperChatCitationVO> target, String serverJson) {
        if (!StringUtils.hasText(serverJson)) {
            return;
        }
        try {
            JsonNode root = objectMapper.readTree(serverJson);
            JsonNode citationsNode = root.get("citations");
            if (citationsNode != null && citationsNode.isArray()) {
                for (JsonNode node : citationsNode) {
                    PaperChatCitationVO vo = objectMapper.treeToValue(node, PaperChatCitationVO.class);
                    if (vo != null && StringUtils.hasText(vo.getUrl())) {
                        target.putIfAbsent(vo.getUrl(), vo);
                    }
                }
            }
        } catch (JacksonException ex) {
            log.debug("解析历史 serverToolBlocksJson 引用来源忽略异常: {}", ex.getMessage());
        }
    }

    private List<Long> readAttachmentIds(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            List<Long> ids = objectMapper.readValue(json, new TypeReference<List<Long>>() {
            });
            return ids != null ? ids : List.of();
        } catch (JacksonException ex) {
            return List.of();
        }
    }

    private List<PaperChatProposalVO> readProposals(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<PaperChatProposalVO> list = objectMapper.readValue(
                    json, new TypeReference<List<PaperChatProposalVO>>() {
                    });
            return list != null ? new ArrayList<>(list) : new ArrayList<>();
        } catch (JacksonException ex) {
            log.warn("反序列化 proposalsJson 失败: {}", ex.getMessage());
            return new ArrayList<>();
        }
    }

    private PaperChatFocusContextDTO readFocusContext(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PaperChatFocusContextDTO.class);
        } catch (JacksonException ex) {
            return null;
        }
    }

    private PaperChatUsageVO readUsage(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, PaperChatUsageVO.class);
        } catch (JacksonException ex) {
            return null;
        }
    }

    private String writeJson(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JacksonException ex) {
            throw new BusinessException("序列化对话数据 JSON 失败", ex);
        }
    }

    private String resolveDefaultModel() {
        return StringUtils.hasText(deepSeekProperties.getModel())
                ? deepSeekProperties.getModel().trim()
                : DeepSeekChatClient.DEFAULT_MODEL;
    }

    private String truncateTitle(String raw) {
        return raw.length() <= MAX_TITLE_LENGTH ? raw : raw.substring(0, MAX_TITLE_LENGTH);
    }

    /**
     * 单轮工具输出持久化载体
     */
    public record ToolOutputRecord(
            String toolCallId,
            String toolName,
            String content
    ) {
    }

    /**
     * 预备完成的单轮对话上下文
     */
    public record PreparedTurnContext(
            PaperChatSession session,
            List<PaperChatMessage> historyMessages,
            PaperChatMessage currentUserMessage,
            Long assistantMessageId,
            int nextSeqNo,
            Map<Long, PaperChatAttachment> attachmentMap,
            List<PaperChatAttachment> currentAttachments
    ) {
    }
}
