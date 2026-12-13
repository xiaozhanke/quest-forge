package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.exception.LlmClientException;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperItem;
import com.xiaozhanke.questforge.model.entity.PaperSection;
import com.xiaozhanke.questforge.model.entity.Question;
import com.xiaozhanke.questforge.model.entity.UserAiCredential;
import com.xiaozhanke.questforge.model.vo.chat.PaperChatUsageVO;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import com.xiaozhanke.questforge.repository.QuestionRepository;
import com.xiaozhanke.questforge.repository.UserAiCredentialRepository;
import com.xiaozhanke.questforge.security.crypto.AesGcmCryptoService;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamListener;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamRequest;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ChatStreamResult;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.StreamCancellation;
import com.xiaozhanke.questforge.service.llm.DeepSeekChatClient.ToolCall;
import com.xiaozhanke.questforge.service.llm.DeepSeekFileClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link PaperChatController} 全链路 REST / SSE 端点与权限隔离集成测试
 *
 * @author xiaozhanke
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperChatControllerTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PaperRepository paperRepository;
    @Autowired
    private PaperSectionRepository paperSectionRepository;
    @Autowired
    private QuestionRepository questionRepository;
    @Autowired
    private PaperItemRepository paperItemRepository;
    @Autowired
    private UserAiCredentialRepository userAiCredentialRepository;
    @Autowired
    private AesGcmCryptoService aesGcmCryptoService;

    @MockitoBean
    private DeepSeekChatClient deepSeekChatClient;
    @MockitoBean
    private DeepSeekFileClient deepSeekFileClient;

    private Paper savedPaper;
    private PaperItem savedItem;

    @BeforeEach
    void setUpData() {
        Paper paper = new Paper();
        paper.setTitle("2026年上海市高二物理测试卷");
        paper.setSubject(Subject.PHYSICS);
        paper.setSourceType(PaperSourceType.GENERATED);
        paper.setFullScore(new BigDecimal("100"));
        savedPaper = paperRepository.saveAndFlush(paper);

        PaperSection section = new PaperSection();
        section.setPaperId(savedPaper.getId());
        section.setName("一、选择题");
        section.setSortOrder(1);
        PaperSection savedSection = paperSectionRepository.saveAndFlush(section);

        Question question = new Question();
        question.setSubject(Subject.PHYSICS);
        question.setQuestionType(QuestionType.SINGLE_CHOICE);
        question.setStem("关于惯性，下列说法正确的是（）");
        question.setOptions("[{\"key\":\"A\",\"content\":\"质量越大惯性越大\"},{\"key\":\"B\",\"content\":\"速度越大惯性越大\"}]");
        question.setAnswer("A");
        question.setAnalysis("质量是惯性大小的唯一量度。");
        question.setRecommendedScore(new BigDecimal("3"));
        Question savedQuestion = questionRepository.saveAndFlush(question);

        PaperItem item = new PaperItem();
        item.setPaperId(savedPaper.getId());
        item.setSectionId(savedSection.getId());
        item.setItemType(PaperItemType.STANDALONE);
        item.setQuestionId(savedQuestion.getId());
        item.setDisplayNo("1");
        item.setScore(new BigDecimal("3"));
        item.setSortOrder(1);
        savedItem = paperItemRepository.saveAndFlush(item);

        userAiCredentialRepository.findByUsername("chat_teacher_a").orElseGet(() -> {
            UserAiCredential cred = new UserAiCredential();
            cred.setUsername("chat_teacher_a");
            cred.setApiKey(aesGcmCryptoService.encrypt("sk-integration-test-key"));
            return userAiCredentialRepository.saveAndFlush(cred);
        });
    }

    @Test
    void 未认证与无权限用户均无法访问组卷AI助手接口() throws Exception {
        mockMvc.perform(get("/api/papers/{paperId}/chat/sessions", savedPaper.getId()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/papers/{paperId}/chat/sessions", savedPaper.getId())
                        .with(user("student_x").roles("STUDENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "chat_teacher_a", authorities = {PermissionCode.PAPER_GENERATE})
    void 上游DeepSeek401凭证错误映射为400避免前端误踢登录会话() throws Exception {
        when(deepSeekFileClient.uploadAndParse(
                any(byte[].class), anyString(), anyString(), any(), anyString(), anyString()))
                .thenThrow(LlmClientException.fromHttpStatus(401, null));

        MockMultipartFile multipartFile = new MockMultipartFile(
                "file", "bad-key.pdf", "application/pdf", "pdf-bytes".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/papers/{paperId}/chat/attachments", savedPaper.getId())
                        .file(multipartFile)
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(400))
                .andExpect(jsonPath("$.error.status").value("LLM_AUTH_ERROR"))
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("API Key 无效")));
    }

    @Test
    @WithMockUser(username = "chat_teacher_a", authorities = {PermissionCode.PAPER_GENERATE})
    void 完整闭环测试_会话隔离_附件上传_SSE多轮提案与状态回写() throws Exception {
        // 1. 创建会话
        MvcResult createRes = mockMvc.perform(post("/api/papers/{paperId}/chat/sessions", savedPaper.getId())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("新对话"))
                .andExpect(jsonPath("$.thinkingEnabled").value(true))
                .andExpect(jsonPath("$.webSearchEnabled").value(true))
                .andReturn();
        JsonNode sessionJson = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String sessionId = sessionJson.get("id").asString();

        // 2. 其他教师越权读取或删除该会话返回 404
        mockMvc.perform(get("/api/papers/{paperId}/chat/sessions/{sessionId}/messages",
                        savedPaper.getId(), sessionId)
                        .with(user("chat_teacher_b").authorities(
                                () -> PermissionCode.PAPER_GENERATE)))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/papers/{paperId}/chat/sessions/{sessionId}",
                        savedPaper.getId(), sessionId)
                        .with(csrf())
                        .with(user("chat_teacher_b").authorities(
                                () -> PermissionCode.PAPER_GENERATE)))
                .andExpect(status().isNotFound());

        // 3. 上传参考文件附件
        when(deepSeekFileClient.uploadAndParse(
                any(byte[].class), anyString(), anyString(), any(), anyString(), anyString()))
                .thenReturn(new DeepSeekFileClient.UploadedFileResult(
                        "file-api-999", "参考材料.pdf", 64L, "rich_layout_recognition", "processed"));

        MockMultipartFile multipartFile = new MockMultipartFile(
                "file", "参考材料.pdf", "application/pdf", "demo-pdf-content".getBytes(StandardCharsets.UTF_8)
        );
        MvcResult uploadRes = mockMvc.perform(multipart("/api/papers/{paperId}/chat/attachments", savedPaper.getId())
                        .file(multipartFile)
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deepseekFileId").value("file-api-999"))
                .andReturn();
        String attachmentId = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).get("id").asString();

        // 4. Mock DeepSeekChatClient 模拟两轮 Tool Loop（生成精修提案 -> 最终回复）
        int[] round = {0};
        when(deepSeekChatClient.streamChat(any(ChatStreamRequest.class), any(ChatStreamListener.class),
                any(StreamCancellation.class))).thenAnswer(inv -> {
            ChatStreamListener listener = inv.getArgument(1);
            round[0]++;
            if (round[0] == 1) {
                listener.onThinkingDelta("正在核对第1题...");
                listener.onTitle("高二物理惯性题精修");
                String toolArgs = "{\"targetPaperItemId\":\"" + savedItem.getId()
                        + "\",\"summary\":\"结合高铁情境改写第1题\",\"stem\":\"复兴号高铁匀速行驶时，关于惯性下列说法正确的是（）\","
                        + "\"options\":[{\"key\":\"A\",\"content\":\"质量越大惯性越大\"},{\"key\":\"B\",\"content\":\"车速越大惯性越大\"}],"
                        + "\"answer\":\"A\",\"analysis\":\"惯性只与质量有关。\"}";
                return new ChatStreamResult(
                        "", "正在核对第1题...",
                        List.of(new ToolCall("call_1", "function", "propose_update_question", toolArgs)),
                        List.of(), List.of(), List.of(), "高二物理惯性题精修", "tool_calls",
                        PaperChatUsageVO.builder().promptTokens(1000).cacheHitTokens(800).completionTokens(100).build(),
                        false
                );
            }
            listener.onContentDelta("已为您生成结合高铁情境的精修提案。");
            return new ChatStreamResult(
                    "已为您生成结合高铁情境的精修提案。", "",
                    List.of(), List.of(), List.of(), List.of(), null, "stop",
                    PaperChatUsageVO.builder().promptTokens(1200).cacheHitTokens(1000).completionTokens(60).build(),
                    false
            );
        });

        String sendBody = objectMapper.writeValueAsString(Map.of(
                "content", "请结合参考材料把第1题改成高铁情境",
                "attachmentIds", List.of(Long.parseLong(attachmentId))
        ));

        MvcResult asyncResult = mockMvc.perform(post("/api/papers/{paperId}/chat/sessions/{sessionId}/messages:stream",
                        savedPaper.getId(), sessionId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sendBody))
                .andExpect(request().asyncStarted())
                .andReturn();

        MvcResult sseCompleted = mockMvc.perform(asyncDispatch(asyncResult))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andReturn();

        String sseBody = sseCompleted.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(sseBody)
                .contains("event:message_start")
                .contains("event:thinking_delta")
                .contains("event:title_updated")
                .contains("event:tool_status")
                .contains("event:proposal")
                .contains("UPDATE_QUESTION")
                .contains("event:content_delta")
                .contains("event:usage")
                .contains("event:done");

        // 5. 拉取历史消息验证标题更新、附件与提案持久化
        mockMvc.perform(get("/api/papers/{paperId}/chat/sessions", savedPaper.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("高二物理惯性题精修"));

        MvcResult msgsRes = mockMvc.perform(get("/api/papers/{paperId}/chat/sessions/{sessionId}/messages",
                        savedPaper.getId(), sessionId))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode msgsNode = objectMapper.readTree(msgsRes.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(msgsNode.size()).isEqualTo(2);
        String assistantMsgId = msgsNode.get(1).get("id").asString();
        String proposalId = msgsNode.get(1).get("proposals").get(0).get("proposalId").asString();

        // 6. 回写提案状态为 APPLIED
        mockMvc.perform(patch("/api/papers/{paperId}/chat/sessions/{sessionId}/messages/{messageId}/proposals/{proposalId}",
                        savedPaper.getId(), sessionId, assistantMsgId, proposalId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPLIED\",\"appliedQuestionId\":777,\"appliedPaperItemId\":"
                                + savedItem.getId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.appliedQuestionId").value("777"));

        // 7. 软删除会话
        mockMvc.perform(delete("/api/papers/{paperId}/chat/sessions/{sessionId}", savedPaper.getId(), sessionId)
                        .with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/papers/{paperId}/chat/sessions", savedPaper.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }
}
