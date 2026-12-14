package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.FileBizType;
import com.xiaozhanke.questforge.enums.ImportFileType;
import com.xiaozhanke.questforge.enums.ImportJobStatus;
import com.xiaozhanke.questforge.exception.BusinessException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.ImportJobQueryDTO;
import com.xiaozhanke.questforge.model.entity.FileRecord;
import com.xiaozhanke.questforge.model.entity.PaperImportJob;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.model.mapper.ImportJobMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.ImportJobVO;
import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.service.event.ImportJobChangedEvent;
import com.xiaozhanke.questforge.service.event.WorkspaceActivityDeletedEvent;
import com.xiaozhanke.questforge.service.llm.StructuringHandler;
import com.xiaozhanke.questforge.service.parser.DocumentParser;
import com.xiaozhanke.questforge.service.parser.ParsedDocument;
import org.springframework.context.ApplicationEventPublisher;
import com.xiaozhanke.questforge.repository.FileRecordRepository;
import com.xiaozhanke.questforge.repository.PaperImportJobRepository;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * 试卷导入流水线状态机服务
 * <p>管理原文件上传、Doc Worker 异步转换 Markdown、工坊人工校对、AI 结构化拆题触发及失败重试。</p>
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
public class ImportJobService {

    private static final long SSE_TIMEOUT_MS = 10 * 60 * 1000L;

    private final PaperImportJobRepository importJobRepository;
    private final FileStorageService fileStorageService;
    private final FileRecordRepository fileRecordRepository;
    private final PlatformUserRepository platformUserRepository;
    private final DocumentParser documentParser;
    private final ImportJobMapper importJobMapper;
    private final ObjectProvider<StructuringHandler> structuringHandlerProvider;
    private final ObjectProvider<UserAiCredentialService> userAiCredentialServiceProvider;
    private final ApplicationEventPublisher eventPublisher;
    private final Executor asyncExecutor;
    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> jobEmitters = new ConcurrentHashMap<>();
    private final Map<Long, CompletableFuture<Void>> activeParseFutures = new ConcurrentHashMap<>();
    private final Map<Long, CompletableFuture<Void>> activeStructuringFutures = new ConcurrentHashMap<>();

    @Autowired
    public ImportJobService(PaperImportJobRepository importJobRepository,
                            FileStorageService fileStorageService,
                            FileRecordRepository fileRecordRepository,
                            PlatformUserRepository platformUserRepository,
                            DocumentParser documentParser,
                            ImportJobMapper importJobMapper,
                            ObjectProvider<StructuringHandler> structuringHandlerProvider,
                            ObjectProvider<UserAiCredentialService> userAiCredentialServiceProvider,
                            ApplicationEventPublisher eventPublisher) {
        this(importJobRepository, fileStorageService, fileRecordRepository, platformUserRepository,
                documentParser, importJobMapper, structuringHandlerProvider, userAiCredentialServiceProvider,
                eventPublisher, Executors.newVirtualThreadPerTaskExecutor());
    }

    /**
     * 兼容旧版 8 参数测试构造器
     */
    ImportJobService(PaperImportJobRepository importJobRepository,
                     FileStorageService fileStorageService,
                     FileRecordRepository fileRecordRepository,
                     PlatformUserRepository platformUserRepository,
                     DocumentParser documentParser,
                     ImportJobMapper importJobMapper,
                     ObjectProvider<StructuringHandler> structuringHandlerProvider,
                     Executor asyncExecutor) {
        this(importJobRepository, fileStorageService, fileRecordRepository, platformUserRepository,
                documentParser, importJobMapper, structuringHandlerProvider, null, null, asyncExecutor);
    }

    /**
     * 兼容旧版 9 参数测试构造器
     */
    ImportJobService(PaperImportJobRepository importJobRepository,
                     FileStorageService fileStorageService,
                     FileRecordRepository fileRecordRepository,
                     PlatformUserRepository platformUserRepository,
                     DocumentParser documentParser,
                     ImportJobMapper importJobMapper,
                     ObjectProvider<StructuringHandler> structuringHandlerProvider,
                     ObjectProvider<UserAiCredentialService> userAiCredentialServiceProvider,
                     Executor asyncExecutor) {
        this(importJobRepository, fileStorageService, fileRecordRepository, platformUserRepository,
                documentParser, importJobMapper, structuringHandlerProvider, userAiCredentialServiceProvider,
                null, asyncExecutor);
    }

