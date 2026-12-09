package com.xiaozhanke.questforge.service;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.xiaozhanke.questforge.enums.PaperItemType;
import com.xiaozhanke.questforge.enums.PaperSourceType;
import com.xiaozhanke.questforge.enums.ReviewStatus;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.entity.PaperItem;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.mapper.PaperQuestionMapper;
import com.xiaozhanke.questforge.model.mapper.PaperSectionMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.repository.PaperItemRepository;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Set;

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
    @Spy
    private ObjectMapper objectMapper = JsonMapper.builder().build();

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
        assertThat(persisted.getStatus()).isEqualTo(ReviewStatus.PUBLISHED);
        assertThat(result.getTitle()).isEqualTo("2026上海高二生物合格考模拟.pdf");
    }

    @Test
    void 手动创建试卷时默认填充草稿状态() {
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

        assertThat(mapped.getStatus()).isEqualTo(ReviewStatus.DRAFT);
        assertThat(result.getId()).isEqualTo(100L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 分页查询试卷时按展开后的实际小题数统计题目数并排除隐藏子题() {
        PaperVO vo = new PaperVO();
        vo.setId(100L);
        vo.setTitle("高三生物二模");

        Pageable pageable = PageRequest.of(0, 12);
        when(paperRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(savedPaper), pageable, 1));
        when(paperMapper.entityListToVoList(List.of(savedPaper))).thenReturn(List.of(vo));

        PaperItem standaloneItem = new PaperItem();
        standaloneItem.setPaperId(100L);
        standaloneItem.setItemType(PaperItemType.STANDALONE);
        standaloneItem.setQuestionId(201L);

        PaperItem groupItem = new PaperItem();
        groupItem.setPaperId(100L);
        groupItem.setItemType(PaperItemType.GROUP);
        groupItem.setGroupId(301L);
        groupItem.setSubItemOverrides("{\"403\":{\"hidden\":true}}");

        when(paperItemRepository.findByPaperIdIn(List.of(100L)))
                .thenReturn(List.of(standaloneItem, groupItem));
        when(questionBankService.loadGroupSubQuestionIdsMap(Set.of(301L)))
                .thenReturn(Map.of(301L, List.of(401L, 402L, 403L)));
        when(paperQuestionRepository.findAllByPaperIdIn(List.of(100L)))
                .thenReturn(List.of());

        PageResult<PaperVO> pageResult = paperService.queryPage(new PaperDTO(), pageable);

        assertThat(pageResult.getContent()).hasSize(1);
        assertThat(pageResult.getContent().get(0).getQuestionCount()).isEqualTo(3);
    }

}
