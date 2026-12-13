package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.model.dto.QuestionGroupCloneDTO;
import com.xiaozhanke.questforge.model.dto.QuestionGroupSaveDTO;
import com.xiaozhanke.questforge.model.dto.QuestionQueryDTO;
import com.xiaozhanke.questforge.model.dto.QuestionSaveDTO;
import com.xiaozhanke.questforge.model.dto.ReviewStatusUpdateDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.QuestionBankItemVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupCloneVO;
import com.xiaozhanke.questforge.model.vo.QuestionGroupVO;
import com.xiaozhanke.questforge.model.vo.QuestionUsageVO;
import com.xiaozhanke.questforge.service.QuestionBankService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * 新版题库管理接口（独立母题与情境题组）
 *
 * @author xiaozhanke
 */
@Tag(name = "新版题库管理")
@RestController
@RequestMapping("/api/v2/questions")
@RequiredArgsConstructor
public class QuestionBankController {

    private final QuestionBankService questionBankService;

    /**
     * 多维分页检索题库母题
     */
    @Operation(summary = "多维检索母题", description = "支持按学科、认知/思维层级、情境类型、知识点与 keyword 检索")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping
    public PageResult<QuestionBankItemVO> queryQuestions(
            QuestionQueryDTO query,
            @PageableDefault(size = 20, sort = "createTime", direction = Sort.Direction.DESC) Pageable pageable) {
        return questionBankService.queryQuestions(query, pageable);
    }

    /**
     * 获取单个母题详情
     */
    @Operation(summary = "获取母题详情")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/{id}")
    public QuestionBankItemVO getQuestion(@PathVariable Long id) {
        return questionBankService.getQuestion(id);
    }

    /**
     * 查询母题（及其所属大题）被其他活跃试卷引用的情况
     */
    @Operation(summary = "查询母题跨试卷引用情况")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/{id}/usage")
    public QuestionUsageVO getQuestionUsage(
            @PathVariable Long id,
            @RequestParam(required = false) Long excludePaperId) {
        return questionBankService.getQuestionUsage(id, excludePaperId);
    }

    /**
     * 创建独立母题
     */
    @Operation(summary = "创建母题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping
    public ResponseEntity<QuestionBankItemVO> createQuestion(@Valid @RequestBody QuestionSaveDTO dto) {
        QuestionBankItemVO created = questionBankService.createQuestion(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 更新母题
     */
    @Operation(summary = "更新母题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PutMapping("/{id}")
    public QuestionBankItemVO updateQuestion(@PathVariable Long id,
                                             @Valid @RequestBody QuestionSaveDTO dto) {
        return questionBankService.updateQuestion(id, dto);
    }

    /**
     * 母题审核状态流转
     */
    @Operation(summary = "母题审核状态流转")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PatchMapping("/{id}/status")
    public QuestionBankItemVO updateQuestionStatus(@PathVariable Long id,
                                                   @Valid @RequestBody ReviewStatusUpdateDTO dto) {
        return questionBankService.updateQuestionStatus(id, dto.getStatus());
    }

    /**
     * 软删除母题
     */
    @Operation(summary = "删除母题")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteQuestion(@PathVariable Long id) {
        questionBankService.deleteQuestion(id);
    }

    /**
     * 分页查询情境题组列表
     */
    @Operation(summary = "分页查询情境题组")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/groups")
    public PageResult<QuestionGroupVO> queryGroups(
            QuestionQueryDTO query,
            @PageableDefault(size = 20, sort = "createTime", direction = Sort.Direction.DESC) Pageable pageable) {
        return questionBankService.queryGroups(query, pageable);
    }

    /**
     * 获取情境题组详情（含子题列表）
     */
    @Operation(summary = "获取情境题组详情")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/groups/{groupId}")
    public QuestionGroupVO getGroup(@PathVariable Long groupId) {
        return questionBankService.getGroup(groupId);
    }

    /**
     * 创建情境题组（含递进子题）
     */
    @Operation(summary = "创建情境题组")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PostMapping("/groups")
    public ResponseEntity<QuestionGroupVO> createGroup(@Valid @RequestBody QuestionGroupSaveDTO dto) {
        QuestionGroupVO created = questionBankService.createGroup(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{groupId}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 更新情境题组
     */
    @Operation(summary = "更新情境题组")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PutMapping("/groups/{groupId}")
    public QuestionGroupVO updateGroup(@PathVariable Long groupId,
                                       @Valid @RequestBody QuestionGroupSaveDTO dto) {
        return questionBankService.updateGroup(groupId, dto);
    }

    /**
     * 查询情境题组被其他活跃试卷引用的情况
     */
    @Operation(summary = "查询情境题组跨试卷引用情况")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/groups/{groupId}/usage")
    public QuestionUsageVO getGroupUsage(
            @PathVariable Long groupId,
            @RequestParam(required = false) Long excludePaperId) {
        return questionBankService.getGroupUsage(groupId, excludePaperId);
    }

    /**
     * 写时复制克隆情境题组（支持同时应用新标题、新开篇材料或某道子问的修改内容）
     */
    @Operation(summary = "克隆情境题组另存为新大题")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PostMapping("/groups/{groupId}/clone")
    public ResponseEntity<QuestionGroupCloneVO> cloneGroup(
            @PathVariable Long groupId,
            @Valid @RequestBody(required = false) QuestionGroupCloneDTO dto) {
        QuestionGroupCloneVO cloned = questionBankService.cloneGroup(groupId, dto);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v2/questions/groups/{groupId}")
                .buildAndExpand(cloned.getGroup().getId())
                .toUri();
        return ResponseEntity.created(location).body(cloned);
    }

    /**
     * 情境题组审核状态流转
     */
    @Operation(summary = "情境题组审核状态流转")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @PatchMapping("/groups/{groupId}/status")
    public QuestionGroupVO updateGroupStatus(@PathVariable Long groupId,
                                             @Valid @RequestBody ReviewStatusUpdateDTO dto) {
        return questionBankService.updateGroupStatus(groupId, dto.getStatus());
    }

    /**
     * 软删除情境题组及其子题
     */
    @Operation(summary = "删除情境题组")
    @PreAuthorize("hasAuthority('" + PermissionCode.BANK_PERSONAL_MANAGE + "')")
    @DeleteMapping("/groups/{groupId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteGroup(@PathVariable Long groupId) {
        questionBankService.deleteGroup(groupId);
    }

}