    /**
     * 允许单元测试注入同步或受控执行器，确保异步状态推进可确定验证
     */
    ImportJobService(PaperImportJobRepository importJobRepository,
                     FileStorageService fileStorageService,
                     FileRecordRepository fileRecordRepository,
                     PlatformUserRepository platformUserRepository,
                     DocumentParser documentParser,
                     ImportJobMapper importJobMapper,
                     ObjectProvider<StructuringHandler> structuringHandlerProvider,
                     ObjectProvider<UserAiCredentialService> userAiCredentialServiceProvider,
                     ApplicationEventPublisher eventPublisher,
                     Executor asyncExecutor) {
        this.importJobRepository = importJobRepository;
        this.fileStorageService = fileStorageService;
        this.fileRecordRepository = fileRecordRepository;
        this.platformUserRepository = platformUserRepository;
        this.documentParser = documentParser;
        this.importJobMapper = importJobMapper;
        this.structuringHandlerProvider = structuringHandlerProvider;
        this.userAiCredentialServiceProvider = userAiCredentialServiceProvider;
        this.eventPublisher = eventPublisher;
        this.asyncExecutor = asyncExecutor;
    }

    /**
     * 上传试卷原文件并创建导入任务，提交后异步驱动 Doc Worker 解析
     *
     * @param file 上传的 PDF 或 DOCX 文件
     * @return 创建后的导入任务视图
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportJobVO createJob(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidOperationException("上传文件不能为空");
        }
        String originalFilename = file.getOriginalFilename();
        ImportFileType fileType = resolveFileType(originalFilename);
        if (documentParser.requiresApiKey()) {
            resolveRequiredApiKey(null);
        }

        Long sourceFileId = fileStorageService.storeFile(file, FileBizType.PAPER_SOURCE);
        PaperImportJob job = new PaperImportJob();
        job.setSourceFileId(sourceFileId);
        job.setFileType(fileType);
        job.setStatus(ImportJobStatus.PENDING);
        job.setProgress(0);
        PaperImportJob saved = importJobRepository.save(job);

        log.info("创建试卷导入任务: [jobId={}, fileId={}, fileType={}, filename={}]",
                saved.getId(), sourceFileId, fileType, originalFilename);
        publishJobChangedEvent(saved, originalFilename, true, false, false);
        scheduleParseAfterCommit(saved.getId());
        return enrichVo(importJobMapper.entityToVo(saved), originalFilename);
    }

    /**
     * 分页查询导入任务列表
     *
     * @param query    查询条件
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<ImportJobVO> queryPage(ImportJobQueryDTO query, Pageable pageable) {
        ImportJobQueryDTO safeQuery = query != null ? query : new ImportJobQueryDTO();
        Specification<PaperImportJob> spec = buildSpecification(safeQuery);
        Page<PaperImportJob> page = importJobRepository.findAll(spec, pageable);

        List<PaperImportJob> jobs = page.getContent();
        if (jobs.isEmpty()) {
            return new PageResult<>(Collections.emptyList(), pageable, page.getTotalElements());
        }

        Set<Long> fileIds = jobs.stream().map(PaperImportJob::getSourceFileId).collect(Collectors.toSet());
        Map<Long, String> fileNameMap = fileRecordRepository.findAllById(fileIds).stream()
                .collect(Collectors.toMap(FileRecord::getId, FileRecord::getOriginalName, (a, b) -> a));

        Set<String> usernames = jobs.stream()
                .map(PaperImportJob::getCreateUser)
                .filter(StringUtils::hasText)
                .collect(Collectors.toSet());
        Map<String, String> nicknameMap = resolveNicknames(usernames);

        List<ImportJobVO> vos = jobs.stream()
                .map(job -> {
                    ImportJobVO vo = importJobMapper.entityToVo(job);
                    vo.setFileName(fileNameMap.get(job.getSourceFileId()));
                    vo.setCreator(nicknameMap.getOrDefault(job.getCreateUser(), job.getCreateUser()));
                    return vo;
                })
                .toList();
        return new PageResult<>(vos, pageable, page.getTotalElements());
    }

    /**
     * 获取单个导入任务详情
     *
     * @param id 任务 ID
     * @return 任务详情
     */
    @Transactional(readOnly = true)
    public ImportJobVO getJob(Long id) {
        PaperImportJob job = findJobOrThrow(id);
        String fileName = fileRecordRepository.findById(job.getSourceFileId())
                .map(FileRecord::getOriginalName)
                .orElse(null);
        return enrichVo(importJobMapper.entityToVo(job), fileName);
    }

