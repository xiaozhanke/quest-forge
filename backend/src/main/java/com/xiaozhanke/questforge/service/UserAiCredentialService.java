package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.AiProvider;
import com.xiaozhanke.questforge.model.dto.UserAiCredentialDTO;
import com.xiaozhanke.questforge.model.entity.UserAiCredential;
import com.xiaozhanke.questforge.model.vo.DeepSeekBalanceVO;
import com.xiaozhanke.questforge.model.vo.UserAiCredentialVO;
import com.xiaozhanke.questforge.repository.UserAiCredentialRepository;
import com.xiaozhanke.questforge.security.crypto.AesGcmCryptoService;
import com.xiaozhanke.questforge.util.AuthenticationHelper;
import com.xiaozhanke.questforge.util.MaskUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * 用户 AI 凭证服务
 *
 * @author xiaozhanke
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAiCredentialService {

    /**
     * 当前默认服务商
     */
    private static final AiProvider DEFAULT_PROVIDER = AiProvider.DEEPSEEK;

    private final UserAiCredentialRepository userAiCredentialRepository;
    private final AuthenticationHelper authenticationHelper;
    private final DeepSeekClient deepSeekClient;
    private final AesGcmCryptoService aesGcmCryptoService;

    /**
     * 保存或更新用户 AI 凭证
     *
     * @param dto 凭证信息
     * @return 保存结果
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAiCredentialVO saveCredential(UserAiCredentialDTO dto) {
        String currentUsername = getCurrentUsername();
        String encryptedApiKey = aesGcmCryptoService.encrypt(dto.getApiKey());

        // 查找是否已存在
        Optional<UserAiCredential> existing = userAiCredentialRepository
                .findByUsernameAndProvider(currentUsername, DEFAULT_PROVIDER);

        UserAiCredential credential;
        if (existing.isPresent()) {
            // 更新
            credential = existing.get();
            credential.setApiKey(encryptedApiKey);
            log.info("更新用户 AI 凭证: [username={}]", currentUsername);
        } else {
            // 新建
            credential = new UserAiCredential();
            credential.setUsername(currentUsername);
            credential.setProvider(DEFAULT_PROVIDER);
            credential.setApiKey(encryptedApiKey);
            log.info("创建用户 AI 凭证: [username={}]", currentUsername);
        }

        userAiCredentialRepository.save(credential);

        return new UserAiCredentialVO(
                MaskUtils.maskApiKey(dto.getApiKey())
        );
    }

    /**
     * 获取用户凭证信息（脱敏）
     *
     * @return 凭证信息
     */
    @Transactional(readOnly = true)
    public UserAiCredentialVO getCredential() {
        String currentUsername = getCurrentUsername();

        Optional<UserAiCredential> credential = userAiCredentialRepository
                .findByUsernameAndProvider(currentUsername, DEFAULT_PROVIDER);

        return credential.map(userAiCredential -> new UserAiCredentialVO(
                MaskUtils.maskApiKey(aesGcmCryptoService.decrypt(userAiCredential.getApiKey()))
        )).orElseGet(() -> new UserAiCredentialVO(null));
    }

    /**
     * 获取用户的完整 API Key（仅在内存中使用）
     *
     * @param username 用户名
     * @return API Key，未配置则返回空
     */
    @Transactional(readOnly = true)
    public Optional<String> getApiKey(String username) {
        return userAiCredentialRepository
                .findByUsernameAndProvider(username, DEFAULT_PROVIDER)
                .map(credential -> aesGcmCryptoService.decrypt(credential.getApiKey()));
    }

    /**
     * 获取当前登录用户的 API Key
     *
     * <p>未登录或当前请求无安全上下文时返回 {@link Optional#empty()}；
     * 其它持久层异常会向上传播以便排障。</p>
     *
     * @return 当前用户的 API Key，未登录或未配置时为空
     */
    @Transactional(readOnly = true)
    public Optional<String> getCurrentUserApiKey() {
        Optional<String> currentUsername = authenticationHelper.getCurrentUserName();
        if (currentUsername.isEmpty()) {
            log.warn("获取当前用户 API Key 失败：未登录或登录已过期");
            return Optional.empty();
        }
        return getApiKey(currentUsername.get());
    }

    /**
     * 删除用户凭证
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteCredential() {
        String currentUsername = getCurrentUsername();
        userAiCredentialRepository.deleteByUsernameAndProvider(currentUsername, DEFAULT_PROVIDER);
        log.info("删除用户 AI 凭证: [username={}]", currentUsername);
    }

    /**
     * 查询 DeepSeek 账户余额
     *
     * @return 余额信息
     */
    @Transactional(readOnly = true)
    public Optional<DeepSeekBalanceVO> getDeepSeekBalance() {
        String currentUsername = getCurrentUsername();

        Optional<String> apiKey = getApiKey(currentUsername);
        if (apiKey.isEmpty()) {
            log.warn("用户未配置 DeepSeek API Key: [username={}]", currentUsername);
            return Optional.empty();
        }

        return deepSeekClient.getBalance(apiKey.get());
    }

    /**
     * 获取当前登录用户名
     */
    private String getCurrentUsername() {
        return authenticationHelper.getCurrentUserName()
                .orElseThrow(() -> new IllegalStateException("未登录或登录已过期"));
    }

}
