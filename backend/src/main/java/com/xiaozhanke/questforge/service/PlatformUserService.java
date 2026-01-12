package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.UserStatus;
import com.xiaozhanke.questforge.exception.DuplicateResourceException;
import com.xiaozhanke.questforge.exception.InvalidOperationException;
import com.xiaozhanke.questforge.exception.ResourceNotFoundException;
import com.xiaozhanke.questforge.model.dto.PlatformUserDTO;
import com.xiaozhanke.questforge.model.entity.PlatformUser;
import com.xiaozhanke.questforge.model.mapper.PlatformUserMapper;
import com.xiaozhanke.questforge.model.request.UpdatePasswordRequest;
import com.xiaozhanke.questforge.model.response.PageResult;
import com.xiaozhanke.questforge.model.vo.PlatformUserVO;
import com.xiaozhanke.questforge.repository.PlatformUserRepository;
import com.xiaozhanke.questforge.util.AuthenticationHelper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 用户服务类
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformUserService {

    private final PlatformUserRepository userRepository;
    private final PlatformUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationHelper authenticationHelper;

    /**
     * 创建用户
     *
     * @param dto 创建参数
     * @return 保存的用户信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformUserVO createUser(PlatformUserDTO dto) {
        String username = dto.getUsername();
        userRepository.findByUsername(username).ifPresent(user -> {
            log.warn("创建用户失败，用户名已存在: [username={}]", username);
            throw new DuplicateResourceException("该用户名已被占用");
        });
        PlatformUser user = userMapper.dtoToEntity(dto);
        user.setPassword(passwordEncoder.encode(dto.getPassword()));
        PlatformUser saved = userRepository.save(user);
        log.info("创建用户成功: [userId={}, username={}, roles={}]", saved.getId(), saved.getUsername(), saved.getRoles());
        return userMapper.entityToVo(saved);
    }

    /**
     * 分页查询用户列表
     *
     * @param searchKey 搜索关键词
     * @param pageable  分页参数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<PlatformUserVO> queryPage(String searchKey, Pageable pageable) {
        Specification<PlatformUser> specification = buildSpecification(searchKey);
        Page<PlatformUser> page = userRepository.findAll(specification, pageable);
        List<PlatformUserVO> userList = userMapper.entityListToVoList(page.getContent());
        return new PageResult<>(userList, pageable, page.getTotalElements());
    }

    /**
     * 查询用户
     *
     * @param id 用户 ID
     * @return 用户信息
     */
    @Transactional(readOnly = true)
    public PlatformUserVO queryUser(Long id) {
        PlatformUser user = getUser(id);
        return userMapper.entityToVo(user);
    }

    /**
     * 根据用户名查询用户
     *
     * @param username 用户名
     * @return 用户信息
     */
    @Transactional(readOnly = true)
    public PlatformUserVO queryUserByUsername(String username) {
        return userRepository.findByUsername(username)
                .map(userMapper::entityToVo)
                .orElseThrow(() -> {
                    log.warn("根据用户名查询用户失败: [username={}]", username);
                    return new ResourceNotFoundException("用户不存在或已被删除");
                });
    }

    /**
     * 通过用户 ID 更新用户
     *
     * @param id  用户 ID
     * @param dto 更新参数
     * @return 更新后的用户信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformUserVO updateUserById(Long id, PlatformUserDTO dto) {
        PlatformUser user = getUser(id);
        log.info("管理员更新用户信息: [userId={}, username={}]", id, user.getUsername());
        return updateUser(dto, user);
    }

    /**
     * 删除用户
     *
     * @param id 用户 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        PlatformUser user = getUser(id);
        String deleteUserName = user.getUsername();
        String currentUserName = authenticationHelper.getCurrentUserName().orElse("system");
        if ("admin".equals(deleteUserName)) {
            log.warn("非法删除操作，尝试删除管理员: [operator={}, userId={}]", currentUserName, id);
            throw new InvalidOperationException("不能删除管理员用户");
        }
        if (currentUserName.equals(deleteUserName)) {
            log.warn("非法删除操作，尝试删除自己: [operator={}]", currentUserName);
            throw new InvalidOperationException("不能删除当前登录用户");
        }
        userRepository.delete(user);
        log.info("删除用户成功: [operator={}, userId={}, username={}]", currentUserName, id, deleteUserName);
    }

    /**
     * 批量删除用户
     *
     * @param ids 用户 ID 列表
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteUsers(List<Long> ids) {
        List<PlatformUser> users = userRepository.findAllById(ids);
        String currentUserName = authenticationHelper.getCurrentUserName().orElse("system");
        for (PlatformUser user : users) {
            if ("admin".equals(user.getUsername())) {
                log.warn("批量删除被拒绝，包含管理员: [operator={}]", currentUserName);
                throw new InvalidOperationException("不能删除管理员用户");
            }
            if (currentUserName.equals(user.getUsername())) {
                log.warn("批量删除被拒绝，包含当前用户: [operator={}]", currentUserName);
                throw new InvalidOperationException("不能删除当前登录用户");
            }
        }
        userRepository.deleteAll(users);
        log.info("批量删除用户成功: [operator={}, count={}, ids={}]", currentUserName, users.size(), ids);
    }

    /**
     * 获取用户
     *
     * @param id 用户 ID
     * @return 用户
     */
    private PlatformUser getUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> {
                    log.warn("查询用户失败，ID 不存在: [userId={}]", id);
                    return new ResourceNotFoundException("用户不存在或已被删除");
                });
    }

    /**
     * 更新用户
     *
     * @param dto  更新参数
     * @param user 用户实体
     * @return 更新后的用户信息
     */
    private PlatformUserVO updateUser(PlatformUserDTO dto, PlatformUser user) {
        String username = dto.getUsername();
        if (!user.getUsername().equals(username)) {
            userRepository.findByUsername(username).ifPresent(exist -> {
                log.warn("更新用户失败，用户名已存在: [userId={}, newUsername={}]", user.getId(), username);
                throw new DuplicateResourceException("该用户名已被占用");
            });
        }
        String password = user.getPassword();
        userMapper.replaceEntityFromDto(dto, user);
        user.setPassword(password);
        PlatformUser updated = userRepository.save(user);
        return userMapper.entityToVo(updated);
    }

    /**
     * 构建复杂查询参数
     *
     * @param searchKey 搜索关键词
     * @return 复杂查询参数
     */
    private Specification<PlatformUser> buildSpecification(String searchKey) {
        return (root, query, criteriaBuilder) -> {
            if (!StringUtils.hasText(searchKey)) {
                return null;
            }
            List<Predicate> predicateList = new ArrayList<>();
            String likePattern = "%" + searchKey + "%";

            predicateList.add(criteriaBuilder.like(root.get("username"), likePattern));
            predicateList.add(criteriaBuilder.like(root.get("nickname"), likePattern));
            predicateList.add(criteriaBuilder.like(root.get("email"), likePattern));
            predicateList.add(criteriaBuilder.like(root.get("phone"), likePattern));

            // 如果是数字，尝试匹配 ID
            if (searchKey.matches("^\\d+$")) {
                try {
                    long id = Long.parseLong(searchKey);
                    predicateList.add(criteriaBuilder.equal(root.get("id"), id));
                } catch (NumberFormatException ignored) {
                    // 忽略转换异常
                }
            }

            return criteriaBuilder.or(predicateList.toArray(new Predicate[0]));
        };
    }

    /**
     * 更新当前用户信息
     *
     * @param dto 更新参数
     * @return 保存后的用户信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformUserVO updateCurrentUserProfile(PlatformUserDTO dto) {
        String currentUserName = authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("用户未认证"));
        PlatformUser user = userRepository.findByUsername(currentUserName)
                .orElseThrow(() -> {
                    log.error("严重数据一致性错误: 当前登录用户在库中不存在 [username={}]", currentUserName);
                    return new ResourceNotFoundException("当前账号状态异常，请重新登录");
                });
        log.info("用户自助更新信息: [username={}]", currentUserName);
        return updateUser(dto, user);
    }

    /**
     * 更新当前用户密码
     *
     * @param params 修改密码参数
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateCurrentUserPassword(UpdatePasswordRequest params) {
        String currentUserName = authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("用户未认证"));

        // 获取当前用户
        PlatformUser user = userRepository.findByUsername(currentUserName)
                .orElseThrow(() -> new ResourceNotFoundException("当前账号状态异常，请重新登录"));

        // 验证旧密码
        if (!passwordEncoder.matches(params.getOldPassword(), user.getPassword())) {
            log.warn("修改密码失败，旧密码错误: [username={}]", currentUserName);
            throw new InvalidOperationException("旧密码输入错误");
        }

        // 确保新密码和确认密码一致
        if (!params.getNewPassword().equals(params.getConfirmPassword())) {
            throw new InvalidOperationException("新密码与确认密码不匹配");
        }

        // 更新密码
        user.setPassword(passwordEncoder.encode(params.getNewPassword()));

        userRepository.save(user);
        log.info("用户密码修改成功: [username={}]", currentUserName);
    }

    /**
     * 记录登录失败
     *
     * @param username 用户名
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordLoginFailure(String username) {
        userRepository.findByUsername(username).ifPresent(user -> {
            int attempts = user.getFailedLoginAttempts() == null ? 0 : user.getFailedLoginAttempts();
            user.setFailedLoginAttempts(attempts + 1);
            log.warn("用户登录失败记录: [username={}, failedLoginAttempts={}]", username, user.getFailedLoginAttempts());
            if (user.getFailedLoginAttempts() >= 5) {
                user.setStatus(UserStatus.LOCKED);
                user.setLockExpireTime(LocalDateTime.now().plusMinutes(30));
                log.warn("用户触发安全锁定机制: [username={}, lockTime=30m]", username);
            }
            userRepository.save(user);
        });
    }

    /**
     * 记录登录成功
     *
     * @param username 用户名
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordLoginSuccess(String username) {
        userRepository.findByUsername(username).ifPresent(user -> {
            if (user.getFailedLoginAttempts() > 0 || user.getStatus() == UserStatus.LOCKED) {
                log.info("用户登录成功，状态重置: [username={}, failedLoginAttempts={}]", username, user.getFailedLoginAttempts());
            }
            user.setFailedLoginAttempts(0);
            user.setLockExpireTime(null);
            user.setLastLoginTime(LocalDateTime.now());
            // 如果是锁定状态但已过期（通过了校验），则重置为正常
            if (user.getStatus() == UserStatus.LOCKED) {
                user.setStatus(UserStatus.ENABLED);
            }
            userRepository.save(user);
        });
    }

    /**
     * 重置用户密码（管理员）
     *
     * @param userId      用户 ID
     * @param newPassword 新密码
     */
    @Transactional
    public void resetPassword(Long userId, String newPassword) {
        PlatformUser user = getUser(userId);
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setFailedLoginAttempts(0);
        user.setLockExpireTime(null);
        // 解锁用户
        if (user.getStatus() == UserStatus.LOCKED) {
            user.setStatus(UserStatus.ENABLED);
        }
        userRepository.save(user);
        String currentUsername = authenticationHelper.getCurrentUserName().orElse("system");
        log.info("管理员重置用户密码: [operator={}, userId={}, username={}]", currentUsername, userId, user.getUsername());
    }

}
