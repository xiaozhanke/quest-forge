package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.constant.PermissionCode;
import com.xiaozhanke.questforge.constant.enums.Subject;
import com.xiaozhanke.questforge.model.vo.CoreCompetencyVO;
import com.xiaozhanke.questforge.service.CoreCompetencyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 学科核心素养字典接口
 *
 * @author xiaozhanke
 */
@Tag(name = "学科核心素养字典")
@RestController
@RequestMapping("/api/competencies")
@RequiredArgsConstructor
public class CoreCompetencyController {

    private final CoreCompetencyService coreCompetencyService;

    /**
     * 查询学科核心素养字典列表
     */
    @Operation(summary = "获取核心素养字典", description = "按学科筛选或获取全量核心素养字典")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.QUESTION_UPLOAD + "', '"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping
    public List<CoreCompetencyVO> list(@RequestParam(required = false) Subject subject) {
        return coreCompetencyService.list(subject);
    }

}
