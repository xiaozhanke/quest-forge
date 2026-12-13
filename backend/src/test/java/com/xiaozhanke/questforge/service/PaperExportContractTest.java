package com.xiaozhanke.questforge.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.enums.FileBizType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.xiaozhanke.questforge.service.exporter.PaperExportPayload;
import com.xiaozhanke.questforge.service.exporter.DocumentExporter;

/**
 * Wave 3 组卷编排、蓝图计算、三件套导出与三审三校 MockMvc 契约集成测试
 *
 * @author xiaozhanke
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaperExportContractTest {

    private static final byte[] PNG_1X1_BYTES = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII="
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FileStorageService fileStorageService;

    @MockitoBean
    private DocumentExporter documentExporter;

    @Test
    @WithMockUser(username = "researcher", authorities = {
            PermissionCode.BANK_PUBLIC_ACCESS,
            PermissionCode.BANK_PERSONAL_MANAGE,
            PermissionCode.PAPER_GENERATE
    })
    void 组卷编排蓝图计算三件套导出与三审三校流转全链路契约验证() throws Exception {
        // 1. 预置一张存储图片用于验证导出时的 /api/files/{id} 自动提取与 Base64 嵌入
        Long imageFileId = fileStorageService.storeBytes(
                PNG_1X1_BYTES, "eco_diagram.png", MediaType.IMAGE_PNG_VALUE, FileBizType.QUESTION_IMAGE
        );

        // 2. 创建独立母题（70分容易题，用于测试总分闭环和 7:2:1 比例）
        String standalonePayload = """
                {
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "questionType": "SINGLE_CHOICE",
                  "stem": "下列细胞结构中具有双层膜的是（  ）。",
                  "options": "[{\\"key\\":\\"A\\",\\"content\\":\\"核糖体\\"},{\\"key\\":\\"B\\",\\"content\\":\\"线粒体\\"}]",
                  "answer": "B",
                  "analysis": "线粒体具有双层膜结构。",
                  "difficultyValue": 0.82,
                  "difficultyLevel": "EASY",
                  "cognitiveLevel": "REMEMBER",
                  "thinkingLevel": "LEVEL_1",
                  "contextType": "PURE_DISCIPLINE",
                  "coreCompetencies": "[\\"生命观念\\"]",
                  "recommendedScore": 70,
                  "knowledgePointIds": [21]
                }
                """;
        MvcResult qResult = mockMvc.perform(post("/api/v2/questions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(standalonePayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long standaloneId = objectMapper.readTree(qResult.getResponse().getContentAsString()).get("id").asLong();

        // 4. 创建情境题组（含 20 分中等题与 10 分较难题，并嵌入真实存储图片引用）
        String groupPayload = """
                {
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "title": "湿地碳汇综合调控探究",
                  "sharedMaterial": "某研究团队监测滨海湿地恢复过程 ![湿地曲线](/api/files/%d)。",
                  "contextType": "SOCIAL_PRODUCTION",
                  "subQuestions": [
                    {
                      "questionType": "NUMBER_SELECTION",
                      "stem": "表征生态恢复效果的指标编号是 ______。",
                      "options": "[{\\"key\\":\\"①\\",\\"content\\":\\"物种丰富度\\"},{\\"key\\":\\"②\\",\\"content\\":\\"水土流失率\\"}]",
                      "answer": "①",
                      "difficultyValue": 0.60,
                      "difficultyLevel": "MEDIUM",
                      "cognitiveLevel": "UNDERSTAND",
                      "thinkingLevel": "LEVEL_2",
                      "coreCompetencies": "[\\"科学思维\\",\\"社会责任\\"]",
                      "recommendedScore": 20,
                      "knowledgePointIds": [32]
                    },
                    {
                      "questionType": "ESSAY",
                      "stem": "请设计实验比较不同水位调控对湿地净碳汇的影响。",
                      "answer": "设置低/中/高三组水位对照并测定净光合与呼吸速率。",
                      "scoringRubric": "[{\\"point\\":\\"设置多梯度水位实验组与对照组\\",\\"score\\":5},{\\"point\\":\\"说明净碳汇观测指标\\",\\"score\\":5}]",
                      "analysis": "对照设计需遵循单一变量原则。",
                      "difficultyValue": 0.35,
                      "difficultyLevel": "HARD",
                      "cognitiveLevel": "ANALYZE",
                      "thinkingLevel": "LEVEL_3",
                      "coreCompetencies": "[\\"科学探究\\"]",
                      "recommendedScore": 10,
                      "knowledgePointIds": [32]
                    }
                  ]
                }
                """.formatted(imageFileId);

        MvcResult gResult = mockMvc.perform(post("/api/v2/questions/groups")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(groupPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long groupId = objectMapper.readTree(gResult.getResponse().getContentAsString()).get("id").asLong();

        // 5. 创建空白试卷并通过 PUT /api/papers/{id}/items 保存大题栏目与编排项
        String createPaperPayload = """
                {
                  "title": "2026年上海市高三生物学等级考契约测试卷",
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "year": "2026",
                  "region": "上海市",
                  "sourceType": "GENERATED"
                }
                """;
        MvcResult paperRes = mockMvc.perform(post("/api/papers")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createPaperPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long paperId = objectMapper.readTree(paperRes.getResponse().getContentAsString()).get("id").asLong();

        String itemsPayload = """
                {
                  "region": "上海市·静安区",
                  "examNotice": "1. 本考试分设试卷和答题纸。\\n2. “单选”指每题只有一个选项为正确答案。",
                  "sections": [
                    {"name": "一、选择题", "material": "每题选出唯一正确答案", "sortOrder": 1},
                    {"name": "二、综合探究题", "material": "阅读真实情境材料作答", "sortOrder": 2}
                  ],
                  "items": [
                    {
                      "sectionIndex": 0,
                      "itemType": "STANDALONE",
                      "questionId": %d,
                      "displayNo": "1",
                      "score": 70,
                      "sortOrder": 1
                    },
                    {
                      "sectionIndex": 1,
                      "itemType": "GROUP",
                      "groupId": %d,
                      "displayNo": "2",
                      "score": 30,
                      "sortOrder": 2
                    }
                  ]
                }
                """.formatted(standaloneId, groupId);

        mockMvc.perform(put("/api/papers/" + paperId + "/items")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(itemsPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections.length()").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].question.id").value(String.valueOf(standaloneId)))
                .andExpect(jsonPath("$.items[1].group.subQuestions.length()").value(2));

        // 校验 GET /items 与 GET /papers/{id} 展开返回一致
        mockMvc.perform(get("/api/papers/" + paperId + "/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(get("/api/papers/" + paperId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.questionCount").value(3));

        // 6. 绑定自定义等级考蓝图并校验实时细目表接口
        String blueprintPayload = """
                {
                  "templateName": "上海高中生物学等级考蓝图",
                  "paperType": "GRADING_EXAM",
                  "targetFullScore": 100,
                  "targetDuration": 60,
                  "targetDifficultyRatio": {"easy": 70, "medium": 20, "hard": 10},
                  "targetPValueMin": 0.70,
                  "targetPValueMax": 0.75,
                  "requiredCompetencies": ["生命观念", "科学思维", "科学探究", "社会责任"]
                }
                """;
        mockMvc.perform(put("/api/papers/" + paperId + "/blueprint")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(blueprintPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paperType").value("GRADING_EXAM"))
                .andExpect(jsonPath("$.scoreClosedLoop").value(true))
                .andExpect(jsonPath("$.actualTotalScore").value(100))
                .andExpect(jsonPath("$.estimatedDifficultyP").value(0.73))
                .andExpect(jsonPath("$.alerts.length()").value(0));

        mockMvc.perform(get("/api/papers/" + paperId + "/specification"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalQuestionCount").value(3))
                .andExpect(jsonPath("$.rows.length()").value(3));

        // 7. 导出三件套：paper-pdf / answer-pdf / paper(.docx) / answer(.docx) / spec-table(.xlsx)
        byte[] fakeDocx = "PK-MOCK-DOCX".getBytes(StandardCharsets.UTF_8);
        byte[] fakePdf = "%PDF-1.4-MOCK".getBytes(StandardCharsets.UTF_8);
        when(documentExporter.exportPaper(any(PaperExportPayload.class))).thenAnswer(inv -> {
            PaperExportPayload req = inv.getArgument(0);
            return "pdf".equals(req.getOutputFormat()) ? fakePdf : fakeDocx;
        });

        MvcResult paperPdfRes = mockMvc.perform(get("/api/papers/" + paperId + "/export")
                        .param("type", "paper-pdf"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString(".pdf")))
                .andReturn();
        assertThat(paperPdfRes.getResponse().getContentAsByteArray()).isEqualTo(fakePdf);

        MvcResult answerPdfRes = mockMvc.perform(get("/api/papers/" + paperId + "/export")
                        .param("type", "answer-pdf"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_PDF_VALUE))
                .andReturn();
        assertThat(answerPdfRes.getResponse().getContentAsByteArray()).isEqualTo(fakePdf);

        MvcResult paperExportRes = mockMvc.perform(get("/api/papers/" + paperId + "/export")
                        .param("type", "paper"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE,
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        org.hamcrest.Matchers.containsString("filename*=")))
                .andReturn();
        assertThat(paperExportRes.getResponse().getContentAsByteArray()).isEqualTo(fakeDocx);

        MvcResult answerExportRes = mockMvc.perform(get("/api/papers/" + paperId + "/export")
                        .param("type", "answer"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(answerExportRes.getResponse().getContentAsByteArray()).isEqualTo(fakeDocx);

        ArgumentCaptor<PaperExportPayload> payloadCaptor = ArgumentCaptor.forClass(PaperExportPayload.class);
        verify(documentExporter, times(4)).exportPaper(payloadCaptor.capture());
        List<PaperExportPayload> capturedPayloads = payloadCaptor.getAllValues();
        assertThat(capturedPayloads.get(0).getMode()).isEqualTo("paper");
        assertThat(capturedPayloads.get(0).getOutputFormat()).isEqualTo("pdf");
        assertThat(capturedPayloads.get(1).getMode()).isEqualTo("answer");
        assertThat(capturedPayloads.get(1).getOutputFormat()).isEqualTo("pdf");
        assertThat(capturedPayloads.get(2).getMode()).isEqualTo("paper");
        assertThat(capturedPayloads.get(2).getOutputFormat()).isEqualTo("docx");
        assertThat(capturedPayloads.get(3).getMode()).isEqualTo("answer");
        assertThat(capturedPayloads.get(3).getOutputFormat()).isEqualTo("docx");
        assertThat(capturedPayloads.get(0).getExamNotice()).contains("本考试分设试卷和答题纸");
        assertThat(capturedPayloads.get(0).getSections()).hasSize(2);
        assertThat(capturedPayloads.get(0).getImages())
                .containsKey("/api/files/" + imageFileId);
        assertThat(capturedPayloads.get(0).getImages().get("/api/files/" + imageFileId))
                .startsWith("data:image/png;base64,");
        assertThat(capturedPayloads.get(1).getSections().get(1).getItems().get(0)
                .getSubQuestions().get(1).getScoringRubric()).hasSize(2);

        MvcResult excelExportRes = mockMvc.perform(get("/api/papers/" + paperId + "/export")
                        .param("type", "spec-table"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE,
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andReturn();

        try (XSSFWorkbook wb = new XSSFWorkbook(
                new ByteArrayInputStream(excelExportRes.getResponse().getContentAsByteArray()))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(2);
            assertThat(wb.getSheet("逐题细目表")).isNotNull();
            assertThat(wb.getSheet("全卷维度汇总")).isNotNull();
        }

        // 8. 三审三校状态流转校验：禁止跳过流转，允许顺序流转
        mockMvc.perform(patch("/api/papers/" + paperId + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PUBLISHED\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/papers/" + paperId + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PENDING_REVIEW\",\"comment\":\"初审提交\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_REVIEW"));

        mockMvc.perform(patch("/api/papers/" + paperId + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"APPROVED\",\"comment\":\"教研复审通过\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        MvcResult publishedRes = mockMvc.perform(patch("/api/papers/" + paperId + "/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PUBLISHED\",\"comment\":\"正式归档发布\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode publishedJson = objectMapper.readTree(publishedRes.getResponse().getContentAsString());
        assertThat(publishedJson.get("status").asString()).isEqualTo("PUBLISHED");

        // 9. 已归档发布试卷禁止直接修改编排，但允许一键深拷贝另存为可编辑草稿卷
        mockMvc.perform(put("/api/papers/" + paperId + "/items")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(itemsPayload))
                .andExpect(status().isBadRequest());

        MvcResult cloneRes = mockMvc.perform(post("/api/papers/" + paperId + "/clone")
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("COMPOSED"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.region").value("上海市·静安区"))
                .andExpect(jsonPath("$.examNotice").value("1. 本考试分设试卷和答题纸。\n2. “单选”指每题只有一个选项为正确答案。"))
                .andExpect(jsonPath("$.sections.length()").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn();
        Long clonedPaperId = objectMapper.readTree(cloneRes.getResponse().getContentAsString()).get("id").asLong();
        assertThat(clonedPaperId).isNotEqualTo(paperId);

        // 10. 上传原卷（UPLOAD）同样禁止编排修改，且分页支持 excludeSourceType=UPLOAD 过滤
        String uploadPaperPayload = """
                {
                  "title": "宝山区2024学年历史上传真题",
                  "subject": "BIOLOGY",
                  "sourceType": "UPLOAD"
                }
                """;
        MvcResult uploadPaperRes = mockMvc.perform(post("/api/papers")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(uploadPaperPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long uploadPaperId = objectMapper.readTree(uploadPaperRes.getResponse().getContentAsString()).get("id").asLong();

        mockMvc.perform(put("/api/papers/" + uploadPaperId + "/items")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(itemsPayload))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/papers/page")
                        .param("excludeSourceType", "UPLOAD")
                        .param("size", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.id == '" + uploadPaperId + "')]").isEmpty())
                .andExpect(jsonPath("$.content[?(@.id == '" + clonedPaperId + "')]").isNotEmpty());

        // 11. 跨试卷引用统计与情境大题写时克隆（保护原题不被改编覆盖）
        mockMvc.perform(get("/api/v2/questions/" + standaloneId + "/usage")
                        .param("excludePaperId", String.valueOf(clonedPaperId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherPaperCount").value(1));

        mockMvc.perform(get("/api/v2/questions/groups/" + groupId + "/usage")
                        .param("excludePaperId", String.valueOf(clonedPaperId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherPaperCount").value(1));

        JsonNode origGroupJson = objectMapper.readTree(
                mockMvc.perform(get("/api/v2/questions/groups/" + groupId))
                        .andExpect(status().isOk())
                        .andReturn().getResponse().getContentAsString());
        Long firstSubId = origGroupJson.get("subQuestions").get(0).get("id").asLong();
        Long secondSubId = origGroupJson.get("subQuestions").get(1).get("id").asLong();
        String origFirstSubStem = origGroupJson.get("subQuestions").get(0).get("stem").asString();

        String cloneGroupPayload = """
                {
                  "sharedMaterial": "改编后的高寒草甸开篇材料（仅用于2026周测新卷）",
                  "editedQuestionId": %d,
                  "editedQuestion": {
                    "questionType": "NUMBER_SELECTION",
                    "stem": "改编后的第(1)问题干内容",
                    "answer": "①"
                  }
                }
                """.formatted(firstSubId);

        MvcResult clonedGroupRes = mockMvc.perform(post("/api/v2/questions/groups/" + groupId + "/clone")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cloneGroupPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.group.sharedMaterial").value("改编后的高寒草甸开篇材料（仅用于2026周测新卷）"))
                .andExpect(jsonPath("$.group.subQuestions.length()").value(2))
                .andExpect(jsonPath("$.group.subQuestions[0].stem").value("改编后的第(1)问题干内容"))
                .andExpect(jsonPath("$.subQuestionIdMap['" + firstSubId + "']").isNotEmpty())
                .andReturn();
        Long newGroupId = objectMapper.readTree(clonedGroupRes.getResponse().getContentAsString())
                .get("group").get("id").asLong();
        assertThat(newGroupId).isNotEqualTo(groupId);

        // 原题组与原子问必须毫发无损
        mockMvc.perform(get("/api/v2/questions/groups/" + groupId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subQuestions[0].stem").value(origFirstSubStem));

        // 12. 单小题按卷写时替换与大题材料按卷覆写（仅新建被改的那 1 道小题，不复制其余未改子问）
        String singleReplacementPayload = """
                {
                  "subject": "BIOLOGY",
                  "grade": "GRADE_12",
                  "questionType": "FILL_IN_THE_BLANK",
                  "stem": "仅单题改编后的第 1 小问",
                  "answer": "改编新答案",
                  "difficultyValue": 0.65,
                  "difficultyLevel": "MEDIUM",
                  "cognitiveLevel": "UNDERSTAND",
                  "recommendedScore": 3,
                  "status": "APPROVED"
                }
                """;
        MvcResult replacementRes = mockMvc.perform(post("/api/v2/questions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(singleReplacementPayload))
                .andExpect(status().isCreated())
                .andReturn();
        Long replacementQuestionId = objectMapper.readTree(replacementRes.getResponse().getContentAsString())
                .get("id").asLong();

        String overrideSavePayload = String.format("""
                {
                  "sections": [
                    { "name": "一、单题按卷写时替换测试", "sortOrder": 1 }
                  ],
                  "items": [
                    {
                      "sectionIndex": 0,
                      "itemType": "GROUP",
                      "groupId": %d,
                      "displayNo": "一",
                      "score": 8,
                      "sortOrder": 1,
                      "overrideTitle": "本卷专用覆盖大题标题",
                      "overrideSharedMaterial": "本卷专用覆盖开篇背景材料",
                      "subItemOverrides": {
                        "%d": { "score": 3, "hidden": false, "replacementQuestionId": %d },
                        "%d": { "score": 5, "hidden": false }
                      }
                    }
                  ]
                }
                """, groupId, firstSubId, replacementQuestionId, secondSubId);

        mockMvc.perform(put("/api/papers/" + clonedPaperId + "/items")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(overrideSavePayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].group.title").value("本卷专用覆盖大题标题"))
                .andExpect(jsonPath("$.items[0].group.sharedMaterial").value("本卷专用覆盖开篇背景材料"))
                .andExpect(jsonPath("$.items[0].group.subQuestions[0].id").value(String.valueOf(replacementQuestionId)))
                .andExpect(jsonPath("$.items[0].group.subQuestions[0].originalSubQuestionId").value(String.valueOf(firstSubId)))
                .andExpect(jsonPath("$.items[0].group.subQuestions[0].stem").value("仅单题改编后的第 1 小问"))
                .andExpect(jsonPath("$.items[0].group.subQuestions[1].id").value(String.valueOf(secondSubId)));

        // 被替换的新题仅当前卷独占（排除当前卷后 otherPaperCount == 0），而原大题与原卷毫发无损
        mockMvc.perform(get("/api/v2/questions/" + replacementQuestionId + "/usage")
                        .param("excludePaperId", String.valueOf(clonedPaperId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherPaperCount").value(0));

        mockMvc.perform(get("/api/v2/questions/" + replacementQuestionId + "/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otherPaperCount").value(1));

        mockMvc.perform(get("/api/v2/questions/groups/" + groupId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subQuestions[0].stem").value(origFirstSubStem));
    }

    @Test
    @WithMockUser(username = "student", roles = {"STUDENT"})
    void 无权限用户访问蓝图编排状态流转与导出接口返回403() throws Exception {
        mockMvc.perform(get("/api/papers/1/specification"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/papers/1/items")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/papers/1/status")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"PENDING_REVIEW\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/papers/1/export").param("type", "spec-table"))
                .andExpect(status().isForbidden());
    }

}
