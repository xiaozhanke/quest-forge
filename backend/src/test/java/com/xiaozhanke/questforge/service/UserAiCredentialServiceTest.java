package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.AiProvider;
import com.xiaozhanke.questforge.model.entity.UserAiCredential;
import com.xiaozhanke.questforge.repository.UserAiCredentialRepository;
import com.xiaozhanke.questforge.util.AuthenticationHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserAiCredentialService#getCurrentUserApiKey()} 的行为测试
 *
 * @author xiaozhanke
 */
@ExtendWith(MockitoExtension.class)
class UserAiCredentialServiceTest {

    @Mock
    private UserAiCredentialRepository userAiCredentialRepository;

    @Mock
    private AuthenticationHelper authenticationHelper;

    @Mock
    private DeepSeekClient deepSeekClient;

    @InjectMocks
    private UserAiCredentialService userAiCredentialService;

    @Test
    void 未登录时返回空且不查询持久层() {
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.empty());

        Optional<String> result = userAiCredentialService.getCurrentUserApiKey();

        assertThat(result).isEmpty();
        verify(userAiCredentialRepository, never()).findByUsernameAndProvider(eq("admin"), eq(AiProvider.DEEPSEEK));
    }

    @Test
    void 已登录且已配置凭证时返回_API_Key() {
        UserAiCredential credential = new UserAiCredential();
        credential.setApiKey("sk-real-key");
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("alice"));
        when(userAiCredentialRepository.findByUsernameAndProvider("alice", AiProvider.DEEPSEEK))
                .thenReturn(Optional.of(credential));

        Optional<String> result = userAiCredentialService.getCurrentUserApiKey();

        assertThat(result).contains("sk-real-key");
    }

    @Test
    void 已登录但未配置凭证时返回空() {
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("alice"));
        when(userAiCredentialRepository.findByUsernameAndProvider("alice", AiProvider.DEEPSEEK))
                .thenReturn(Optional.empty());

        Optional<String> result = userAiCredentialService.getCurrentUserApiKey();

        assertThat(result).isEmpty();
    }
}
