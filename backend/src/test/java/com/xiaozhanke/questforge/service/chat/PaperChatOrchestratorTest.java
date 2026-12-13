package com.xiaozhanke.questforge.service.chat;

import com.xiaozhanke.questforge.config.properties.DeepSeekProperties;
import com.xiaozhanke.questforge.exception.LlmClientException;
import com.xiaozhanke.questforge.model.dto.chat.PaperChatSendDTO;
import com.xiaozhanke.questforge.model.entity.PaperChatMessage;
import com.xiaozhanke.questforge.model.entity.PaperChatSession;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatCitationVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatProposalVO;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatUsageVO;
import com.xiaozhanke.questforge.service.PaperChatService;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamListener;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamRequest;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamResult;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.StreamCancellation;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ToolCall;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PaperChatOrchestrator} 多轮 Tool Loop、reasoning_content 回传与提案生成单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class PaperChatOrchestratorTest {

    @Mock
    private PaperChatService paperChatService;
    @Mock
    private PaperContextSnapshotBuilder snapshotBuilder;
    @Mock
    private PaperChatToolRegistry toolRegistry;
    @Mock
    private DeepSeekChatClient deepSeekChatClient;

    private PaperChatPromptBuilder promptBuilder;
    private DeepSeekProperties deepSeekProperties;
    private ObjectMapper objectMapper;
    private PaperChatOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        promptBuilder = new PaperChatPromptBuilder();
        deepSeekProperties = new DeepSeekProperties();
        objectMapper = JsonMapper.builder().build();
        // 注入同步执行器以便在单测内确定性验证完整编排流程
        orchestrator = new PaperChatOrchestrator(
                paperChatService,
                snapshotBuilder,
                promptBuilder,
                toolRegistry,
                deepSeekChatClient,
                deepSeekProperties,
                objectMapper,
                Runnable::run
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void 多轮工具循环严格回传reasoningContent与toolCalls并持久化提案与标题() {
        PaperChatSession session = createSession();
        PaperChatMessage userMsg = new PaperChatMessage();
        userMsg.setId(201L);
        userMsg.setSessionId(1001L);
        userMsg.setSeqNo(1);
        userMsg.setRole("user");
        userMsg.setContent("请精修第 1 题提升区分度");
        userMsg.setContextDeltaText("[试卷增量变更]\n- item:11 已更新");

        PaperCompositionVO composition = new PaperCompositionVO();
        composition.setPaperId(10L);
        PaperContextSnapshotBuilder.IncrementalDelta delta =
                new PaperContextSnapshotBuilder.IncrementalDelta(
                        "[试卷增量变更]\n- item:11 已更新", Map.of("item:11", "h2"), composition, null, true);

        when(paperChatService.requireCurrentUsername()).thenReturn("teacher_a");
        when(paperChatService.getOwnedSession(10L, 1001L, "teacher_a")).thenReturn(session);
        when(paperChatService.requireUserApiKey("teacher_a")).thenReturn("sk-test-key");
        when(paperChatService.parseSyncedHashes(anyString())).thenReturn(Map.of("item:11", "h1"));
        when(snapshotBuilder.buildIncrementalDelta(eq(10L), any())).thenReturn(delta);
        when(paperChatService.prepareUserTurn(eq(10L), eq(1001L), eq("teacher_a"), any(), eq(delta)))
                .thenReturn(new PaperChatService.PreparedTurnContext(
                        session, List.of(), userMsg, 202L, 2, Map.of(), List.of()
                ));
        when(toolRegistry.buildToolDefinitions(true)).thenReturn(List.of(Map.of("type", "function")));
        when(toolRegistry.resolveToolLabel("propose_update_question")).thenReturn("正在生成试题精修提案...");

        PaperChatToolRegistry.GeneratedProposal generated = new PaperChatToolRegistry.GeneratedProposal(
                "p_001", "UPDATE_QUESTION", "PENDING", "优化干扰项", "abcd1234efgh5678",
                Map.of("targetPaperItemId", "11", "stem", "新题干")
        );
        when(toolRegistry.execute(eq(10L), eq(composition), eq("propose_update_question"), anyString()))
                .thenReturn(PaperChatToolRegistry.ToolExecutionResult.proposal("{\"ok\":true}", generated));
        when(paperChatService.appendToolRoundMessages(
                eq(1001L), eq(2), any(), any(), anyList(), any(), anyList()))
                .thenReturn(4);

        List<List<Map<String, Object>>> capturedMessagesPerRound = new ArrayList<>();
        int[] callCount = {0};
        when(deepSeekChatClient.streamChat(any(ChatStreamRequest.class), any(ChatStreamListener.class),
                any(StreamCancellation.class))).thenAnswer(inv -> {
            ChatStreamRequest req = inv.getArgument(0);
            ChatStreamListener listener = inv.getArgument(1);
            // 拷贝当轮 messages 快照用于断言
            capturedMessagesPerRound.add(new ArrayList<>(req.getMessages()));
            callCount[0]++;
            if (callCount[0] == 1) {
                listener.onThinkingDelta("先分析第1题干扰项设置...");
                listener.onTitle("物理卷第1题干扰项精修");
                return new ChatStreamResult(
                        "",
                        "先分析第1题干扰项设置...",
                        List.of(new ToolCall("call_update_1", "function",
                                "propose_update_question", "{\"targetPaperItemId\":\"11\"}")),
                        List.of(Map.of("type", "deepseek_web_search", "query", "上海物理命题规范")),
                        List.of(),
                        List.of(PaperChatCitationVO.builder().title("参考规范").url("https://example.edu/1").build()),
                        "物理卷第1题干扰项精修",
                        "tool_calls",
                        PaperChatUsageVO.builder().promptTokens(5000).cacheHitTokens(4200).completionTokens(120).build(),
                        false
                );
            }
            listener.onThinkingDelta("提案已生成，总结修改理由。");
            listener.onContentDelta("已为您生成第 1 题的精修提案卡片，强化了选项区分度。");
            return new ChatStreamResult(
                    "已为您生成第 1 题的精修提案卡片，强化了选项区分度。",
                    "提案已生成，总结修改理由。",
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    null,
                    "stop",
                    PaperChatUsageVO.builder().promptTokens(5600).cacheHitTokens(5000).completionTokens(80).build(),
                    false
            );
        });

        PaperChatSendDTO sendDto = new PaperChatSendDTO();
        sendDto.setContent("请精修第 1 题提升区分度");
        SseEmitter emitter = orchestrator.streamMessage(10L, 1001L, sendDto);
        assertThat(emitter).isNotNull();

        // 验证两轮调用的协议严格符合 KV Cache 前缀与 reasoning_content/tool_calls 回传规范
        assertThat(capturedMessagesPerRound).hasSize(2);
        List<Map<String, Object>> round1Messages = capturedMessagesPerRound.get(0);
        assertThat(round1Messages).hasSize(4);
        assertThat(round1Messages.get(0)).containsEntry("role", "system");
        assertThat(round1Messages.get(1)).containsEntry("role", "user");
        assertThat(String.valueOf(round1Messages.get(1).get("content"))).contains("# 冻结基线快照");
        assertThat(round1Messages.get(2)).containsEntry("role", "assistant");
        assertThat(String.valueOf(round1Messages.get(3).get("content"))).contains("[试卷增量变更]");

        List<Map<String, Object>> round2Messages = capturedMessagesPerRound.get(1);
        assertThat(round2Messages).hasSize(6);
        Map<String, Object> replayedAssistant = round2Messages.get(4);
        assertThat(replayedAssistant)
                .containsEntry("role", "assistant")
                .containsEntry("reasoning_content", "先分析第1题干扰项设置...")
                .containsKey("tool_calls")
                .containsKey("server_tool_calls");
        Map<String, Object> toolResultMsg = round2Messages.get(5);
        assertThat(toolResultMsg)
                .containsEntry("role", "tool")
                .containsEntry("tool_call_id", "call_update_1");

        // 验证标题更新与最终消息落库包含生成的提案与合并后的用量
        verify(paperChatService).updateSessionTitle(1001L, "物理卷第1题干扰项精修");
        ArgumentCaptor<List<PaperChatProposalVO>> proposalsCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<PaperChatUsageVO> usageCaptor = ArgumentCaptor.forClass(PaperChatUsageVO.class);
        verify(paperChatService).finalizeAssistantMessage(
                eq(1001L), eq(202L), eq(4),
                eq("已为您生成第 1 题的精修提案卡片，强化了选项区分度。"),
                eq("提案已生成，总结修改理由。"),
                any(),
                proposalsCaptor.capture(),
                usageCaptor.capture()
        );
        assertThat(proposalsCaptor.getValue()).hasSize(1);
        assertThat(proposalsCaptor.getValue().getFirst().getProposalId()).isEqualTo("p_001");
        assertThat(usageCaptor.getValue().getCacheHitTokens()).isEqualTo(5000);
        assertThat(usageCaptor.getValue().getCompletionTokens()).isEqualTo(200);
    }

    @Test
    void 工具循环达到4次上限后第5次不挂工具强制收尾() {
        PaperChatSession session = createSession();
        session.setTitle("已命名会话");
        PaperChatMessage userMsg = new PaperChatMessage();
        userMsg.setId(301L);
        userMsg.setSessionId(1001L);
        userMsg.setSeqNo(1);
        userMsg.setRole("user");
        userMsg.setContent("深度检索并分析");

        PaperContextSnapshotBuilder.IncrementalDelta delta =
                new PaperContextSnapshotBuilder.IncrementalDelta("", Map.of(), new PaperCompositionVO(), null, false);

        when(paperChatService.requireCurrentUsername()).thenReturn("teacher_a");
        when(paperChatService.getOwnedSession(10L, 1001L, "teacher_a")).thenReturn(session);
        when(paperChatService.requireUserApiKey("teacher_a")).thenReturn("sk-test-key");
        when(paperChatService.parseSyncedHashes(anyString())).thenReturn(Map.of());
        when(snapshotBuilder.buildIncrementalDelta(eq(10L), any())).thenReturn(delta);
        when(paperChatService.prepareUserTurn(eq(10L), eq(1001L), eq("teacher_a"), any(), eq(delta)))
                .thenReturn(new PaperChatService.PreparedTurnContext(
                        session, List.of(), userMsg, 302L, 2, Map.of(), List.of()
                ));
        when(toolRegistry.buildToolDefinitions(true)).thenReturn(List.of(Map.of("type", "function")));
        when(toolRegistry.resolveToolLabel(anyString())).thenReturn("执行工具...");
        when(toolRegistry.execute(eq(10L), any(), anyString(), anyString()))
                .thenReturn(PaperChatToolRegistry.ToolExecutionResult.readOnly("{\"ok\":true}"));
        when(paperChatService.appendToolRoundMessages(eq(1001L), anyInt(), any(), any(), anyList(), any(), anyList()))
                .thenAnswer(inv -> ((Integer) inv.getArgument(1)) + 2);

        List<Integer> toolCountPerRound = new ArrayList<>();
        when(deepSeekChatClient.streamChat(any(), any(), any())).thenAnswer(inv -> {
            ChatStreamRequest req = inv.getArgument(0);
            int toolsSize = req.getTools() != null ? req.getTools().size() : 0;
            toolCountPerRound.add(toolsSize);
            if (toolsSize > 0) {
                return new ChatStreamResult(
                        "", "思考中",
                        List.of(new ToolCall("c_" + toolCountPerRound.size(), "function",
                                "get_paper_specification", "{}")),
                        List.of(), List.of(), List.of(), null, "tool_calls", null, false
                );
            }
            return new ChatStreamResult(
                    "最终总结回复", "收尾思考",
                    List.of(), List.of(), List.of(), List.of(), null, "stop", null, false
            );
        });

        PaperChatSendDTO sendDto = new PaperChatSendDTO();
        sendDto.setContent("深度检索并分析");
        orchestrator.streamMessage(10L, 1001L, sendDto);

        // 前 4 次带 tools，第 5 次不挂 tools 强制收尾
        assertThat(toolCountPerRound).containsExactly(1, 1, 1, 1, 0);
        verify(deepSeekChatClient, times(5)).streamChat(any(), any(), any());
        verify(paperChatService).finalizeAssistantMessage(
                eq(1001L), eq(302L), eq(10), eq("最终总结回复"), eq("收尾思考"), any(), anyList(), any()
        );
    }

    @Test
    void 上游402余额不足异常被优雅捕获并安全收尾不抛出未受控异常() {
        PaperChatSession session = createSession();
        PaperChatMessage userMsg = new PaperChatMessage();
        userMsg.setId(401L);
        userMsg.setSessionId(1001L);
        userMsg.setSeqNo(1);
        userMsg.setRole("user");
        userMsg.setContent("你好");

        PaperContextSnapshotBuilder.IncrementalDelta delta =
                new PaperContextSnapshotBuilder.IncrementalDelta("", Map.of(), new PaperCompositionVO(), null, false);

        when(paperChatService.requireCurrentUsername()).thenReturn("teacher_a");
        when(paperChatService.getOwnedSession(10L, 1001L, "teacher_a")).thenReturn(session);
        when(paperChatService.requireUserApiKey("teacher_a")).thenReturn("sk-test-key");
        when(paperChatService.parseSyncedHashes(anyString())).thenReturn(Map.of());
        when(snapshotBuilder.buildIncrementalDelta(eq(10L), any())).thenReturn(delta);
        when(paperChatService.prepareUserTurn(eq(10L), eq(1001L), eq("teacher_a"), any(), eq(delta)))
                .thenReturn(new PaperChatService.PreparedTurnContext(
                        session, List.of(), userMsg, 402L, 2, Map.of(), List.of()
                ));
        when(toolRegistry.buildToolDefinitions(true)).thenReturn(List.of());
        when(deepSeekChatClient.streamChat(any(), any(), any())).thenAnswer(inv -> {
            ChatStreamListener listener = inv.getArgument(1);
            listener.onThinkingDelta("正在推演前半段...");
            listener.onContentDelta("已生成的前半段正文");
            throw new LlmClientException(402, "模型账户余额不足（402），请充值后再试。");
        });

        PaperChatSendDTO sendDto = new PaperChatSendDTO();
        sendDto.setContent("你好");
        SseEmitter emitter = orchestrator.streamMessage(10L, 1001L, sendDto);
        assertThat(emitter).isNotNull();

        verify(paperChatService).finalizeAssistantMessage(
                eq(1001L), eq(402L), eq(2),
                eq("已生成的前半段正文"),
                eq("正在推演前半段..."),
                eq(null), anyList(), eq(null)
        );
    }

    private PaperChatSession createSession() {
        PaperChatSession session = new PaperChatSession();
        session.setId(1001L);
        session.setPaperId(10L);
        session.setOwnerUsername("teacher_a");
        session.setTitle("新对话");
        session.setModel("deepseek-flash");
        session.setThinkingEnabled(true);
        session.setWebSearchEnabled(true);
        session.setBaselineSnapshotText("# 冻结基线快照");
        session.setSyncedItemHashesJson("{}");
        return session;
    }
}
