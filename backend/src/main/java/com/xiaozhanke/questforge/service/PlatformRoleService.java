package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.exception.DuplicateResourceException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.PlatformRoleDTO;
import com.xiaozhanke.questforge.model.entity.PlatformRole;
import com.xiaozhanke.questforge.model.mapper.PlatformRoleMapper;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PlatformRoleVO;
import com.xiaozhanke.questforge.repository.PlatformRoleRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * 平台角色服务类
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
public class PlatformRoleService {

    private final PlatformRoleRepository roleRepository;
    private final PlatformRoleMapper roleMapper;

    public PlatformRoleService(PlatformRoleRepository roleRepository, PlatformRoleMapper roleMapper) {
        this.roleRepository = roleRepository;
        this.roleMapper = roleMapper;
    }

    /**
     * 创建角色
     *
     * @param dto 角色数据传输对象
     * @return 保存后的角色信息
     */
    @Transactional
    public PlatformRoleVO createRole(PlatformRoleDTO dto) {
        String roleCode = dto.getCode();
        roleRepository.findByCode(roleCode).ifPresent(user -> {
            throw new DuplicateResourceException(String.format("角色 [%s] 已存在", roleCode));
        });
        PlatformRole entity = roleMapper.dtoToEntity(dto);
        PlatformRole saved = roleRepository.save(entity);
        return roleMapper.entityToVo(saved);
    }

    /**
     * 分页查询角色列表
     *
     * @param dto      查询参数
     * @param pageable 分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<PlatformRoleVO> queryPage(PlatformRoleDTO dto, Pageable pageable) {
        Specification<PlatformRole> specification = buildSpecification(dto);
        Page<PlatformRole> page = roleRepository.findAll(specification, pageable);
        List<PlatformRoleVO> roleList = roleMapper.entityListToVoList(page.getContent());
        return new PageResult<>(roleList, pageable, page.getTotalElements());
    }

    /**
     * 查询角色列表
     *
     * @param dto 查询参数
     * @return 角色列表
     */
    @Transactional(readOnly = true)
    public List<PlatformRoleVO> queryList(PlatformRoleDTO dto) {
        Specification<PlatformRole> specification = buildSpecification(dto);
        return roleMapper.entityListToVoList(roleRepository.findAll(specification));
    }

    /**
     * 查询角色
     *
     * @param id 角色 Id
     * @return 角色信息
     */
    @Transactional(readOnly = true)
    public PlatformRoleVO queryRole(Long id) {
        PlatformRole role = getRole(id);
        return roleMapper.entityToVo(role);
    }

    /**
     * 更新角色
     *
     * @param id  角色 Id
     * @param dto 角色参数
     * @return 更新后的角色信息
     */
    @Transactional
    public PlatformRoleVO updateRole(Long id, PlatformRoleDTO dto) {
        PlatformRole role = getRole(id);
        String roleCode = dto.getCode();
        if (!role.getCode().equals(roleCode)) {
            roleRepository.findByCode(roleCode).ifPresent(exist -> {
                throw new DuplicateResourceException(String.format("角色 [%s] 已存在", roleCode));
            });
        }
        roleMapper.replaceEntityFromDto(dto, role);
        PlatformRole updated = roleRepository.save(role);
        return roleMapper.entityToVo(updated);
    }

    /**
     * 删除角色
     *
     * @param id 角色 Id
     */
    @Transactional
    public void deleteRole(Long id) {
        PlatformRole role = getRole(id);
        // 清除用户关联
        role.getUsers().clear();
        roleRepository.save(role);
        roleRepository.delete(role);
    }

    /**
     * 获取角色
     *
     * @param id 角色 Id
     * @return 角色
     */
    private PlatformRole getRole(Long id) {
        return roleRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("角色不存在"));
    }

    /**
     * 构建复杂查询参数
     *
     * @param params 查询参数
     * @return 复杂查询参数
     */
    private Specification<PlatformRole> buildSpecification(PlatformRoleDTO params) {
        return (root, query, criteriaBuilder) -> {
            List<Predicate> predicateList = new ArrayList<>();

            if (params.getId() != null) {
                predicateList.add(criteriaBuilder.equal(root.get("id"), params.getId()));
            }

            if (StringUtils.hasText(params.getCode())) {
                predicateList.add(criteriaBuilder.like(root.get("code"), "%" + params.getCode() + "%"));
            }

            if (StringUtils.hasText(params.getName())) {
                predicateList.add(criteriaBuilder.like(root.get("name"), "%" + params.getName() + "%"));
            }

            if (StringUtils.hasText(params.getDescription())) {
                predicateList.add(criteriaBuilder.like(root.get("description"), "%" + params.getDescription() + "%"));
            }

            return criteriaBuilder.and(predicateList.toArray(new Predicate[0]));
        };
    }

}
