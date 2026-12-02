package com.xiaozhanke.questforge.exception;

import lombok.Getter;

/**
 * LLM 客户端调用异常，封装 HTTP 状态码与友好中文提示信息。
 *
 * @author xiaozhanke
 */
@Getter
public class LlmClientException extends RuntimeException {

    /**
     * 关联的 HTTP 状态码（网络或超时等非 HTTP 响应异常使用约定的状态码，如 504）
     */
    private final int statusCode;

    /**
     * 面向用户与日志的友好中文提示
     */
    private final String friendlyMessage;

    /**
     * 构造 LLM 调用异常
     *
     * @param statusCode      HTTP 状态码
     * @param friendlyMessage 友好中文提示
     */
    public LlmClientException(int statusCode, String friendlyMessage) {
        super(friendlyMessage);
        this.statusCode = statusCode;
        this.friendlyMessage = friendlyMessage;
    }

    /**
     * 构造包含底层原因的 LLM 调用异常
     *
     * @param statusCode      HTTP 状态码
     * @param friendlyMessage 友好中文提示
     * @param cause           底层异常
     */
    public LlmClientException(int statusCode, String friendlyMessage, Throwable cause) {
        super(friendlyMessage, cause);
        this.statusCode = statusCode;
        this.friendlyMessage = friendlyMessage;
    }

    /**
     * 根据 HTTP 状态码构造标准化的异常对象
     *
     * @param statusCode HTTP 状态码
     * @param cause      底层异常，可为 null
     * @return 映射后的异常实例
     */
    public static LlmClientException fromHttpStatus(int statusCode, Throwable cause) {
        String message = resolveFriendlyMessage(statusCode);
        return cause == null
                ? new LlmClientException(statusCode, message)
                : new LlmClientException(statusCode, message, cause);
    }

    /**
     * 判断该状态码对应的失败是否属于可轻量重试的临时故障（429 限流或 5xx 服务端异常）
     *
     * @param statusCode HTTP 状态码
     * @return true 表示允许重试
     */
    public static boolean isRetryableStatus(int statusCode) {
        return statusCode == 429 || (statusCode >= 500 && statusCode < 600);
    }

    /**
     * 将 HTTP 状态码映射为友好中文提示
     *
     * @param statusCode HTTP 状态码
     * @return 中文错误描述
     */
    public static String resolveFriendlyMessage(int statusCode) {
        if (statusCode == 401) {
            return "API Key 无效或认证失败（401），请检查模型凭证配置。";
        }
        if (statusCode == 402) {
            return "模型账户余额不足（402），请充值后再试。";
        }
        if (statusCode == 429) {
            return "模型请求频率或配额超限（429），请稍后重试。";
        }
        if (statusCode >= 500 && statusCode < 600) {
            return "模型服务暂时不可用（" + statusCode + "），请稍后重试。";
        }
        return "模型请求失败，状态码：" + statusCode;
    }
}
