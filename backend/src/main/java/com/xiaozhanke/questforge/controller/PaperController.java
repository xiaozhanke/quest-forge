package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.dto.PaperDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import com.xiaozhanke.questforge.model.vo.PaperVO;
import com.xiaozhanke.questforge.service.PaperService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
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
     * 删除试卷
     *
     * @param id 试卷 ID
     */
    @Operation(summary = "删除试卷")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePaper(@Parameter(description = "试卷 ID", required = true) @PathVariable Long id) {
        paperService.deletePaper(id);
    }

    /**
     * 批量删除试卷
     *
     * @param ids 试卷 ID 列表
     */
    @Operation(summary = "批量删除试卷")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePapers(@RequestBody List<Long> ids) {
        paperService.deletePapers(ids);
    }

}