    /**
     * 试卷工坊人工保存校对后的 Markdown 文稿
     *
     * @param id             任务 ID
     * @param editedMarkdown 校对后文稿
     * @return 更新后的任务视图
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportJobVO saveMarkdown(Long id, String editedMarkdown) {
        if (!StringUtils.hasText(editedMarkdown)) {
            throw new InvalidOperationException("校对稿 Markdown 内容不能为空");
        }
        PaperImportJob job = findJobOrThrow(id);
        if (job.getStatus() == ImportJobStatus.PARSING_MD || job.getStatus() == ImportJobStatus.AI_STRUCTURING) {
            throw new InvalidOperationException("任务正在处理中，暂不允许保存校对稿");
        }
        job.setEditedMarkdown(editedMarkdown);
        if (job.getStatus() == ImportJobStatus.PENDING) {
            job.setStatus(ImportJobStatus.MD_REVIEW);
            job.setProgress(100);
        }
        PaperImportJob saved = importJobRepository.save(job);
        log.info("保存工坊校对稿成功: [jobId={}, length={}]", id, editedMarkdown.length());
        return enrichVo(importJobMapper.entityToVo(saved), null);
    }

    /**
     * 提交 AI 结构化拆题与多维标注入库任务（异步执行，前端通过轮询或 SSE 获取最新进展）
     *
     * @param id 任务 ID
     * @return 更新后的任务视图（异步执行中通常返回 AI_STRUCTURING）
     */
    public ImportJobVO triggerStructuring(Long id) {
        PaperImportJob job = findJobOrThrow(id);
        if (job.getStatus() == ImportJobStatus.PARSING_MD || job.getStatus() == ImportJobStatus.AI_STRUCTURING) {
            throw new InvalidOperationException("任务当前正在处理中，请勿重复触发");
        }

        String markdown = StringUtils.hasText(job.getEditedMarkdown())
                ? job.getEditedMarkdown()
                : job.getRawMarkdown();
        if (!StringUtils.hasText(markdown)) {
            throw new InvalidOperationException("当前任务尚无可用于结构化的 Markdown 内容");
        }

        StructuringHandler handler = structuringHandlerProvider.getIfAvailable();
        if (handler == null) {
            throw new InvalidOperationException("AI 结构化引擎尚未装配，请确认 LLM 编排模块已启用");
        }

        job.setStatus(ImportJobStatus.AI_STRUCTURING);
        job.setProgress(10);
        job.setErrorMessage(null);
        job = importJobRepository.save(job);
        emitStatusEvent(job);
        publishJobChangedEvent(job, null, true, false, false);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        asyncExecutor.execute(() -> {
            SecurityContext previous = SecurityContextHolder.getContext();
            try {
                if (authentication != null) {
                    SecurityContext copied = SecurityContextHolder.createEmptyContext();
                    copied.setAuthentication(authentication);
                    SecurityContextHolder.setContext(copied);
                }
                processStructureJob(id);
            } finally {
                SecurityContextHolder.setContext(previous);
            }
        });

        PaperImportJob latest = importJobRepository.findById(id).orElse(job);
        return enrichVo(importJobMapper.entityToVo(latest), null);
    }

