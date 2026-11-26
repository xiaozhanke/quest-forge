package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.constant.enums.ModuleType;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.dto.KnowledgePointDTO;
import com.xiaozhanke.questforge.model.vo.KnowledgePointTreeVO;
import com.xiaozhanke.questforge.service.KnowledgePointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * 知识点树形结构管理接口
 *
 * @author xiaozhanke
 */
@Tag(name = "知识点管理")
@RestController
@RequestMapping("/api/knowledge-points")
@RequiredArgsConstructor
public class KnowledgePointController {

    private final KnowledgePointService knowledgePointService;

    /**
     * 查询知识点树形结构
     */
    @Operation(summary = "获取知识点树", description = "按学科及可选课程模块获取树形知识点目录")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/tree")
    public List<KnowledgePointTreeVO> getTree(
            @RequestParam(required = false) Subject subject,
            @RequestParam(required = false) ModuleType moduleType) {
        return knowledgePointService.getTree(subject, moduleType);
    }

    /**
     * 创建知识点节点
     */
    @Operation(summary = "创建知识点")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.USER_MANAGE + "')")
    @PostMapping
    public ResponseEntity<KnowledgePointTreeVO> createKnowledgePoint(@Valid @RequestBody KnowledgePointDTO dto) {
        KnowledgePointTreeVO created = knowledgePointService.createKnowledgePoint(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.getId())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * 更新知识点节点
     */
    @Operation(summary = "更新知识点")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.USER_MANAGE + "')")
    @PutMapping("/{id}")
    public KnowledgePointTreeVO updateKnowledgePoint(@PathVariable Long id,
                                                     @Valid @RequestBody KnowledgePointDTO dto) {
        return knowledgePointService.updateKnowledgePoint(id, dto);
    }

    /**
     * 软删除知识点节点
     */
    @Operation(summary = "删除知识点")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.USER_MANAGE + "')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteKnowledgePoint(@PathVariable Long id) {
        knowledgePointService.deleteKnowledgePoint(id);
    }

}
