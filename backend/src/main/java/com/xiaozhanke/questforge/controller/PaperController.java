package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.service.PaperExportService;
import com.xiaozhanke.questforge.service.PaperExportService.ExportedDocument;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.dto.PaperItemsSaveDTO;
import com.xiaozhanke.questforge.model.dto.ReviewStatusUpdateDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import com.xiaozhanke.questforge.model.vo.PaperCompositionVO;
import com.xiaozhanke.questforge.model.vo.PaperDeleteResultVO;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.service.PaperService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 试卷管理接口
 *
 * @author xiaozhanke
 */
@Tag(name = "试卷管理")
@RestController
@RequestMapping("/api/papers")
@RequiredArgsConstructor
public class PaperController {

    private final PaperService paperService;
    private final PaperExportService paperExportService;

    /**
     * 上传试卷
     *
     * @param file 试卷文件
     * @return 试卷信息
     */
    @Operation(summary = "上传试卷")
    @PreAuthorize("hasAuthority('" + PermissionCode.QUESTION_UPLOAD + "')")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaperVO> uploadPaper(
            @Parameter(description = "文件", required = true) @RequestParam("file") MultipartFile file) {
        PaperVO created = paperService.uploadPaper(file);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 手动创建试卷
     *
     * @param dto 创建参数
     * @return 试卷信息
     */
    @Operation(summary = "创建试卷")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<PaperVO> createPaper(
            @Validated(ValidationGroups.Create.class) @RequestBody PaperDTO dto) {
        PaperVO created = paperService.createPaper(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 分页查询试卷列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Operation(summary = "分页查询试卷列表")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/page")
    public PageResult<PaperVO> queryPage(@Validated(ValidationGroups.Query.class) PaperDTO dto,
                                         @Parameter(
                                                 description = "分页参数",
                                                 example = "{\"page\": 0, \"size\": 20, \"sort\": " +
                                                         "\"updateTime,desc\"}"
                                         )
                                         @PageableDefault(
                                                 size = 20,
                                                 sort = "createTime",
                                                 direction = Sort.Direction.DESC
                                         ) Pageable pageable) {
        return paperService.queryPage(dto, pageable);
    }

    /**
     * 获取试卷
     *
     * @param id 试卷 ID
     * @return 试卷信息
     */
    @Operation(summary = "获取试卷", description = "根据 ID 获取试卷")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/{id}")
    public PaperVO getPaper(@Parameter(description = "试卷 ID", required = true) @PathVariable Long id) {
        return paperService.queryPaper(id);
    }

    /**
     * 更新试卷
     *
     * @param id  试卷 ID
     * @param dto 更新参数
     * @return 更新后的试卷信息
     */
    @Operation(summary = "更新试卷")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PutMapping("/{id}")
    public PaperVO updatePaper(@Parameter(description = "试卷 ID", required = true) @PathVariable Long id,
                               @Validated(ValidationGroups.Update.class) @RequestBody PaperDTO dto) {
        return paperService.updatePaper(id, dto);
    }

    /**
     * 试卷三审三校状态流转
     *
     * @param id  试卷 ID
     * @param dto 审核状态流转参数
     * @return 更新后的试卷详情
     */
    @Operation(summary = "试卷审核状态流转", description = "支持 DRAFT -> PENDING_REVIEW -> APPROVED -> PUBLISHED 流转")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PatchMapping("/{id}/status")
    public PaperVO updatePaperStatus(@Parameter(description = "试卷 ID", required = true) @PathVariable Long id,
                                     @Valid @RequestBody ReviewStatusUpdateDTO dto) {
        return paperService.updatePaperStatus(id, dto);
    }

    /**
     * 获取试卷大题栏目与编排项
     *
     * @param id 试卷 ID
     * @return 试卷编排总览
     */
    @Operation(summary = "获取试卷编排详情")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/{id}/items")
    public PaperCompositionVO getPaperItems(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long id) {
        return paperService.getPaperComposition(id);
    }

    /**
     * 保存或重排试卷大题栏目与编排项
     *
     * @param id  试卷 ID
     * @param dto 编排保存请求
     * @return 更新后的试卷编排总览
     */
    @Operation(summary = "保存试卷编排与大题栏目", description = "支持独立母题、情境题组及子问分值微调")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PutMapping("/{id}/items")
    public PaperCompositionVO savePaperItems(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long id,
            @Valid @RequestBody PaperItemsSaveDTO dto) {
        return paperService.savePaperComposition(id, dto);
    }

    /**
     * 基于已有试卷（如历史上传原卷或已归档试卷）深拷贝另存为可编辑的新组卷
     *
     * @param id    源试卷 ID
     * @param title 可选新标题
     * @return 新创建的试卷详情
     */
    @Operation(summary = "复制试卷另存为新组卷", description = "深拷贝原试卷的大题栏目、编排项、分值与考生注意，生成可编辑的草稿组卷")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PostMapping("/{id}/clone")
    public ResponseEntity<PaperVO> clonePaper(
            @Parameter(description = "源试卷 ID", required = true) @PathVariable Long id,
            @Parameter(description = "新试卷标题（可选）") @RequestParam(required = false) String title) {
        PaperVO cloned = paperService.clonePaper(id, title);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/papers/{id}")
                .buildAndExpand(cloned.getId())
                .toUri();
        return ResponseEntity.created(location).body(cloned);
    }

    /**
     * 导出上海标准试卷交付文档（规范试卷 PDF/Word、参考答案 PDF/Word、多维细目表 Excel）
     *
     * @param id   试卷 ID
     * @param type 导出类型（paper-pdf / answer-pdf / paper / answer / spec-table）
     * @return 二进制文件流
     */
    @Operation(summary = "导出试卷文档", description = "支持 type=paper-pdf|answer-pdf|paper|answer|spec-table")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportPaper(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long id,
            @Parameter(description = "导出类型：paper-pdf | answer-pdf | paper | answer | spec-table")
            @RequestParam(defaultValue = "paper-pdf") String type) {
        ExportedDocument document = paperExportService.export(id, type);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(document.filename(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(document.mediaType())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(document.content());
    }

    /**
     * 删除试卷
     *
     * @param id              试卷 ID
     * @param deleteQuestions 是否连带删除仅属于上传导入试卷的独占关联试题（被其他试卷引用的试题自动保留）
     * @return 删除结果统计
     */
    @Operation(summary = "删除试卷", description = "支持通过 deleteQuestions=true 同步清理仅属于上传试卷的独占关联试题")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @DeleteMapping("/{id}")
    public PaperDeleteResultVO deletePaper(
            @Parameter(description = "试卷 ID", required = true) @PathVariable Long id,
            @Parameter(description = "是否连带删除上传试卷的独占关联试题")
            @RequestParam(defaultValue = "false") boolean deleteQuestions) {
        return paperService.deletePaper(id, deleteQuestions);
    }

    /**
     * 批量删除试卷
     *
     * @param ids             试卷 ID 列表
     * @param deleteQuestions 是否连带删除仅属于上传导入试卷的独占关联试题（被其他试卷引用的试题自动保留）
     * @return 删除结果统计
     */
    @Operation(summary = "批量删除试卷", description = "支持通过 deleteQuestions=true 同步清理仅属于上传试卷的独占关联试题")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @DeleteMapping
    public PaperDeleteResultVO deletePapers(
            @RequestBody List<Long> ids,
            @Parameter(description = "是否连带删除上传试卷的独占关联试题")
            @RequestParam(defaultValue = "false") boolean deleteQuestions) {
        return paperService.deletePapers(ids, deleteQuestions);
    }

}