    /**
     * 执行 AI 结构化拆题与多维标注入库（可由异步虚拟线程或确定性测试调用）
     *
     * @param jobId 导入任务 ID
     */
    public void processStructureJob(Long jobId) {
        CompletableFuture<Void> myFuture = new CompletableFuture<>();
        CompletableFuture<Void> existing = activeStructuringFutures.putIfAbsent(jobId, myFuture);
        if (existing != null) {
            log.debug("导入任务 AI 结构化正在由其他线程执行，等待其完成: [jobId={}]", jobId);
            existing.join();
            return;
        }
        try {
            PaperImportJob job = importJobRepository.findById(jobId).orElse(null);
            if (job == null) {
                log.warn("异步结构化跳过，导入任务不存在: [jobId={}]", jobId);
                return;
            }
            if (job.getStatus() != ImportJobStatus.AI_STRUCTURING) {
                log.debug("导入任务已非 AI_STRUCTURING 状态，跳过重复结构化: [jobId={}, status={}]",
                        jobId, job.getStatus());
                return;
            }

            StructuringHandler handler = structuringHandlerProvider.getIfAvailable();
            if (handler == null) {
                throw new InvalidOperationException("AI 结构化引擎尚未装配，请确认 LLM 编排模块已启用");
            }

            Long generatedPaperId = handler.structure(job);
            PaperImportJob latest = importJobRepository.findById(jobId).orElse(null);
            if (latest == null || latest.getStatus() != ImportJobStatus.AI_STRUCTURING) {
                log.info("导入任务已被取消或删除，忽略结构化完成状态回写: [jobId={}, status={}]",
                        jobId, latest != null ? latest.getStatus() : "DELETED");
                return;
            }
            latest.setGeneratedPaperId(generatedPaperId);
            latest.setStatus(ImportJobStatus.COMPLETED);
            latest.setProgress(100);
            latest.setErrorMessage(null);
            PaperImportJob completed = importJobRepository.save(latest);
            emitStatusEvent(completed);
            publishJobChangedEvent(completed, null, true, true, false);
            log.info("导入任务 AI 结构化完成: [jobId={}, generatedPaperId={}]", jobId, generatedPaperId);
        } catch (Exception e) {
            log.error("导入任务 AI 结构化失败: [jobId={}]", jobId, e);
            importJobRepository.findById(jobId).ifPresent(failedJob -> {
                if (failedJob.getStatus() != ImportJobStatus.AI_STRUCTURING) {
                    return;
                }
                failedJob.setStatus(ImportJobStatus.FAILED);
                failedJob.setErrorMessage(e.getMessage());
                PaperImportJob saved = importJobRepository.save(failedJob);
                emitStatusEvent(saved);
                publishJobChangedEvent(saved, null, true, true, false);
            });
        } finally {
            activeStructuringFutures.remove(jobId, myFuture);
            myFuture.complete(null);
        }
    }

    /**
     * 重试失败的导入任务
     *
     * @param id           任务 ID
     * @param fromMarkdown 是否基于已有的 Markdown 重试结构化；false 则从 Doc Worker 重新解析原文件
     * @return 重试后的任务视图
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportJobVO retryJob(Long id, boolean fromMarkdown) {
        PaperImportJob job = findJobOrThrow(id);
        if (job.getStatus() != ImportJobStatus.FAILED) {
            throw new InvalidOperationException("仅处于失败状态的任务支持重试");
        }

        boolean hasMarkdown = StringUtils.hasText(job.getEditedMarkdown()) || StringUtils.hasText(job.getRawMarkdown());
        if (fromMarkdown && hasMarkdown) {
            job.setStatus(ImportJobStatus.MD_REVIEW);
            job.setProgress(100);
            job.setErrorMessage(null);
            PaperImportJob saved = importJobRepository.save(job);
            publishJobChangedEvent(saved, null, true, false, false);
            log.info("导入任务已恢复至待校对状态: [jobId={}]", id);
            return enrichVo(importJobMapper.entityToVo(saved), null);
        }

        job.setStatus(ImportJobStatus.PENDING);
        job.setProgress(0);
        job.setErrorMessage(null);
        job.setWorkerTaskId(null);
        PaperImportJob saved = importJobRepository.save(job);
        publishJobChangedEvent(saved, null, true, false, false);
        scheduleParseAfterCommit(saved.getId());
        log.info("导入任务已重新提交 Doc Worker 解析: [jobId={}]", id);
        return enrichVo(importJobMapper.entityToVo(saved), null);
    }

    /**
     * 手动取消进行中的导入任务（将其标记为 FAILED 并阻断后台线程后续状态回写）
     *
     * @param id 任务 ID
     * @return 更新后的任务视图
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportJobVO cancelJob(Long id) {
        PaperImportJob job = findJobOrThrow(id);
        if (job.getStatus() != ImportJobStatus.PENDING
                && job.getStatus() != ImportJobStatus.PARSING_MD
                && job.getStatus() != ImportJobStatus.AI_STRUCTURING) {
            throw new InvalidOperationException("当前状态的任务不支持取消");
        }
        job.setStatus(ImportJobStatus.FAILED);
        job.setErrorMessage("任务已由用户手动取消");
        PaperImportJob saved = importJobRepository.save(job);
        emitStatusEvent(saved);
        publishJobChangedEvent(saved, null, true, false, true);
        log.info("用户手动取消导入任务: [jobId={}]", id);
        return enrichVo(importJobMapper.entityToVo(saved), null);
    }

    /**
     * 软删除导入任务记录（不删除已生成的试卷数据，同步清理对应工作台动态）
     *
     * @param id 任务 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteJob(Long id) {
        PaperImportJob job = findJobOrThrow(id);
        closeAndClearEmitters(id);
        importJobRepository.delete(job);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new WorkspaceActivityDeletedEvent(
                    WorkspaceBizType.IMPORT_JOB,
                    List.of(id),
                    job.getCreateUser()
            ));
        }
        log.info("删除导入任务记录完成: [jobId={}, status={}]", id, job.getStatus());
    }

    /**
     * 订阅指定导入任务的 SSE 状态进度流
     *
     * @param id 任务 ID
     * @return SSE 发射器
     */
    public SseEmitter subscribeEvents(Long id) {
        PaperImportJob job = findJobOrThrow(id);
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> emitters = jobEmitters.computeIfAbsent(id, key -> new CopyOnWriteArrayList<>());
        emitters.add(emitter);

        emitter.onCompletion(() -> removeEmitter(id, emitter));
        emitter.onTimeout(() -> removeEmitter(id, emitter));
        emitter.onError(ex -> removeEmitter(id, emitter));

        sendSnapshot(emitter, job);
        if (isTerminalStatus(job.getStatus())) {
            emitter.complete();
        }
        return emitter;
    }

