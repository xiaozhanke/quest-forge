package com.xiaozhanke.questforge.service.chat;

import com.xiaozhanke.questforge.enums.CognitiveLevel;
import com.xiaozhanke.questforge.enums.ContextType;
import com.xiaozhanke.questforge.enums.DifficultyLevel;
import com.xiaozhanke.questforge.enums.Grade;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.PaperType;
import com.xiaozhanke.questforge.enums.QuestionType;
import com.xiaozhanke.questforge.enums.Subject;
import com.xiaozhanke.questforge.model.dto.SubItemOverrideDTO;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperItemVO;
import com.xiaozhanke.questforge.model.vo.PaperSectionVO;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.model.vo.SpecificationAlertVO;
import com.xiaozhanke.questforge.model.vo.SpecificationTableVO;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.service.FileStorageService;
import com.xiaozhanke.questforge.service.PaperService;
import com.xiaozhanke.questforge.service.SpecificationTableService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

/**
 * {@link PaperContextSnapshotBuilder} 基线快照、增量 Diff 与聚焦插图加载单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class PaperContextSnapshotBuilderTest {

    @Mock
    private PaperService paperService;
    @Mock
    private SpecificationTableService specificationTableService;
    @Mock
    private FileRecordRepository fileRecordRepository;
    @Mock
    private FileStorageService fileStorageService;

    private PaperContextSnapshotBuilder builder;

    @BeforeEach
    void setUp() {
        builder = new PaperContextSnapshotBuilder(
                paperService,
                specificationTableService,
                fileRecordRepository,
                fileStorageService
        );
    }

    @Test
    void 构建整卷基线快照包含独立题与可见题组子问并过滤隐藏子问() {
        PaperCompositionVO composition = createSampleComposition("原题干：牛顿第二定律");
        SpecificationTableVO spec = createSampleSpec();
        when(paperService.getPaperComposition(100L)).thenReturn(composition);
        when(specificationTableService.computeSpecification(100L)).thenReturn(spec);

        PaperContextSnapshotBuilder.BaselineSnapshot snapshot = builder.buildBaselineSnapshot(100L);

        assertThat(snapshot.snapshotText())
                .contains("高二物理期末测试卷")
                .contains("一、选择题")
                .contains("paperItemId=11")
                .contains("原题干：牛顿第二定律")
                .contains("情境题组")
                .contains("可见子问1")
                .doesNotContain("隐藏子问2");
        assertThat(snapshot.itemHashes()).containsKeys("item:11", "group:12", "item:12:sub:201");
        assertThat(snapshot.itemHashes()).doesNotContainKey("item:12:sub:202");
    }

    @Test
    void 增量Diff在无变更时返回空文本并在题干修改后精准返回变更区块() {
        PaperCompositionVO initialComp = createSampleComposition("原题干：牛顿第二定律");
        SpecificationTableVO spec = createSampleSpec();
        when(paperService.getPaperComposition(100L)).thenReturn(initialComp);
        when(specificationTableService.computeSpecification(100L)).thenReturn(spec);

        PaperContextSnapshotBuilder.BaselineSnapshot baseline = builder.buildBaselineSnapshot(100L);

        // 无变更轮次
        PaperContextSnapshotBuilder.IncrementalDelta noChange =
                builder.buildIncrementalDelta(100L, baseline.itemHashes());
        assertThat(noChange.hasChanges()).isFalse();
        assertThat(noChange.deltaText()).isEmpty();

        // 修改独立题干后
        PaperCompositionVO modifiedComp = createSampleComposition("修订后题干：牛顿第二定律综合应用");
        when(paperService.getPaperComposition(100L)).thenReturn(modifiedComp);

        PaperContextSnapshotBuilder.IncrementalDelta changed =
                builder.buildIncrementalDelta(100L, baseline.itemHashes());
        assertThat(changed.hasChanges()).isTrue();
        assertThat(changed.deltaText())
                .contains("[试卷增量变更]")
                .contains("### 修改内容")
                .contains("修订后题干：牛顿第二定律综合应用")
                .doesNotContain("可见子问1");
    }

    @Test
    void 聚焦题位提取本地插图转Base64并严格限制最多6张() {
        PaperCompositionVO composition = createSampleComposition(
                "观察下图：![图1](/api/files/1) ![图2](/api/files/2) ![图3](/api/files/3) "
                        + "![图4](/api/files/4) ![图5](/api/files/5) ![图6](/api/files/6) "
                        + "![图7](/api/files/7) ![重复图1](/api/files/1)"
        );
        when(fileRecordRepository.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            FileRecord record = new FileRecord();
            record.setId(id);
            record.setContentType("image/png");
            record.setExtension("png");
            return Optional.of(record);
        });
        when(fileStorageService.getFileResource(any(FileRecord.class)))
                .thenAnswer(inv -> new ByteArrayResource(new byte[]{1, 2, 3, 4}));

        PaperContextSnapshotBuilder.FocusContextPayload focus =
                builder.buildFocusContext(composition, 11L, null, "1");

        assertThat(focus.focusText())
                .contains("[当前聚焦题位]")
                .contains("targetPaperItemId: 11")
                .contains("附带该题关联插图 6 张");
        assertThat(focus.images()).hasSize(PaperContextSnapshotBuilder.MAX_FOCUS_IMAGES);
        assertThat(focus.images().getFirst().dataUri()).startsWith("data:image/png;base64,");
        assertThat(focus.images().stream().map(PaperContextSnapshotBuilder.InlineImage::fileId).toList())
                .containsExactly(1L, 2L, 3L, 4L, 5L, 6L);
    }

    @Test
    void 防脏写BaseHash对换行符与首尾空白归一化后保持一致() {
        String h1 = PaperContextSnapshotBuilder.computeQuestionBaseHash(
                "  题干\r\n第二行  ", "[]", "A", "解析", null);
        String h2 = PaperContextSnapshotBuilder.computeQuestionBaseHash(
                "题干\n第二行", "[]", "A", "解析", "");
        String h3 = PaperContextSnapshotBuilder.computeQuestionBaseHash(
                "题干已改", "[]", "A", "解析", "");

        assertThat(h1).hasSize(16).isEqualTo(h2).isNotEqualTo(h3);

        String g1 = PaperContextSnapshotBuilder.computeGroupMaterialBaseHash("生态调控 ", "材料\r\nA");
        String g2 = PaperContextSnapshotBuilder.computeGroupMaterialBaseHash("生态调控", "材料\nA");
        assertThat(g1).hasSize(16).isEqualTo(g2);
    }

    private PaperCompositionVO createSampleComposition(String standaloneStem) {
        PaperSectionVO sec1 = new PaperSectionVO();
        sec1.setId(1L);
        sec1.setName("一、选择题");
        sec1.setSortOrder(1);

        QuestionBankItemVO standaloneQ = new QuestionBankItemVO();
        standaloneQ.setId(101L);
        standaloneQ.setQuestionType(QuestionType.SINGLE_CHOICE);
        standaloneQ.setStem(standaloneStem);
        standaloneQ.setOptions("[{\"key\":\"A\",\"content\":\"选项A\"}]");
        standaloneQ.setAnswer("A");
        standaloneQ.setAnalysis("解析文本");
        standaloneQ.setDifficultyLevel(DifficultyLevel.EASY);
        standaloneQ.setCognitiveLevel(CognitiveLevel.UNDERSTAND);
        standaloneQ.setRecommendedScore(new BigDecimal("2"));
        standaloneQ.setKnowledgePointNames(List.of("牛顿运动定律"));

        PaperItemVO item1 = new PaperItemVO();
        item1.setId(11L);
        item1.setSectionId(1L);
        item1.setSectionName("一、选择题");
        item1.setItemType(PaperItemType.STANDALONE);
        item1.setQuestionId(101L);
        item1.setDisplayNo("1");
        item1.setScore(new BigDecimal("2"));
        item1.setQuestion(standaloneQ);

        QuestionBankItemVO sub1 = new QuestionBankItemVO();
        sub1.setId(201L);
        sub1.setQuestionType(QuestionType.ESSAY);
        sub1.setStem("可见子问1");
        sub1.setAnswer("答案1");
        sub1.setRecommendedScore(new BigDecimal("4"));

        QuestionBankItemVO sub2 = new QuestionBankItemVO();
        sub2.setId(202L);
        sub2.setQuestionType(QuestionType.ESSAY);
        sub2.setStem("隐藏子问2");
        sub2.setAnswer("答案2");
        sub2.setRecommendedScore(new BigDecimal("4"));

        QuestionGroupVO group = new QuestionGroupVO();
        group.setId(20L);
        group.setTitle("高寒草甸实验");
        group.setSharedMaterial("共享情境材料正文");
        group.setContextType(ContextType.ACADEMIC_FRONTIER);
        group.setSubQuestions(List.of(sub1, sub2));

        PaperItemVO item2 = new PaperItemVO();
        item2.setId(12L);
        item2.setSectionId(1L);
        item2.setSectionName("一、选择题");
        item2.setItemType(PaperItemType.GROUP);
        item2.setGroupId(20L);
        item2.setDisplayNo("2");
        item2.setScore(new BigDecimal("4"));
        item2.setSubItemOverrides(Map.of("202", new SubItemOverrideDTO(null, true)));
        item2.setGroup(group);

        PaperCompositionVO vo = new PaperCompositionVO();
        vo.setPaperId(100L);
        vo.setTitle("高二物理期末测试卷");
        vo.setSubject(Subject.PHYSICS);
        vo.setGrade(Grade.GRADE_11);
        vo.setPaperType(PaperType.FINAL);
        vo.setFullScore(new BigDecimal("100"));
        vo.setDuration(60);
        vo.setSections(List.of(sec1));
        vo.setItems(List.of(item1, item2));
        return vo;
    }

    private SpecificationTableVO createSampleSpec() {
        return SpecificationTableVO.builder()
                .paperId(100L)
                .paperTitle("高二物理期末测试卷")
                .subject(Subject.PHYSICS)
                .paperType(PaperType.FINAL)
                .targetFullScore(new BigDecimal("100"))
                .actualTotalScore(new BigDecimal("6"))
                .scoreClosedLoop(false)
                .duration(60)
                .totalItemCount(2)
                .totalQuestionCount(2)
                .alerts(List.of(SpecificationAlertVO.builder()
                        .level("ERROR")
                        .code("SCORE_MISMATCH")
                        .title("卷面总分未闭环")
                        .message("当前 6 分，目标 100 分")
                        .build()))
                .build();
    }
}
