package com.xiaozhanke.questforge.blueprint;

import com.xiaozhanke.questforge.constant.PermissionCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 多维细目表与组卷蓝图引擎接口
 *
 * @author xiaozhanke
 */
@Tag(name = "蓝图与多维细目表")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BlueprintController {

    private final SpecificationTableService specificationTableService;

    /**
     * 获取上海标准考试蓝图预设模板列表
     *
     * @return 蓝图模板列表
     */
    @Operation(summary = "获取预设蓝图模板列表")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/blueprints/templates")
    public List<BlueprintTemplateVO> listTemplates() {
        return specificationTableService.listTemplates();
    }

    /**
     * 为指定试卷绑定或更新多维细目表蓝图配置
     *
     * @param id  试卷 ID
     * @param dto 蓝图配置参数
     * @return 更新后实时计算的整卷多维细目表
     */
    @Operation(summary = "绑定或更新试卷蓝图配置")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @PutMapping("/papers/{id}/blueprint")
    public SpecificationTableVO bindBlueprint(@PathVariable Long id,
                                              @Valid @RequestBody BlueprintConfigDTO dto) {
        return specificationTableService.bindBlueprint(id, dto);
    }

    /**
     * 实时计算指定试卷的多维细目表与合规告警
     *
     * @param id 试卷 ID
     * @return 多维细目表视图
     */
    @Operation(summary = "实时计算试卷多维细目表")
    @PreAuthorize("hasAnyAuthority('"
            + PermissionCode.BANK_PUBLIC_ACCESS + "', '"
            + PermissionCode.BANK_PERSONAL_MANAGE + "', '"
            + PermissionCode.PAPER_GENERATE + "')")
    @GetMapping("/papers/{id}/specification")
    public SpecificationTableVO getSpecification(@PathVariable Long id) {
        return specificationTableService.computeSpecification(id);
    }

}
