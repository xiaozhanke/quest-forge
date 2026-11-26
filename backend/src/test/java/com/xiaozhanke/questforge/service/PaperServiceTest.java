package com.xiaozhanke.questforge.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaozhanke.questforge.constant.enums.ExamSpec;
import com.xiaozhanke.questforge.constant.enums.PaperSourceType;
import com.xiaozhanke.questforge.constant.enums.ReviewStatus;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.mapper.PaperQuestionMapper;
import com.xiaozhanke.questforge.model.mapper.PaperSectionMapper;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import com.xiaozhanke.questforge.util.AuthenticationHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PaperService} 试卷创建、文件上传与基础管理单元测试。
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class PaperServiceTest {

    @Mock
    private PaperRepository paperRepository;
    @Mock
    private PaperQuestionRepository paperQuestionRepository;
    @Mock
    private PaperSectionRepository paperSectionRepository;
    @Mock
    private PaperItemRepository paperItemRepository;
    @Mock
    private PaperMapper paperMapper;
    @Mock
    private PaperQuestionMapper paperQuestionMapper;
    @Mock
    private PaperSectionMapper paperSectionMapper;
    @Mock
    private FileStorageService fileStorageService;
    @Mock
    private QuestionBankService questionBankService;
    @Mock
    private AuthenticationHelper authenticationHelper;
    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private PaperService paperService;

    private Paper savedPaper;

    @BeforeEach
    void setUp() {
        savedPaper = new Paper();
        ReflectionTestUtils.setField(savedPaper, "id", 100L);
    }

    @Test
    void 上传试卷文件仅存储文件并生成草稿试卷记录() {
        when(fileStorageService.storeFile(any(MultipartFile.class))).thenReturn(1L);
        when(paperRepository.save(any(Paper.class))).thenAnswer(invocation -> {
            Paper arg = invocation.getArgument(0);
            ReflectionTestUtils.setField(arg, "id", 100L);
            return arg;
        });
        when(paperMapper.entityToVo(any(Paper.class))).thenAnswer(invocation -> {
            Paper entity = invocation.getArgument(0);
            PaperVO vo = new PaperVO();
            vo.setId(entity.getId());
            vo.setTitle(entity.getTitle());
            vo.setSourceType(entity.getSourceType());
            vo.setExamSpec(entity.getExamSpec());
            vo.setStatus(entity.getStatus());
            vo.setFileId(entity.getFileId());
            return vo;
        });

        MultipartFile pdfFile = new MockMultipartFile(
                "file", "2026上海高二生物合格考模拟.pdf", "application/pdf", "pdf-bytes".getBytes()
        );
        PaperVO result = paperService.uploadPaper(pdfFile);

        ArgumentCaptor<Paper> captor = ArgumentCaptor.forClass(Paper.class);
        verify(paperRepository).save(captor.capture());
        Paper persisted = captor.getValue();

        assertThat(persisted.getFileId()).isEqualTo(1L);
        assertThat(persisted.getSourceType()).isEqualTo(PaperSourceType.UPLOAD);
        assertThat(persisted.getExamSpec()).isEqualTo(ExamSpec.CUSTOM);
        assertThat(persisted.getStatus()).isEqualTo(ReviewStatus.DRAFT);
        assertThat(result.getTitle()).isEqualTo("2026上海高二生物合格考模拟.pdf");
    }

    @Test
    void 手动创建试卷时默认填充考试规格与草稿状态() {
        PaperDTO dto = new PaperDTO();
        dto.setTitle("高三生物一模组卷");
        dto.setSourceType(PaperSourceType.GENERATED);

        Paper mapped = new Paper();
        mapped.setTitle(dto.getTitle());
        mapped.setSourceType(PaperSourceType.GENERATED);

        when(paperMapper.dtoToEntity(dto)).thenReturn(mapped);
        when(paperRepository.save(mapped)).thenReturn(savedPaper);
        PaperVO expectedVo = new PaperVO();
        expectedVo.setId(100L);
        when(paperMapper.entityToVo(savedPaper)).thenReturn(expectedVo);

        PaperVO result = paperService.createPaper(dto);

        assertThat(mapped.getExamSpec()).isEqualTo(ExamSpec.CUSTOM);
        assertThat(mapped.getStatus()).isEqualTo(ReviewStatus.DRAFT);
        assertThat(result.getId()).isEqualTo(100L);
    }

}
