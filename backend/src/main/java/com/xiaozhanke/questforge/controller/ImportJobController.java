package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.dto.ImportJobQueryDTO;
import com.xiaozhanke.questforge.model.dto.SaveImportMarkdownDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.ImportJobVO;
import com.xiaozhanke.questforge.service.ImportJobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * 试卷导入任务管理接口
 *
 * @author xiaozhanke
 */
@Tag(name = "试卷导入任务")
@RestController
@RequestMapping("/api/import-jobs")
@RequiredArgsConstructor
public class ImportJobController {

    private final ImportJobService importJobService;

    /**
     * 上传原文件并创建试卷导入任务
     */
    @Operation(summary = "创建导入任务", description = "上传 PDF 或 DOCX 原文件并提交 Doc Worker 异步转换")
    @PreAuthorize("hasAuthority('" + PermissionCode.QUESTION_UPLOAD + "')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportJobVO> createJob(
            @Parameter(description = "试卷原文件 (.pdf / .docx)", required = true)
            @RequestParam("file") MultipartFile file) {
        ImportJobVO created = importJobService.createJob(file);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 分页查询导入任务列表
     */
    @Operation(summary = "分页查询导入任务")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @GetMapping
    public PageResult<ImportJobVO> listJobs(
            ImportJobQueryDTO query,
            @PageableDefault(size = 20, sort = "createTime", direction = Sort.Direction.DESC) Pageable pageable) {
        return importJobService.queryPage(query, pageable);
    }

    /**
     * 获取单个导入任务详情
     */
    @Operation(summary = "获取导入任务详情")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @GetMapping("/{id}")
    public ImportJobVO getJob(@PathVariable Long id) {
        return importJobService.getJob(id);
    }

    /**
     * 订阅导入任务 SSE 实时进度流
     */
    @Operation(summary = "订阅导入任务状态流")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribeEvents(@PathVariable Long id) {
        return importJobService.subscribeEvents(id);
    }

    /**
     * 保存试卷工坊人工校对后的 Markdown 文稿
     */
    @Operation(summary = "保存工坊校对稿")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PutMapping("/{id}/markdown")
    public ImportJobVO saveMarkdown(@PathVariable Long id,
                                    @Valid @RequestBody SaveImportMarkdownDTO payload) {
        return importJobService.saveMarkdown(id, payload.getEditedMarkdown());
    }

    /**
     * 触发 AI 结构化拆题与多维标注入库
     */
    @Operation(summary = "触发 AI 结构化拆题")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping("/{id}/structure")
    public ImportJobVO triggerStructuring(@PathVariable Long id) {
        return importJobService.triggerStructuring(id);
    }

    /**
     * 重试失败的导入任务
     */
    @Operation(summary = "重试导入任务")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping("/{id}/retry")
    public ImportJobVO retryJob(@PathVariable Long id,
                                @RequestParam(defaultValue = "false") boolean fromMarkdown) {
        return importJobService.retryJob(id, fromMarkdown);
    }

    /**
     * 手动取消进行中的导入任务
     */
    @Operation(summary = "取消导入任务")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping("/{id}/cancel")
    public ImportJobVO cancelJob(@PathVariable Long id) {
        return importJobService.cancelJob(id);
    }

    /**
     * 删除导入任务记录
     */
    @Operation(summary = "删除导入任务")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteJob(@PathVariable Long id) {
        importJobService.deleteJob(id);
        return ResponseEntity.noContent().build();
    }

}