    /**
     * 执行 Doc Worker 文档解析与状态推进（可由异步线程池或同步测试调用）
     *
     * @param jobId 导入任务 ID
     */
    public void processParseJob(Long jobId) {
        CompletableFuture<Void> myFuture = new CompletableFuture<>();
        CompletableFuture<Void> existing = activeParseFutures.putIfAbsent(jobId, myFuture);
        if (existing != null) {
            log.debug("导入任务解析正在由其他线程执行，等待其完成: [jobId={}]", jobId);
            existing.join();
            return;
        }
        try {
            PaperImportJob job = importJobRepository.findById(jobId).orElse(null);
            if (job == null) {
                log.warn("异步解析跳过，导入任务不存在: [jobId={}]", jobId);
                return;
            }
            if (job.getStatus() != ImportJobStatus.PENDING) {
                log.debug("导入任务已非 PENDING 状态，跳过重复解析: [jobId={}, status={}]", jobId, job.getStatus());
                return;
            }

            job.setStatus(ImportJobStatus.PARSING_MD);
            job.setProgress(5);
            job.setErrorMessage(null);
            job = importJobRepository.save(job);
            emitStatusEvent(job);
            publishJobChangedEvent(job, null, true, false, false);

            FileRecord fileRecord = fileStorageService.getFileRecord(job.getSourceFileId());
            Resource resource = fileStorageService.getFileResource(fileRecord);
            final Long currentJobId = job.getId();

            ParsedDocument parsed = invokeDocumentParser(
                    resource,
                    fileRecord.getOriginalName(),
                    job.getFileType(),
                    job.getCreateUser(),
                    (workerTaskId, progress) -> updateParseProgress(currentJobId, workerTaskId, progress)
            );

            PaperImportJob latest = importJobRepository.findById(jobId).orElse(null);
            if (latest == null || latest.getStatus() != ImportJobStatus.PARSING_MD) {
                log.info("导入任务已被取消或删除，忽略解析完成状态回写: [jobId={}, status={}]",
                        jobId, latest != null ? latest.getStatus() : "DELETED");
                return;
            }
            latest.setWorkerTaskId(parsed.workerTaskId());
            latest.setRawMarkdown(parsed.markdown());
            latest.setStatus(ImportJobStatus.MD_REVIEW);
            latest.setProgress(100);
            latest.setErrorMessage(null);
            PaperImportJob completed = importJobRepository.save(latest);
            emitStatusEvent(completed);
            publishJobChangedEvent(completed, fileRecord.getOriginalName(), true, true, false);
            log.info("Doc Worker 解析完成，进入工坊校对阶段: [jobId={}, workerTaskId={}, images={}]",
                    jobId, parsed.workerTaskId(), parsed.imageFileIds().size());
        } catch (Exception e) {
            log.error("Doc Worker 解析任务失败: [jobId={}]", jobId, e);
            importJobRepository.findById(jobId).ifPresent(failedJob -> {
                if (failedJob.getStatus() != ImportJobStatus.PARSING_MD) {
                    return;
                }
                failedJob.setStatus(ImportJobStatus.FAILED);
                failedJob.setErrorMessage(e.getMessage());
                PaperImportJob saved = importJobRepository.save(failedJob);
                emitStatusEvent(saved);
                publishJobChangedEvent(saved, null, true, true, false);
            });
        } finally {
            activeParseFutures.remove(jobId, myFuture);
            myFuture.complete(null);
        }
    }

