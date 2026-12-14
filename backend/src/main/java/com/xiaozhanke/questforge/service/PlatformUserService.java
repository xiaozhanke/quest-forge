package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.enums.UserRole;
import com.xiaozhanke.questforge.enums.UserStatus;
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
import com.xiaozhanke.questforge.security.user.UserAuthorityCacheService;
import com.xiaozhanke.questforge.service.notification.NotificationSseBroker;
import com.xiaozhanke.questforge.security.user.AuthenticationHelper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 用户服务类
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlatformUserService {

    private static final int MAX_FAILED_LOGIN_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(30);

    private final PlatformUserRepository userRepository;
    private final PlatformUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationHelper authenticationHelper;
    private final ObjectProvider<FindByIndexNameSessionRepository<? extends Session>> sessionRepositoryProvider;
    private final ObjectProvider<NotificationSseBroker> notificationSseBrokerProvider;
    private final UserAuthorityCacheService userAuthorityCacheService;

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
     * 登录成功时原子重置失败计数并记录最后登录时间
     *
     * @param username 用户名
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordLoginSuccess(String username) {
        userRepository.resetFailedLoginAttempts(username, LocalDateTime.now());
        userAuthorityCacheService.evictUserAuthorities(username);
    }

    /**
     * 密码错误时原子递增失败计数（连续 5 次触发锁定 30 分钟）
     *
     * @param username 用户名
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordLoginFailure(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        userRepository.incrementFailedLoginAttempts(
                username.trim(),
                now,
                now.plus(LOCK_DURATION),
                MAX_FAILED_LOGIN_ATTEMPTS
        );
    }

    /**
     * 通过用户 ID 更新用户；若停用/锁定用户、修改角色或修改用户名，实时踢出活跃会话
     *
     * @param id  用户 ID
     * @param dto 更新参数
     * @return 更新后的用户信息
     */
    @Transactional(rollbackFor = Exception.class)
    public PlatformUserVO updateUserById(Long id, PlatformUserDTO dto) {
        PlatformUser user = getUser(id);
        String previousUsername = user.getUsername();
        UserStatus previousStatus = user.getStatus();
        Set<UserRole> previousRoles = user.getRoles() != null ? Set.copyOf(user.getRoles()) : Set.of();

        log.info("管理员更新用户信息: [userId={}, username={}]", id, previousUsername);
        PlatformUserVO updatedVo = updateUser(dto, user);
        evictIfAccessChanged(previousUsername, previousStatus, previousRoles, user);
        return updatedVo;
    }

    /**
     * 删除用户并实时清理其活跃会话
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
        userAuthorityCacheService.evictUserAuthorities(deleteUserName);
        evictUserSessions(deleteUserName);
        log.info("删除用户成功: [operator={}, userId={}, username={}]", currentUserName, id, deleteUserName);
    }

    /**
     * 批量删除用户并实时清理被删用户的活跃会话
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
        List<String> deletedUsernames = users.stream().map(PlatformUser::getUsername).toList();
        userRepository.deleteAll(users);
        deletedUsernames.forEach(name -> {
            userAuthorityCacheService.evictUserAuthorities(name);
            evictUserSessions(name);
        });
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
     * 用户访问权限变更后的缓存与会话联动清理：
     * 角色、状态、用户名任一变化时驱逐 Caffeine 权限缓存；停用、锁定、状态变更或改名时同步踢出活跃会话。
     */
    private void evictIfAccessChanged(String previousUsername,
                                      UserStatus previousStatus,
                                      Set<UserRole> previousRoles,
                                      PlatformUser updatedUser) {
        Set<UserRole> currentRoles = updatedUser.getRoles() != null
                ? Set.copyOf(updatedUser.getRoles())
                : Set.of();
        boolean statusRestricted = updatedUser.getStatus() == UserStatus.DISABLED
                || updatedUser.getStatus() == UserStatus.LOCKED;
        boolean statusChanged = !Objects.equals(previousStatus, updatedUser.getStatus());
        boolean rolesChanged = !Objects.equals(previousRoles, currentRoles);
        boolean usernameChanged = !Objects.equals(previousUsername, updatedUser.getUsername());
        if (statusRestricted || statusChanged || rolesChanged || usernameChanged) {
            userAuthorityCacheService.evictUserAuthorities(previousUsername);
            if (usernameChanged) {
                userAuthorityCacheService.evictUserAuthorities(updatedUser.getUsername());
            }
        }
        // 仅修改角色时只清 Caffeine 权限缓存，不踢在线会话；停用/锁定/状态变更/修改用户名时同步销毁会话
        if (statusRestricted || statusChanged || usernameChanged) {
            evictUserSessions(previousUsername);
            if (usernameChanged) {
                evictUserSessions(updatedUser.getUsername());
            }
        }
    }

    /**
     * 按用户名实时清理活跃的 Spring Session 记录，确保停用、锁定、改权与重置密码立即生效
     *
     * @param username 用户名
     */
    public void evictUserSessions(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        NotificationSseBroker sseBroker = notificationSseBrokerProvider.getIfAvailable();
        if (sseBroker != null) {
            sseBroker.closeUserConnections(username);
        }
        FindByIndexNameSessionRepository<? extends Session> sessionRepository =
                sessionRepositoryProvider.getIfAvailable();
        if (sessionRepository == null) {
            return;
        }
        Map<String, ? extends Session> sessions = sessionRepository.findByPrincipalName(username);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }
        sessions.keySet().forEach(sessionRepository::deleteById);
        log.info("已实时清理用户活跃会话: [username={}, count={}]", username, sessions.size());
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
     * 重置用户密码（管理员）并实时踢出其活跃会话
     *
     * @param userId      用户 ID
     * @param newPassword 新密码
     */
    @Transactional(rollbackFor = Exception.class)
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
        userAuthorityCacheService.evictUserAuthorities(user.getUsername());
        evictUserSessions(user.getUsername());
        String currentUsername = authenticationHelper.getCurrentUserName().orElse("system");
        log.info("管理员重置用户密码: [operator={}, userId={}, username={}]", currentUsername, userId, user.getUsername());
    }

}
