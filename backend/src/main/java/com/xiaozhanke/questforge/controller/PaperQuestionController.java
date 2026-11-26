package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.dto.PaperQuestionDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import com.xiaozhanke.questforge.model.vo.PaperQuestionVO;
import com.xiaozhanke.questforge.service.PaperQuestionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * 试题管理接口
 *
 * @author xiaozhanke
 */
@Tag(name = "试题管理")
@RestController
@RequestMapping("/api/questions")
@RequiredArgsConstructor
public class PaperQuestionController {

    private final PaperQuestionService paperQuestionService;

    /**
     * 创建试题
     *
     * @param dto 创建参数
     * @return 试题信息
     */
    @Operation(summary = "创建试题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping
    public ResponseEntity<PaperQuestionVO> createQuestion(
            @Validated(ValidationGroups.Create.class) @RequestBody PaperQuestionDTO dto) {
        PaperQuestionVO created = paperQuestionService.createQuestion(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 分页查询试题列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Operation(summary = "分页查询试题列表")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/page")
    public PageResult<PaperQuestionVO> queryPage(
            @Validated(ValidationGroups.Query.class) PaperQuestionDTO dto,
            @Parameter(
                    description = "分页参数",
                    example = "{\"page\": 0, \"size\": 20, \"sort\": \"createTime," + "desc\"}"
            )
            @PageableDefault(size = 20, sort = "createTime", direction = Sort.Direction.DESC) Pageable pageable) {
        return paperQuestionService.queryPage(dto, pageable);
    }

    /**
     * 获取试题
     *
     * @param id 试题 ID
     * @return 试题信息
     */
    @Operation(summary = "获取试题")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/{id}")
    public PaperQuestionVO getQuestion(@Parameter(description = "试题 ID", required = true) @PathVariable Long id) {
        return paperQuestionService.queryQuestion(id);
    }

    /**
     * 更新试题
     *
     * @param id  试题 ID
     * @param dto 更新参数
     * @return 更新后的试题信息
     */
    @Operation(summary = "更新试题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PutMapping("/{id}")
    public PaperQuestionVO updateQuestion(@Parameter(description = "试题 ID", required = true) @PathVariable Long id,
                                          @Validated(ValidationGroups.Update.class) @RequestBody PaperQuestionDTO dto) {
        return paperQuestionService.updateQuestion(id, dto);
    }

    /**
     * 删除试题
     *
     * @param id 试题 ID
     */
    @Operation(summary = "删除试题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteQuestion(@Parameter(description = "试题 ID", required = true) @PathVariable Long id) {
        paperQuestionService.deleteQuestion(id);
    }

    /**
     * 批量删除试题
     *
     * @param ids 试题 ID 列表
     */
    @Operation(summary = "批量删除试题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteQuestions(@Parameter(description = "试题 ID 列表", required = true) @RequestBody List<Long> ids) {
        paperQuestionService.deleteQuestions(ids);
    }

}