    private ParsedDocument invokeDocumentParser(Resource resource,
                                                String originalFilename,
                                                ImportFileType fileType,
                                                String fallbackUsername,
                                                java.util.function.BiConsumer<String, Integer> callback) {
        if (!documentParser.requiresApiKey()) {
            return documentParser.parse(resource, originalFilename, fileType, callback);
        }
        String apiKey = resolveRequiredApiKey(fallbackUsername);
        return documentParser.parse(resource, originalFilename, fileType, apiKey, callback);
    }

    private String resolveRequiredApiKey(String fallbackUsername) {
        UserAiCredentialService credentialService = userAiCredentialServiceProvider != null
                ? userAiCredentialServiceProvider.getIfAvailable()
                : null;
        if (credentialService == null) {
            throw new BusinessException("AI 凭证服务未启用，无法获取 DeepSeek API Key");
        }
        Optional<String> currentKey = credentialService.getCurrentUserApiKey();
        if (currentKey.isPresent() && StringUtils.hasText(currentKey.get())) {
            return currentKey.get();
        }
        if (StringUtils.hasText(fallbackUsername)) {
            Optional<String> creatorKey = credentialService.getApiKey(fallbackUsername);
            if (creatorKey.isPresent() && StringUtils.hasText(creatorKey.get())) {
                return creatorKey.get();
            }
        }
        throw new BusinessException("未配置 DeepSeek API Key，请前往个人中心设置后再上传解析");
    }

    private void updateParseProgress(Long jobId, String workerTaskId, Integer progress) {
        importJobRepository.findById(jobId).ifPresent(job -> {
            if (job.getStatus() != ImportJobStatus.PARSING_MD) {
                return;
            }
            if (StringUtils.hasText(workerTaskId)) {
                job.setWorkerTaskId(workerTaskId);
            }
            if (progress != null) {
                job.setProgress(progress);
            }
            PaperImportJob saved = importJobRepository.save(job);
            emitStatusEvent(saved);
            publishJobChangedEvent(saved, null, false, false, false);
        });
    }

    private void publishJobChangedEvent(PaperImportJob job,
                                        String knownFileName,
                                        boolean stateChanged,
                                        boolean notifyUser,
                                        boolean manualCancel) {
        if (eventPublisher == null || job == null || job.getId() == null) {
            return;
        }
        String fileName = knownFileName;
        if (!StringUtils.hasText(fileName) && job.getSourceFileId() != null) {
            fileName = fileRecordRepository.findById(job.getSourceFileId())
                    .map(FileRecord::getOriginalName)
                    .orElse(null);
        }
        eventPublisher.publishEvent(new ImportJobChangedEvent(
                job.getId(),
                job.getCreateUser(),
                fileName,
                job.getFileType(),
                job.getStatus(),
                job.getProgress(),
                job.getErrorMessage(),
                job.getGeneratedPaperId(),
                job.getCreateTime(),
                job.getUpdateTime(),
                stateChanged,
                notifyUser,
                manualCancel
        ));
    }

