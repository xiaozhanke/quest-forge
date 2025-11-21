package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.model.dto.PlatformRoleDTO;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.validation.ValidationGroups;
import com.xiaozhanke.questforge.model.vo.PlatformRoleVO;
import com.xiaozhanke.questforge.service.PlatformRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * 角色信息接口
 *
 * @author xiaozhanke
 */
@Tag(name = "roles", description = "角色信息接口")
@RestController
@RequestMapping("/api/roles")
public class PlatformRoleController {

    private final PlatformRoleService systemRoleService;

    public PlatformRoleController(PlatformRoleService systemRoleService) {
        this.systemRoleService = systemRoleService;
    }

    /**
     * 创建角色
     *
     * @param dto 创建参数
     * @return 保存后的角色信息
     */
    @Operation(summary = "创建角色", description = "创建角色")
    @PostMapping
    public ResponseEntity<PlatformRoleVO> addRole(@Validated(ValidationGroups.Create.class)
                                                  @RequestBody PlatformRoleDTO dto) {
        PlatformRoleVO createdRecord = systemRoleService.createRole(dto);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(createdRecord.getId()).toUri();
        return ResponseEntity.created(location).body(createdRecord);
    }

    /**
     * 分页查询角色列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Operation(summary = "查询角色列表", description = "分页查询角色列表")
    @GetMapping("/page")
    public PageResult<PlatformRoleVO> queryPage(@Validated(ValidationGroups.Query.class) PlatformRoleDTO dto,
                                                @Parameter(
                                                        description = "分页参数",
                                                        example = "{\"page\": 0, \"size\": 20, \"sort\": " +
                                                                "\"updateTime,desc\"}"
                                                )
                                                @PageableDefault(
                                                        size = 20,
                                                        sort = "updateTime",
                                                        direction = Sort.Direction.DESC
                                                ) Pageable pageable) {
        return systemRoleService.queryPage(dto, pageable);
    }

    /**
     * 查询角色列表
     *
     * @param dto 查询参数
     * @return 角色列表
     */
    @Operation(summary = "查询角色列表", description = "查询角色列表")
    @GetMapping("/list")
    public List<PlatformRoleVO> queryList(@Validated(ValidationGroups.Query.class) PlatformRoleDTO dto) {
        return systemRoleService.queryList(dto);
    }

    /**
     * 获取角色
     *
     * @param id 角色 Id
     * @return 角色信息
     */
    @Operation(summary = "获取角色", description = "根据 Id 获取角色")
    @GetMapping("/{id}")
    public PlatformRoleVO getRole(@Parameter(description = "角色 Id", required = true) @PathVariable Long id) {
        return systemRoleService.queryRole(id);
    }

    /**
     * 更新角色
     *
     * @param id  角色 Id
     * @param dto 更新参数
     * @return 更新后的角色信息
     */
    @Operation(summary = "更新角色", description = "更新角色")
    @PutMapping("/{id}")
    public PlatformRoleVO updateRole(@Parameter(description = "角色 Id", required = true) @PathVariable Long id,
                                     @Validated(ValidationGroups.Update.class) @RequestBody PlatformRoleDTO dto) {
        return systemRoleService.updateRole(id, dto);
    }

    /**
     * 删除角色
     *
     * @param id 角色 Id
     */
    @Operation(summary = "删除角色", description = "删除角色")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRole(@Parameter(description = "角色 Id", required = true) @PathVariable Long id) {
        systemRoleService.deleteRole(id);
    }

}
