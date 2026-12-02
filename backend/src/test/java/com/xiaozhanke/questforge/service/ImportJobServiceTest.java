package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.entity.PaperImportJob;
import com.xiaozhanke.questforge.model.mapper.ImportJobMapper;
import com.xiaozhanke.questforge.model.vo.ImportJobVO;
import com.xiaozhanke.questforge.service.llm.StructuringHandler;
import com.xiaozhanke.questforge.service.parser.DocumentParser;
import com.xiaozhanke.questforge.service.parser.ParsedDocument;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.repository.PaperImportJobRepository;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ImportJobService} 导入任务状态机全周期单元测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class ImportJobServiceTest {

    @Mock
    private PaperImportJobRepository importJobRepository;
    @Mock
    private FileStorageService fileStorageService;
    @Mock
    private FileRecordRepository fileRecordRepository;
    @Mock
    private PlatformUserRepository platformUserRepository;
    @Mock
    private DocumentParser documentParser;
    @Mock
    private ObjectProvider<StructuringHandler> structuringHandlerProvider;
    @Mock
    private ObjectProvider<UserAiCredentialService> userAiCredentialServiceProvider;
    @Mock
    private UserAiCredentialService userAiCredentialService;

    private ImportJobService importJobService;
    private AtomicReference<PaperImportJob> storedJob;

    @BeforeEach
    void setUp() {
        storedJob = new AtomicReference<>();
        ImportJobMapper mapper = job -> {
            ImportJobVO vo = new ImportJobVO();
            vo.setId(job.getId());
            vo.setSourceFileId(job.getSourceFileId());
            vo.setFileType(job.getFileType());
            vo.setWorkerTaskId(job.getWorkerTaskId());
            vo.setStatus(job.getStatus());
            vo.setProgress(job.getProgress());
            vo.setErrorMessage(job.getErrorMessage());
            vo.setRawMarkdown(job.getRawMarkdown());
            vo.setEditedMarkdown(job.getEditedMarkdown());
            vo.setGeneratedPaperId(job.getGeneratedPaperId());
            return vo;
        };

        importJobService = new ImportJobService(
                importJobRepository,
                fileStorageService,
                fileRecordRepository,
                platformUserRepository,
                documentParser,
                mapper,
                structuringHandlerProvider,
                userAiCredentialServiceProvider,
                Runnable::run
        );
    }

    @Test
    void 拒绝不支持的文件类型() {
        MockMultipartFile txt = new MockMultipartFile("file", "note.txt", "text/plain", "abc".getBytes());

        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> importJobService.createJob(txt))
                .withMessageContaining("仅支持 .pdf 或 .docx");
    }

    @Test
    void 上传解析保存校对稿并触发结构化拆题状态机全流程流转() {
        when(fileStorageService.storeFile(any(), eq(FileBizType.PAPER_SOURCE))).thenReturn(11L);
        FileRecord fileRecord = new FileRecord();
        fileRecord.setOriginalName("bio_exam.pdf");
        when(fileStorageService.getFileRecord(11L)).thenReturn(fileRecord);
        when(fileStorageService.getFileResource(fileRecord))
                .thenReturn(new ByteArrayResource("pdf".getBytes(StandardCharsets.UTF_8)));

        when(importJobRepository.save(any(PaperImportJob.class))).thenAnswer(inv -> {
            PaperImportJob job = inv.getArgument(0);
            if (job.getId() == null) {
                ReflectionTestUtils.setField(job, "id", 50L);
            }
            storedJob.set(job);
            return job;
        });
        when(importJobRepository.findById(50L)).thenAnswer(inv -> Optional.ofNullable(storedJob.get()));

        when(documentParser.parse(any(), eq("bio_exam.pdf"), eq(ImportFileType.PDF), any()))
                .thenReturn(new ParsedDocument("w-50", "# 原始题目\n![图](/api/files/201)", Map.of("a.png", 201L)));

        MockMultipartFile pdf = new MockMultipartFile("file", "bio_exam.pdf", "application/pdf", "pdf".getBytes());
        ImportJobVO created = importJobService.createJob(pdf);
        assertThat(created.getId()).isEqualTo(50L);
        assertThat(storedJob.get().getStatus()).isEqualTo(ImportJobStatus.MD_REVIEW);
        assertThat(storedJob.get().getRawMarkdown()).contains("/api/files/201");

        ImportJobVO edited = importJobService.saveMarkdown(50L, "# 校对后题目\n![图](/api/files/201)");
        assertThat(edited.getEditedMarkdown()).contains("校对后题目");

        StructuringHandler mockHandler = job -> 888L;
        when(structuringHandlerProvider.getIfAvailable()).thenReturn(mockHandler);

        ImportJobVO completed = importJobService.triggerStructuring(50L);
        assertThat(completed.getStatus()).isEqualTo(ImportJobStatus.COMPLETED);
        assertThat(completed.getProgress()).isEqualTo(100);
        assertThat(completed.getGeneratedPaperId()).isEqualTo(888L);
    }

    @Test
    void 结构化异常转FAILED并支持基于Markdown重试恢复() {
        PaperImportJob job = new PaperImportJob();
        ReflectionTestUtils.setField(job, "id", 60L);
        job.setSourceFileId(12L);
        job.setFileType(ImportFileType.DOCX);
        job.setStatus(ImportJobStatus.MD_REVIEW);
        job.setRawMarkdown("# 生物大题");
        storedJob.set(job);

        when(importJobRepository.findById(60L)).thenAnswer(inv -> Optional.ofNullable(storedJob.get()));
        when(importJobRepository.save(any(PaperImportJob.class))).thenAnswer(inv -> {
            PaperImportJob saved = inv.getArgument(0);
            storedJob.set(saved);
            return saved;
        });
        when(structuringHandlerProvider.getIfAvailable()).thenReturn(j -> {
            throw new BusinessException("DeepSeek 限流 429");
        });

        ImportJobVO failedVo = importJobService.triggerStructuring(60L);
        assertThat(failedVo.getStatus()).isEqualTo(ImportJobStatus.FAILED);
        assertThat(failedVo.getErrorMessage()).contains("429");
        assertThat(storedJob.get().getStatus()).isEqualTo(ImportJobStatus.FAILED);
        assertThat(storedJob.get().getErrorMessage()).contains("429");

        ImportJobVO retried = importJobService.retryJob(60L, true);
        assertThat(retried.getStatus()).isEqualTo(ImportJobStatus.MD_REVIEW);
        assertThat(retried.getErrorMessage()).isNull();
    }

    @Test
    void 需要_ApiKey_的解析器在未配置凭证时拦截上传并支持透传个人_Key() {
        when(documentParser.requiresApiKey()).thenReturn(true);
        when(userAiCredentialServiceProvider.getIfAvailable()).thenReturn(userAiCredentialService);
        when(userAiCredentialService.getCurrentUserApiKey()).thenReturn(Optional.empty());

        MockMultipartFile pdf = new MockMultipartFile("file", "exam.pdf", "application/pdf", "pdf".getBytes());
        assertThatExceptionOfType(BusinessException.class)
                .isThrownBy(() -> importJobService.createJob(pdf))
                .withMessageContaining("DeepSeek API Key");

        when(userAiCredentialService.getCurrentUserApiKey()).thenReturn(Optional.of("sk-personal-key"));
        when(fileStorageService.storeFile(any(), eq(FileBizType.PAPER_SOURCE))).thenReturn(15L);
        FileRecord fileRecord = new FileRecord();
        fileRecord.setOriginalName("exam.pdf");
        when(fileStorageService.getFileRecord(15L)).thenReturn(fileRecord);
        when(fileStorageService.getFileResource(fileRecord))
                .thenReturn(new ByteArrayResource("pdf".getBytes(StandardCharsets.UTF_8)));
        when(importJobRepository.save(any(PaperImportJob.class))).thenAnswer(inv -> {
            PaperImportJob saved = inv.getArgument(0);
            if (saved.getId() == null) {
                ReflectionTestUtils.setField(saved, "id", 70L);
            }
            storedJob.set(saved);
            return saved;
        });
        when(importJobRepository.findById(70L)).thenAnswer(inv -> Optional.ofNullable(storedJob.get()));
        when(documentParser.parse(any(), eq("exam.pdf"), eq(ImportFileType.PDF), eq("sk-personal-key"), any()))
                .thenReturn(new ParsedDocument("ocr-70", "# OCR", Map.of()));

        ImportJobVO created = importJobService.createJob(pdf);
        assertThat(created.getId()).isEqualTo(70L);
        assertThat(storedJob.get().getStatus()).isEqualTo(ImportJobStatus.MD_REVIEW);
        assertThat(storedJob.get().getWorkerTaskId()).isEqualTo("ocr-70");
    }

    @Test
    void 进行中任务支持手动取消而终态任务取消拦截且支持软删除() {
        PaperImportJob runningJob = new PaperImportJob();
        ReflectionTestUtils.setField(runningJob, "id", 80L);
        runningJob.setSourceFileId(20L);
        runningJob.setFileType(ImportFileType.PDF);
        runningJob.setStatus(ImportJobStatus.AI_STRUCTURING);
        storedJob.set(runningJob);

        when(importJobRepository.findById(80L)).thenAnswer(inv -> Optional.ofNullable(storedJob.get()));
        when(importJobRepository.save(any(PaperImportJob.class))).thenAnswer(inv -> {
            PaperImportJob saved = inv.getArgument(0);
            storedJob.set(saved);
            return saved;
        });

        ImportJobVO cancelled = importJobService.cancelJob(80L);
        assertThat(cancelled.getStatus()).isEqualTo(ImportJobStatus.FAILED);
        assertThat(cancelled.getErrorMessage()).contains("手动取消");

        // 终态任务再次取消应抛出 InvalidOperationException
        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> importJobService.cancelJob(80L));

        // 失败任务支持软删除
        importJobService.deleteJob(80L);
        verify(importJobRepository).delete(runningJob);
    }

}
