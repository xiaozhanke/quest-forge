package com.xiaozhanke.questforge.integration;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.enums.NotificationCategory;
import com.xiaozhanke.questforge.enums.NotificationEventType;
import com.xiaozhanke.questforge.enums.NotificationLevel;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.service.NotificationService;
import com.xiaozhanke.questforge.service.event.ImportJobChangedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 首页工作台统计、单任务动态 Upsert 演进、删除联动与站内消息通知全链路集成测试
 *
 * @author xiaozhanke
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DashboardAndNotificationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Test
    @WithMockUser(username = "teacher_alpha", authorities = {
            "ROLE_TEACHER",
            PermissionCode.BANK_PUBLIC_ACCESS,
            PermissionCode.BANK_PERSONAL_MANAGE,
            PermissionCode.PAPER_GENERATE
    })
    void 教师工作台仅收录导入任务与自组试卷且支持单任务演进置顶筛选与删除联动() throws Exception {
        // 1. 新建 1 道母题（不写入工作台动态）
        String questionPayload = """
                {
                  "subject": "BIOLOGY",
                  "grade": "GRADE_11",
                  "questionType": "SINGLE_CHOICE",
                  "stem": "细胞内合成蛋白质的场所是（  ）。",
                  "options": "[{\\"key\\":\\"A\\",\\"content\\":\\"核糖体\\"},{\\"key\\":\\"B\\",\\"content\\":\\"溶酶体\\"}]",
                  "answer": "A",
                  "analysis": "核糖体是蛋白质合成场所。"
                }
                """;
        mockMvc.perform(post("/api/v2/questions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(questionPayload))
                .andExpect(status().isCreated());

        // 2. 新建 1 份自组试卷（写入 PAPER_CREATED 动态）
        String paperPayload = """
                {
                  "title": "高二生物细胞结构专题练习",
                  "subject": "BIOLOGY",
                  "grade": "GRADE_11",
                  "sourceType": "COMPOSED",
                  "fullScore": 100,
                  "duration": 60
                }
                """;
        MvcResult paperResult = mockMvc.perform(post("/api/papers")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paperPayload))
                .andExpect(status().isCreated())
                .andReturn();
        String paperId = objectMapper.readTree(paperResult.getResponse().getContentAsString()).get("id").asString();

        // 3. 导出多维细目表（不写入动态）
        mockMvc.perform(get("/api/papers/{id}/export", paperId)
                        .param("type", "spec-table"))
                .andExpect(status().isOk());

        // 4. 模拟同一导入任务从解析中演进至待校对：应始终仅占 1 条动态且置顶于自组试卷之前
        LocalDateTime olderTime = LocalDateTime.now().minusMinutes(10);
        eventPublisher.publishEvent(new ImportJobChangedEvent(
                8801L, "teacher_alpha", "高二生物期中卷.pdf", ImportFileType.PDF,
                ImportJobStatus.PARSING_MD, 30, null, null, olderTime, olderTime,
                true, false, false
        ));
        eventPublisher.publishEvent(new ImportJobChangedEvent(
                8801L, "teacher_alpha", "高二生物期中卷.pdf", ImportFileType.PDF,
                ImportJobStatus.MD_REVIEW, 100, null, null, olderTime, olderTime.plusMinutes(1),
                true, false, false
        ));

        // 5. 查询个人工作台总览：统计真实、共 2 条动态且待校对导入优先置顶
        MvcResult overviewResult = mockMvc.perform(get("/api/dashboard/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("PERSONAL"))
                .andExpect(jsonPath("$.stats.questionTotal").value(1))
                .andExpect(jsonPath("$.stats.paperTotal").value(1))
                .andExpect(jsonPath("$.stats.composedPaperTotal").value(1))
                .andReturn();

        JsonNode activities = objectMapper.readTree(overviewResult.getResponse().getContentAsString())
                .get("recentActivities");
        assertThat(activities).hasSize(2);
        assertThat(activities.get(0).get("activityType").asString()).isEqualTo("IMPORT_MD_READY");
        assertThat(activities.get(1).get("activityType").asString()).isEqualTo("PAPER_CREATED");

        // 6. 验证历史动态抽屉分类筛选（ALL / IMPORT / COMPOSED）
        mockMvc.perform(get("/api/dashboard/activities").param("category", "IMPORT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].activityType").value("IMPORT_MD_READY"));

        mockMvc.perform(get("/api/dashboard/activities").param("category", "COMPOSED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].activityType").value("PAPER_CREATED"));

        // 7. 删除自组试卷后，动态联动软删，仅剩 1 条导入动态
        mockMvc.perform(delete("/api/papers/{id}", paperId).with(csrf()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/dashboard/activities").param("category", "ALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].bizType").value("IMPORT_JOB"));
    }

    @Test
    @WithMockUser(username = "researcher_one", authorities = {
            "ROLE_RESEARCHER",
            PermissionCode.BANK_PUBLIC_ACCESS,
            PermissionCode.BANK_PERSONAL_MANAGE,
            PermissionCode.PAPER_GENERATE
    })
    void 教研员默认获得全员范围工作台数据() throws Exception {
        mockMvc.perform(get("/api/dashboard/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scope").value("ALL"));
    }

    @Test
    @WithMockUser(username = "teacher_beta", authorities = {
            "ROLE_TEACHER",
            PermissionCode.BANK_PUBLIC_ACCESS
    })
    void 站内消息通知全生命周期与越权隔离验证() throws Exception {
        // 模拟导入任务进入待校对状态，触发自动落库站内信与动态
        eventPublisher.publishEvent(new ImportJobChangedEvent(
                9001L,
                "teacher_beta",
                "2025上海高三生物一模.pdf",
                ImportFileType.PDF,
                ImportJobStatus.MD_REVIEW,
                100,
                null,
                null,
                LocalDateTime.now(),
                LocalDateTime.now(),
                true,
                true,
                false
        ));

        // 另向其他用户写入一条消息，校验 teacher_beta 看不到也操作不了
        var otherUserMsg = notificationService.createAndPush(
                "other_teacher",
                NotificationCategory.IMPORT,
                NotificationEventType.IMPORT_FAILED,
                NotificationLevel.ERROR,
                "他人任务失败",
                "仅 other_teacher 可见",
                WorkspaceBizType.IMPORT_JOB,
                9002L,
                Map.of("jobId", "9002")
        );

        // 1. 查询未读数应为 1
        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        // 2. 分页查询我的消息
        MvcResult listResult = mockMvc.perform(get("/api/notifications")
                        .param("unreadOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].eventType").value("IMPORT_MD_READY"))
                .andReturn();
        String myNotificationId = objectMapper.readTree(listResult.getResponse().getContentAsString())
                .get("content").get(0).get("id").asString();

        // 3. 越权标已读或删除他人消息应返回 404
        mockMvc.perform(patch("/api/notifications/{id}/read", otherUserMsg.getId()).with(csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/notifications/{id}", otherUserMsg.getId()).with(csrf()))
                .andExpect(status().isNotFound());

        // 4. 标记本人消息已读后未读数归零
        mockMvc.perform(patch("/api/notifications/{id}/read", myNotificationId).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true));

        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        // 5. 清空已读后列表为空
        mockMvc.perform(delete("/api/notifications/read").with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        // 6. SSE 实时流接口正常建连并带禁缓冲头
        mockMvc.perform(get("/api/notifications/stream"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Accel-Buffering", "no"));
    }

}
