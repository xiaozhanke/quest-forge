package com.xiaozhanke.questforge.controller;

import com.xiaozhanke.questforge.model.dto.UserAiCredentialDTO;
import com.xiaozhanke.questforge.model.vo.DeepSeekBalanceVO;
import com.xiaozhanke.questforge.model.vo.UserAiCredentialVO;
import com.xiaozhanke.questforge.service.UserAiCredentialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户 AI 凭证接口
 *
 * @author xiaozhanke
 */
@Tag(name = "user-ai-credentials", description = "用户 AI 凭证管理接口")
@RestController
@PreAuthorize("isAuthenticated()")
@RequestMapping("/api/users/me/ai-credentials")
public class UserAiCredentialController {

    private final UserAiCredentialService userAiCredentialService;

    public UserAiCredentialController(UserAiCredentialService userAiCredentialService) {
        this.userAiCredentialService = userAiCredentialService;
    }

    /**
     * 保存或更新 AI 凭证
     *
     * @param dto 凭证信息
     * @return 保存结果（脱敏）
     */
    @Operation(summary = "保存 AI 凭证", description = "保存或更新当前用户的 DeepSeek API Key")
    @PutMapping
    public UserAiCredentialVO saveCredential(@Validated @RequestBody UserAiCredentialDTO dto) {
        return userAiCredentialService.saveCredential(dto);
    }

    /**
     * 获取凭证信息
     *
     * @return 凭证信息（脱敏）
     */
    @Operation(summary = "获取 AI 凭证", description = "获取当前用户的 DeepSeek API Key")
    @GetMapping
    public UserAiCredentialVO getCredential() {
        return userAiCredentialService.getCredential();
    }

    /**
     * 删除凭证
     */
    @Operation(summary = "删除 AI 凭证", description = "删除当前用户的 DeepSeek API Key")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCredential() {
        userAiCredentialService.deleteCredential();
    }

    /**
     * 查询账户余额
     *
     * @return 余额信息，未配置 API Key 时返回 null
     */
    @Operation(summary = "查询账户余额", description = "查询当前用户的 DeepSeek 账户余额")
    @GetMapping("/balance")
    public DeepSeekBalanceVO getBalance() {
        return userAiCredentialService.getDeepSeekBalance().orElse(null);
    }

}
