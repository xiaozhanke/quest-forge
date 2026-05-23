package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.entity.Paper;
import com.xiaozhanke.questforge.model.mapper.PaperMapper;
import com.xiaozhanke.questforge.model.mapper.PaperQuestionMapper;
import com.xiaozhanke.questforge.model.mapper.PaperSectionMapper;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.repository.PaperQuestionRepository;
import com.xiaozhanke.questforge.repository.PaperRepository;
import com.xiaozhanke.questforge.repository.PaperSectionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PaperService#uploadPaper(MultipartFile)} 在 AI Key 透传流程上的关键分支测试。
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaperServiceTest {

    @Mock
    private PaperRepository paperRepository;
    @Mock
    private PaperQuestionRepository paperQuestionRepository;
    @Mock
    private PaperSectionRepository paperSectionRepository;
    @Mock
    private PaperMapper paperMapper;
    @Mock
    private PaperQuestionMapper paperQuestionMapper;
    @Mock
    private PaperSectionMapper paperSectionMapper;
    @Mock
    private FileStorageService fileStorageService;
    @Mock
    private AiClient aiClient;
    @Mock
    private UserAiCredentialService userAiCredentialService;

    @InjectMocks
    private PaperService paperService;

    private FileRecord fileRecord;
    private Paper savedPaper;

    @BeforeEach
    void setUp() {
        fileRecord = new FileRecord();
        fileRecord.setStoredName("stored.pdf");
        fileRecord.setExtension("pdf");

        savedPaper = new Paper();
        ReflectionTestUtils.setField(savedPaper, "id", 100L);

        when(fileStorageService.storeFile(any(MultipartFile.class))).thenReturn(1L);
        when(fileStorageService.getFileRecord(1L)).thenReturn(fileRecord);
        when(fileStorageService.getFileStorageLocation()).thenReturn(Paths.get("/tmp/files"));
        when(paperRepository.save(any(Paper.class))).thenReturn(savedPaper);
        when(paperMapper.entityToVo(savedPaper)).thenReturn(new PaperVO());
    }

    @Test
    void 用户已配置_API_Key_时透传给_AiClient() {
        when(userAiCredentialService.getCurrentUserApiKey()).thenReturn(Optional.of("sk-real-key"));

        paperService.uploadPaper(pdfFile());

        Path expected = Paths.get("/tmp/files").resolve("stored.pdf");
        verify(aiClient, times(1)).analyzePaper(eq(100L), eq(expected.toString()), eq("sk-real-key"));
    }

    @Test
    void 用户未配置_API_Key_时抛业务异常且不调用_AiClient() {
        when(userAiCredentialService.getCurrentUserApiKey()).thenReturn(Optional.empty());

        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> paperService.uploadPaper(pdfFile()))
                .withMessageContaining("未配置 API Key");

        verify(aiClient, never()).analyzePaper(anyLong(), anyString(), anyString());
    }

    @Test
    void 非_pdf_docx_文件不触发_AI_分析() {
        fileRecord.setExtension("txt");

        paperService.uploadPaper(new MockMultipartFile("file", "note.txt",
                "text/plain", "hello".getBytes()));

        verify(userAiCredentialService, never()).getCurrentUserApiKey();
        verify(aiClient, never()).analyzePaper(anyLong(), anyString(), anyString());
    }

    private MultipartFile pdfFile() {
        return new MockMultipartFile("file", "exam.pdf", "application/pdf", "x".getBytes());
    }
}
