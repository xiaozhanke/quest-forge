package com.xiaozhanke.questforge.domain;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.constant.PermissionCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 2/3 新领域接口契约与 V3/V4 种子数据集成测试
 *
 * @author xiaozhanke
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DomainIntegrationContractTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @WithMockUser(username = "teacher", authorities = {PermissionCode.BANK_PUBLIC_ACCESS})
    void 查询核心素养字典与生物学知识点树返回V4种子数据() throws Exception {
        mockMvc.perform(get("/api/competencies").param("subject", "BIOLOGY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].name").value("生命观念"));

        MvcResult treeResult = mockMvc.perform(get("/api/knowledge-points/tree").param("subject", "BIOLOGY"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode roots = objectMapper.readTree(treeResult.getResponse().getContentAsString());
        assertThat(roots.isArray()).isTrue();
        assertThat(roots.size()).isEqualTo(5);
        assertThat(roots.get(0).get("moduleType").asString()).isEqualTo("COMPULSORY");
        assertThat(roots.get(0).get("children").size()).isGreaterThan(0);
    }

    @Test
    @WithMockUser(username = "researcher", authorities = {
            PermissionCode.BANK_PERSONAL_MANAGE,
            PermissionCode.BANK_PUBLIC_ACCESS
    })
    void 创建情境题组按材料keyword检索流转审核状态并执行真软删() throws Exception {
        String createGroupPayload = """
                {
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "title": "高寒草甸生态调控综合探究",
                  "sharedMaterial": "青藏高原高寒草甸长期过度放牧导致植物群落退化，科研团队开展围栏封育实验。",
                  "contextType": "SOCIAL_PRODUCTION",
                  "sourceYear": "2026",
                  "sourceRegion": "上海市",
                  "subQuestions": [
                    {
                      "questionType": "NUMBER_SELECTION",
                      "stem": "围栏封育后物种丰富度变化对应编号为______（选填①②③）。",
                      "answer": "①",
                      "scoringRubric": "[{\\"point\\":\\"选对编号①\\",\\"score\\":2}]",
                      "difficultyValue": 0.65,
                      "difficultyLevel": "MEDIUM",
                      "cognitiveLevel": "ANALYZE",
                      "thinkingLevel": "LEVEL_3",
                      "recommendedScore": 2.0,
                      "knowledgePointIds": [32]
                    }
                  ]
                }
                """;

        MvcResult createResult = mockMvc.perform(post("/api/v2/questions/groups")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createGroupPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("高寒草甸生态调控综合探究"))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.subQuestions[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.subQuestions[0].questionType").value("NUMBER_SELECTION"))
                .andExpect(jsonPath("$.subQuestions[0].knowledgePointNames[0]")
                        .value("生态系统能量流动、物质循环与生态调控"))
                .andReturn();

        JsonNode groupJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String groupId = groupJson.get("id").asString();
        String subQuestionId = groupJson.get("subQuestions").get(0).get("id").asString();

        // 通过 keyword 匹配题组共享材料中的“围栏封育”应命中该子题
        mockMvc.perform(get("/api/v2/questions")
                        .param("keyword", "围栏封育")
                        .param("knowledgePointId", "32"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(subQuestionId))
                .andExpect(jsonPath("$.content[0].groupTitle").value("高寒草甸生态调控综合探究"));

        // 预留审核状态流转能力: APPROVED -> PENDING_REVIEW -> APPROVED
        mockMvc.perform(patch("/api/v2/questions/groups/" + groupId + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PENDING_REVIEW\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.subQuestions[0].status").value("PENDING_REVIEW"));

        mockMvc.perform(patch("/api/v2/questions/groups/" + groupId + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        // 仅更新所属大题标题与共享背景材料（不传 subQuestions）不应破坏子题归属
        String updateGroupPayload = """
                {
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "title": "高寒草甸生态调控综合探究（修订版）",
                  "sharedMaterial": "围栏封育 5 年后，群落演替趋势出现显著分化。",
                  "contextType": "SOCIAL_PRODUCTION",
                  "sourceYear": "2026",
                  "sourceRegion": "上海市"
                }
                """;
        mockMvc.perform(put("/api/v2/questions/groups/" + groupId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateGroupPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("高寒草甸生态调控综合探究（修订版）"))
                .andExpect(jsonPath("$.subQuestions.length()").value(1))
                .andExpect(jsonPath("$.subQuestions[0].id").value(subQuestionId));

        // 在线编辑子题内容、多维属性与知识点（含重复知识点 ID 去重，并回传 groupId 保持大题归属）
        String updateQuestionPayload = """
                {
                  "groupId": %s,
                  "subOrder": 1,
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "questionType": "SINGLE_CHOICE",
                  "stem": "修订后题干：围栏封育后群落丰富度显著提升的选项是（ ）。",
                  "options": "{\\"A\\":\\"丰富度上升\\",\\"B\\":\\"丰富度下降\\"}",
                  "answer": "A",
                  "scoringRubric": "[{\\"point\\":\\"正确判断丰富度上升\\",\\"score\\":2}]",
                  "analysis": "围栏封育减少放牧压力，物种丰富度上升。",
                  "difficultyValue": 0.55,
                  "difficultyLevel": "MEDIUM",
                  "cognitiveLevel": "APPLY",
                  "thinkingLevel": "LEVEL_3",
                  "contextType": "SOCIAL_PRODUCTION",
                  "coreCompetencies": "[\\"生命观念\\",\\"科学思维\\"]",
                  "recommendedScore": 2.0,
                  "sourceYear": "2026",
                  "sourceRegion": "上海市",
                  "status": "APPROVED",
                  "knowledgePointIds": [32, 32]
                }
                """.formatted(groupId);
        mockMvc.perform(put("/api/v2/questions/" + subQuestionId)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateQuestionPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(groupId))
                .andExpect(jsonPath("$.groupTitle").value("高寒草甸生态调控综合探究（修订版）"))
                .andExpect(jsonPath("$.questionType").value("SINGLE_CHOICE"))
                .andExpect(jsonPath("$.stem").value("修订后题干：围栏封育后群落丰富度显著提升的选项是（ ）。"))
                .andExpect(jsonPath("$.answer").value("A"))
                .andExpect(jsonPath("$.cognitiveLevel").value("APPLY"))
                .andExpect(jsonPath("$.knowledgePointIds.length()").value(1))
                .andExpect(jsonPath("$.knowledgePointIds[0]").value(32));

        // 软删除情境题组后不可查询且数据库标记 deleted = 1
        mockMvc.perform(delete("/api/v2/questions/groups/" + groupId).with(csrf()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v2/questions/groups/" + groupId))
                .andExpect(status().isNotFound());

        Integer groupDeleted = jdbcTemplate.queryForObject(
                "SELECT deleted FROM question_group WHERE id = ?",
                Integer.class,
                Long.valueOf(groupId)
        );
        Integer questionDeleted = jdbcTemplate.queryForObject(
                "SELECT deleted FROM question WHERE id = ?",
                Integer.class,
                Long.valueOf(subQuestionId)
        );
        assertThat(groupDeleted).isEqualTo(1);
        assertThat(questionDeleted).isEqualTo(1);
    }

    @Test
    @WithMockUser(username = "researcher", authorities = {PermissionCode.BANK_PERSONAL_MANAGE})
    void 题库管理员上传试题配图返回文件ID与访问路径() throws Exception {
        byte[] pngHeader = new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
        MockMultipartFile imageFile = new MockMultipartFile(
                "file",
                "diagram.png",
                MediaType.IMAGE_PNG_VALUE,
                pngHeader
        );

        MvcResult uploadResult = mockMvc.perform(multipart("/api/files")
                        .file(imageFile)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.url").isString())
                .andReturn();

        JsonNode body = objectMapper.readTree(uploadResult.getResponse().getContentAsString());
        assertThat(body.get("url").asString()).isEqualTo("/api/files/" + body.get("id").asString());
    }

    @Test
    @WithMockUser(username = "student", roles = {"STUDENT"})
    void 无权限角色访问导入任务与新题库写接口返回403() throws Exception {
        mockMvc.perform(get("/api/import-jobs"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v2/questions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionType\":\"SINGLE_CHOICE\",\"stem\":\"测试题干\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/competencies"))
                .andExpect(status().isForbidden());
    }

}