    private void scheduleParseAfterCommit(Long jobId) {
        Runnable task = () -> asyncExecutor.execute(() -> processParseJob(jobId));
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private ImportFileType resolveFileType(String originalFilename) {
        String extension = StringUtils.getFilenameExtension(originalFilename);
        if (!StringUtils.hasText(extension)) {
            throw new InvalidOperationException("仅支持上传 .pdf 或 .docx 格式的试卷文件");
        }
        return switch (extension.toLowerCase(Locale.ROOT)) {
            case "pdf" -> ImportFileType.PDF;
            case "docx" -> ImportFileType.DOCX;
            default -> throw new InvalidOperationException("不支持的文件类型 ." + extension + "，仅支持 .pdf 或 .docx");
        };
    }

    private PaperImportJob findJobOrThrow(Long id) {
        return importJobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("导入任务不存在或已被删除"));
    }

    private ImportJobVO enrichVo(ImportJobVO vo, String fileName) {
        if (StringUtils.hasText(fileName)) {
            vo.setFileName(fileName);
        } else if (vo.getSourceFileId() != null) {
            fileRecordRepository.findById(vo.getSourceFileId())
                    .map(FileRecord::getOriginalName)
                    .ifPresent(vo::setFileName);
        }
        if (StringUtils.hasText(vo.getCreateUser())) {
            String creator = platformUserRepository.findByUsername(vo.getCreateUser())
                    .map(PlatformUser::getNickname)
                    .orElse(vo.getCreateUser());
            vo.setCreator(creator);
        }
        return vo;
    }

    private Map<String, String> resolveNicknames(Set<String> usernames) {
        if (usernames.isEmpty()) {
            return Collections.emptyMap();
        }
        return usernames.stream()
                .collect(Collectors.toMap(
                        username -> username,
                        username -> platformUserRepository.findByUsername(username)
                                .map(PlatformUser::getNickname)
                                .orElse(username)
                ));
    }

    private Specification<PaperImportJob> buildSpecification(ImportJobQueryDTO query) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), query.getStatus()));
            }
            if (query.getFileType() != null) {
                predicates.add(cb.equal(root.get("fileType"), query.getFileType()));
            }
            if (StringUtils.hasText(query.getKeyword()) && criteriaQuery != null) {
                Subquery<Long> fileSubquery = criteriaQuery.subquery(Long.class);
                Root<FileRecord> fileRoot = fileSubquery.from(FileRecord.class);
                String pattern = "%" + query.getKeyword().trim().toLowerCase(Locale.ROOT) + "%";
                fileSubquery.select(fileRoot.get("id"))
                        .where(cb.like(cb.lower(fileRoot.get("originalName")), pattern));
                predicates.add(root.get("sourceFileId").in(fileSubquery));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private void emitStatusEvent(PaperImportJob job) {
        CopyOnWriteArrayList<SseEmitter> emitters = jobEmitters.get(job.getId());
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            if (!sendSnapshot(emitter, job)) {
                removeEmitter(job.getId(), emitter);
                continue;
            }
            if (isTerminalStatus(job.getStatus())) {
                emitter.complete();
                removeEmitter(job.getId(), emitter);
            }
        }
    }

    private boolean sendSnapshot(SseEmitter emitter, PaperImportJob job) {
        try {
            emitter.send(SseEmitter.event()
                    .name("status")
                    .data(Map.of(
                            "id", String.valueOf(job.getId()),
                            "status", job.getStatus().name(),
                            "progress", job.getProgress(),
                            "errorMessage", job.getErrorMessage() == null ? "" : job.getErrorMessage(),
                            "generatedPaperId", job.getGeneratedPaperId() == null
                                    ? "" : String.valueOf(job.getGeneratedPaperId())
                    )));
            return true;
        } catch (IOException | IllegalStateException e) {
            log.debug("SSE 状态推送失败，移除失效订阅: [jobId={}, error={}]", job.getId(), e.getMessage());
            return false;
        }
    }

    private void removeEmitter(Long jobId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> emitters = jobEmitters.get(jobId);
        if (emitters != null) {
            emitters.remove(emitter);
            if (emitters.isEmpty()) {
                jobEmitters.remove(jobId, emitters);
            }
        }
    }

    private void closeAndClearEmitters(Long jobId) {
        CopyOnWriteArrayList<SseEmitter> emitters = jobEmitters.remove(jobId);
        if (emitters == null) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // 忽略已关闭订阅的完成异常
            }
        }
    }

    private boolean isTerminalStatus(ImportJobStatus status) {
        return status == ImportJobStatus.COMPLETED
                || status == ImportJobStatus.FAILED
                || status == ImportJobStatus.MD_REVIEW;
    }

}
