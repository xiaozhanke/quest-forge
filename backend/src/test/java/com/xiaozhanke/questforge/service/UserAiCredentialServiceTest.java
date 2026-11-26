package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.constant.enums.AiProvider;
import com.xiaozhanke.questforge.model.dto.UserAiCredentialDTO;
import com.xiaozhanke.questforge.model.entity.UserAiCredential;
import com.xiaozhanke.questforge.model.vo.UserAiCredentialVO;
import com.xiaozhanke.questforge.repository.UserAiCredentialRepository;
import com.xiaozhanke.questforge.security.crypto.AesGcmCryptoService;
import com.xiaozhanke.questforge.util.AuthenticationHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
 * {@link UserAiCredentialService} 加解密与当前用户凭证读取测试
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

    @Mock
    private AesGcmCryptoService aesGcmCryptoService;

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
    void 已登录且已配置凭证时解密并返回明文_API_Key() {
        UserAiCredential credential = new UserAiCredential();
        credential.setApiKey("ENC:v1:cipher-payload");
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("alice"));
        when(userAiCredentialRepository.findByUsernameAndProvider("alice", AiProvider.DEEPSEEK))
                .thenReturn(Optional.of(credential));
        when(aesGcmCryptoService.decrypt("ENC:v1:cipher-payload")).thenReturn("sk-real-key");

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

    @Test
    void 保存凭证时加密落盘并返回脱敏信息() {
        UserAiCredentialDTO dto = new UserAiCredentialDTO();
        dto.setApiKey("sk-1234567890abcdef");
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("alice"));
        when(userAiCredentialRepository.findByUsernameAndProvider("alice", AiProvider.DEEPSEEK))
                .thenReturn(Optional.empty());
        when(aesGcmCryptoService.encrypt("sk-1234567890abcdef")).thenReturn("ENC:v1:encrypted");

        UserAiCredentialVO vo = userAiCredentialService.saveCredential(dto);

        ArgumentCaptor<UserAiCredential> captor = ArgumentCaptor.forClass(UserAiCredential.class);
        verify(userAiCredentialRepository).save(captor.capture());
        assertThat(captor.getValue().getApiKey()).isEqualTo("ENC:v1:encrypted");
        assertThat(vo.getApiKey()).startsWith("sk-1234").endsWith("cdef");
        assertThat(vo.getApiKey()).doesNotContain("567890ab");
    }

    @Test
    void 查询脱敏凭证时先解密再脱敏返回() {
        UserAiCredential credential = new UserAiCredential();
        credential.setApiKey("ENC:v1:cipher-payload");
        when(authenticationHelper.getCurrentUserName()).thenReturn(Optional.of("alice"));
        when(userAiCredentialRepository.findByUsernameAndProvider("alice", AiProvider.DEEPSEEK))
                .thenReturn(Optional.of(credential));
        when(aesGcmCryptoService.decrypt("ENC:v1:cipher-payload")).thenReturn("sk-1234567890abcdef");

        UserAiCredentialVO vo = userAiCredentialService.getCredential();

        assertThat(vo.getApiKey()).startsWith("sk-1234").endsWith("cdef");
        assertThat(vo.getApiKey()).doesNotContain("567890ab");
    }
}
