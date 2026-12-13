package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.dto.chat.CreatePaperChatSessionDTO;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatSendDTO;
import com.xiaozhanke.questforge.model.dto.chat.UpdateProposalStatusDTO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatAttachmentVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatMessageVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatProposalVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatSessionVO;
import com.xiaozhanke.questforge.service.PaperChatService;
import com.xiaozhanke.questforge.service.chat.PaperChatOrchestrator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * 组卷 AI 命题助手 REST 与 SSE 流式对话接口
 *
 * @author xiaozhanke
 */
@Tag(name = "组卷 AI 命题助手")
@RestController
@RequestMapping("/api/papers/{paperId}/chat")
@RequiredArgsConstructor
public class PaperChatController {

    private final PaperChatService paperChatService;
    private final PaperChatOrchestrator paperChatOrchestrator;

    /**
     * 查询当前用户在指定试卷下的会话列表（按更新时间倒序）
     */
    @Operation(summary = "查询试卷对话会话列表")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @GetMapping("/sessions")
    public List<PaperChatSessionVO> listSessions(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId) {
        return paperChatService.listSessions(paperId);
    }

    /**
     * 创建新会话并冻结当前整卷基线快照
     */
    @Operation(summary = "创建试卷对话会话", description = "创建新会话并冻结当前整卷基线快照以保障 KV Cache 命中")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping("/sessions")
    public ResponseEntity<PaperChatSessionVO> createSession(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId,
            @Valid @RequestBody(required = false) CreatePaperChatSessionDTO dto) {
        PaperChatSessionVO created = paperChatService.createSession(paperId, dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{sessionId}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 软删除指定对话会话
     */
    @Operation(summary = "删除试卷对话会话")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId,
            @Parameter(description = "会话 ID", required = true) @PathVariable Long sessionId) {
        paperChatService.deleteSession(paperId, sessionId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 拉取会话完整消息记录（含思考过程、工具步骤、引用来源、附件与提案卡片状态）
     */
    @Operation(summary = "获取会话消息记录")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @GetMapping("/sessions/{sessionId}/messages")
    public List<PaperChatMessageVO> listMessages(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId,
            @Parameter(description = "会话 ID", required = true) @PathVariable Long sessionId) {
        return paperChatService.listMessages(paperId, sessionId);
    }

    /**
     * 上传参考文件并同步调用 DeepSeek Files API 完成解析
     */
    @Operation(summary = "上传对话参考文件", description = "经格式与大小校验后转发至 DeepSeek Files API 同步解析并返回 fileId")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PaperChatAttachmentVO uploadAttachment(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId,
            @Parameter(description = "参考文件（PDF/DOCX/PPTX/XLSX/TXT/MD/图片）", required = true)
            @RequestParam("file") MultipartFile file,
            @Parameter(description = "可选解析用途（rich_layout_recognition / text_recognition）")
            @RequestParam(value = "parsePurpose", required = false) String parsePurpose,
            @Parameter(description = "解析用途别名参数（兼容 purpose）")
            @RequestParam(value = "purpose", required = false) String purpose) {
        String resolvedPurpose = parsePurpose != null && !parsePurpose.isBlank() ? parsePurpose : purpose;
        return paperChatService.uploadAttachment(paperId, file, resolvedPurpose);
    }

    /**
     * 发送消息并建立 SSE 流式响应（支持深度思考、联网检索、工具循环与变更提案实时推送）
     */
    @Operation(summary = "流式发送对话消息 (SSE)")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping(
            value = "/sessions/{sessionId}/messages:stream",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter streamMessage(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId,
            @Parameter(description = "会话 ID", required = true) @PathVariable Long sessionId,
            @Valid @RequestBody PaperChatSendDTO dto,
            HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        return paperChatOrchestrator.streamMessage(paperId, sessionId, dto);
    }

    /**
     * 更新变更提案卡片状态（APPLIED / DISMISSED）并记录写时复制生成的新题 ID
     */
    @Operation(summary = "更新 AI 变更提案状态")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.PAPER_GENERATE + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PatchMapping("/sessions/{sessionId}/messages/{messageId}/proposals/{proposalId}")
    public PaperChatProposalVO updateProposalStatus(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long paperId,
            @Parameter(description = "会话 ID", required = true) @PathVariable Long sessionId,
            @Parameter(description = "消息 ID", required = true) @PathVariable Long messageId,
            @Parameter(description = "提案 ID", required = true) @PathVariable String proposalId,
            @Valid @RequestBody UpdateProposalStatusDTO dto) {
        return paperChatService.updateProposalStatus(paperId, sessionId, messageId, proposalId, dto);
    }

}
