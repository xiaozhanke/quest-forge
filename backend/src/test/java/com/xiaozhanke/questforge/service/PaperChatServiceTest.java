package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.chat.CreatePaperChatSessionDTO;
import com.xiaozhanke.questforge.model.dto.chat.UpdateProposalStatusDTO;
import com.xiaozhanke.questforge.model.entity.PaperChatAttachment;
import com.xiaozhanke.questforge.model.entity.PaperChatMessage;
import com.xiaozhanke.questforge.model.entity.PaperChatSession;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatAttachmentVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatMessageVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatProposalVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatSessionVO;
import com.xiaozhanke.questforge.repository.PaperChatAttachmentRepository;
import com.xiaozhanke.questforge.repository.PaperChatMessageRepository;
import com.xiaozhanke.questforge.repository.PaperChatSessionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import com.xiaozhanke.questforge.service.chat.PaperChatToolRegistry;
import com.xiaozhanke.questforge.service.chat.PaperContextSnapshotBuilder;
import com.xiaozhanke.questforge.service.llm.DeepSeekFileClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PaperChatService} 会话管理、权限隔离、附件上传与提案状态回写单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class PaperChatServiceTest {

    @Mock
    private PaperRepository paperRepository;
    @Mock
    private PaperChatSessionRepository sessionRepository;
    @Mock
    private PaperChatMessageRepository messageRepository;
    @Mock
    private PaperChatAttachmentRepository attachmentRepository;
    @Mock
    private PaperContextSnapshotBuilder snapshotBuilder;
    @Mock
    private PaperChatToolRegistry toolRegistry;
    @Mock
    private UserAiCredentialService userAiCredentialService;
    @Mock
    private DeepSeekFileClient deepSeekFileClient;
    @Mock
    private AuthenticationHelper authenticationHelper;

    private ObjectMapper objectMapper;
    private DeepSeekProperties deepSeekProperties;
    private PaperChatService paperChatService;

    @BeforeEach
    void setUp() {
        objectMapper = JsonMapper.builder().build();
        deepSeekProperties = new DeepSeekProperties();
        paperChatService = new PaperChatService(
                paperRepository,
                sessionRepository,
                messageRepository,
                attachmentRepository,
                snapshotBuilder,
                toolRegistry,
                userAiCredentialService,
                deepSeekFileClient,
                deepSeekProperties,
                authenticationHelper,
                objectMapper
        );
    }

    @Test
    void 创建会话自动冻结整卷基线快照并默认开启深度思考与联网搜索() {
        when(paperRepository.existsById(10L)).thenReturn(true);
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("teacher_a"));
        when(snapshotBuilder.buildBaselineSnapshot(10L)).thenReturn(
                new PaperContextSnapshotBuilder.BaselineSnapshot(
                        "# 整卷基线快照", Map.of("item:1", "hash1"), null, null
                )
        );
        when(sessionRepository.save(any(PaperChatSession.class))).thenAnswer(inv -> {
            PaperChatSession s = inv.getArgument(0);
            s.setId(1001L);
            return s;
        });

        PaperChatSessionVO vo = paperChatService.createSession(10L, new CreatePaperChatSessionDTO());

        assertThat(vo.getId()).isEqualTo(1001L);
        assertThat(vo.getOwnerUsername()).isEqualTo("teacher_a");
        assertThat(vo.getTitle()).isEqualTo("新对话");
        assertThat(vo.getModel()).isEqualTo("deepseek-flash");
        assertThat(vo.getThinkingEnabled()).isTrue();
        assertThat(vo.getWebSearchEnabled()).isTrue();
    }

    @Test
    void 非会话归属教师访问或删除会话被严格隔离拒绝() {
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("teacher_b"));
        when(sessionRepository.findByIdAndPaperIdAndOwnerUsername(1001L, 10L, "teacher_b"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> paperChatService.listMessages(10L, 1001L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("无权访问");

        assertThatThrownBy(() -> paperChatService.deleteSession(10L, 1001L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void 未配置DeepSeekKey时上传附件返回清晰业务提示() {
        when(paperRepository.existsById(10L)).thenReturn(true);
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("teacher_a"));
        when(userAiCredentialService.getApiKey("teacher_a")).thenReturn(Optional.empty());

        MockMultipartFile file = new MockMultipartFile(
                "file", "ref.pdf", "application/pdf", "pdf-bytes".getBytes(StandardCharsets.UTF_8)
        );

        assertThatThrownBy(() -> paperChatService.uploadAttachment(10L, file, null))
                .isInstanceOf(InvalidOperationException.class)
                .hasMessageContaining("DeepSeek API Key");
    }

    @Test
    void 上传参考文件成功转发至DeepSeekFileClient并持久化归属记录() {
        when(paperRepository.existsById(10L)).thenReturn(true);
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("teacher_a"));
        when(userAiCredentialService.getApiKey("teacher_a")).thenReturn(Optional.of("sk-secret-key"));
        when(deepSeekFileClient.uploadAndParse(
                any(byte[].class), eq("真题素材.pdf"), eq("application/pdf"), eq(null),
                eq("sk-secret-key"), eq("https://api.deepseek.com")))
                .thenReturn(new DeepSeekFileClient.UploadedFileResult(
                        "file-api-12345", "真题素材.pdf", 128L, "rich_layout_recognition", "processed"));
        when(attachmentRepository.save(any(PaperChatAttachment.class))).thenAnswer(inv -> {
            PaperChatAttachment entity = inv.getArgument(0);
            entity.setId(501L);
            return entity;
        });

        MockMultipartFile file = new MockMultipartFile(
                "file", "真题素材.pdf", "application/pdf", "pdf-bytes".getBytes(StandardCharsets.UTF_8)
        );
        PaperChatAttachmentVO vo = paperChatService.uploadAttachment(10L, file, null);

        assertThat(vo.getId()).isEqualTo(501L);
        assertThat(vo.getDeepseekFileId()).isEqualTo("file-api-12345");
        assertThat(vo.getParsePurpose()).isEqualTo("rich_layout_recognition");
    }

    @Test
    void 查询历史消息自动折叠中间工具调用至最终助手消息并支持提案状态回写() {
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("teacher_a"));
        PaperChatSession session = new PaperChatSession();
        session.setId(1001L);
        session.setPaperId(10L);
        session.setOwnerUsername("teacher_a");
        when(sessionRepository.findByIdAndPaperIdAndOwnerUsername(1001L, 10L, "teacher_a"))
                .thenReturn(Optional.of(session));
        when(toolRegistry.resolveToolLabel("get_paper_specification")).thenReturn("正在分析当前多维细目表...");

        PaperChatMessage userMsg = new PaperChatMessage();
        userMsg.setId(1L);
        userMsg.setSessionId(1001L);
        userMsg.setSeqNo(1);
        userMsg.setRole("user");
        userMsg.setContent("检查细目表并精修第1题");

        PaperChatMessage midAssistant = new PaperChatMessage();
        midAssistant.setId(2L);
        midAssistant.setSessionId(1001L);
        midAssistant.setSeqNo(2);
        midAssistant.setRole("assistant");
        midAssistant.setReasoningContent("先看细目表");
        midAssistant.setToolCallsJson(
                "[{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"get_paper_specification\",\"arguments\":\"{}\"}}]");

        PaperChatMessage toolMsg = new PaperChatMessage();
        toolMsg.setId(3L);
        toolMsg.setSessionId(1001L);
        toolMsg.setSeqNo(3);
        toolMsg.setRole("tool");
        toolMsg.setToolCallId("call_1");
        toolMsg.setToolName("get_paper_specification");
        toolMsg.setContent("{\"scoreClosedLoop\":false}");

        PaperChatMessage finalAssistant = new PaperChatMessage();
        finalAssistant.setId(4L);
        finalAssistant.setSessionId(1001L);
        finalAssistant.setSeqNo(4);
        finalAssistant.setRole("assistant");
        finalAssistant.setReasoningContent("已完成分析");
        finalAssistant.setContent("已为你生成第1题精修方案。");
        finalAssistant.setProposalsJson(
                "[{\"proposalId\":\"p_001\",\"type\":\"UPDATE_QUESTION\",\"status\":\"PENDING\",\"summary\":\"精修第1题\",\"baseHash\":\"abc1234567890def\",\"payload\":{}}]");

        when(messageRepository.findBySessionIdOrderBySeqNoAsc(1001L))
                .thenReturn(List.of(userMsg, midAssistant, toolMsg, finalAssistant));

        List<PaperChatMessageVO> displayed = paperChatService.listMessages(10L, 1001L);

        assertThat(displayed).hasSize(2);
        PaperChatMessageVO assistantVo = displayed.get(1);
        assertThat(assistantVo.getId()).isEqualTo(4L);
        assertThat(assistantVo.getReasoningContent()).contains("先看细目表").contains("已完成分析");
        assertThat(assistantVo.getToolSteps()).hasSize(1);
        assertThat(assistantVo.getToolSteps().getFirst().getTool()).isEqualTo("get_paper_specification");
        assertThat(assistantVo.getProposals()).hasSize(1);

        // 回写提案状态为 APPLIED
        when(messageRepository.findByIdAndSessionId(4L, 1001L)).thenReturn(Optional.of(finalAssistant));
        when(messageRepository.save(any(PaperChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateProposalStatusDTO updateDto = new UpdateProposalStatusDTO();
        updateDto.setStatus("APPLIED");
        updateDto.setAppliedQuestionId(888L);
        updateDto.setAppliedPaperItemId(11L);

        PaperChatProposalVO updated = paperChatService.updateProposalStatus(10L, 1001L, 4L, "p_001", updateDto);

        assertThat(updated.getStatus()).isEqualTo("APPLIED");
        assertThat(updated.getAppliedQuestionId()).isEqualTo(888L);
        assertThat(updated.getAppliedPaperItemId()).isEqualTo(11L);
        verify(messageRepository).save(finalAssistant);
    }
}
