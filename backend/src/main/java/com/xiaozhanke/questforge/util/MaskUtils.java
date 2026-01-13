package com.xiaozhanke.questforge.util;

import org.springframework.util.StringUtils;

/**
 * 字符串脱敏工具类
 *
 * @author xiaozhanke
 */
public final class MaskUtils {

    /**
     * 默认占位符
     */
    private static final char DEFAULT_PLACEHOLDER = '*';

    /**
     * 默认占位符长度
     */
    private static final int DEFAULT_PLACEHOLDER_LENGTH = 4;

    private MaskUtils() {
        // 私有构造函数防止实例化
    }

    /**
     * 脱敏字符串
     * 保留前缀和后缀，中间用占位符替代
     *
     * @param value             原始字符串
     * @param prefixLength      保留前缀长度
     * @param suffixLength      保留后缀长度
     * @param placeholder       占位符字符
     * @param placeholderLength 占位符长度
     * @return 脱敏后的字符串
     */
    public static String mask(String value, int prefixLength, int suffixLength, char placeholder,
                              int placeholderLength) {
        if (!StringUtils.hasText(value)) {
            return null;
        }

        int length = value.length();
        // 防御性处理：防止传入负数
        int safePrefixLength = Math.max(0, prefixLength);
        int safeSuffixLength = Math.max(0, suffixLength);
        // 如果字符串长度小于等于 (前缀+后缀)，则无法脱敏，直接返回全掩码
        if (length <= safePrefixLength + safeSuffixLength) {
            int count = (placeholderLength >= 0) ? placeholderLength : length;
            return String.valueOf(placeholder).repeat(count);
        }
        // 计算中间需要填充的长度
        // 如果 placeholderLength >= 0，使用固定长度
        // 如果 placeholderLength < 0，使用动态长度 (原长度 - 前缀 - 后缀)
        int repeatCount = (placeholderLength >= 0) ? placeholderLength : (length - safePrefixLength - safeSuffixLength);

        return new StringBuilder(safePrefixLength + repeatCount + safeSuffixLength)
                .append(value, 0, safePrefixLength)
                .append(String.valueOf(placeholder).repeat(Math.max(0, repeatCount)))
                .append(value, length - safeSuffixLength, length)
                .toString();
    }

    /**
     * 脱敏字符串（使用默认占位符长度 4）
     *
     * @param value        原始字符串
     * @param prefixLength 保留前缀长度
     * @param suffixLength 保留后缀长度
     * @param placeholder  占位符字符
     * @return 脱敏后的字符串
     */
    public static String mask(String value, int prefixLength, int suffixLength, char placeholder) {
        return mask(value, prefixLength, suffixLength, placeholder, DEFAULT_PLACEHOLDER_LENGTH);
    }

    /**
     * 脱敏字符串（使用默认占位符 *）
     *
     * @param value        原始字符串
     * @param prefixLength 保留前缀长度
     * @param suffixLength 保留后缀长度
     * @return 脱敏后的字符串
     */
    public static String mask(String value, int prefixLength, int suffixLength) {
        return mask(value, prefixLength, suffixLength, DEFAULT_PLACEHOLDER, DEFAULT_PLACEHOLDER_LENGTH);
    }

    /**
     * 手机号脱敏 (保留前3后4，中间等长掩盖，使用默认占位符 *)
     *
     * @param mobile 手机号字符串
     * @return 脱敏后的字符串
     */
    public static String maskMobile(String mobile) {
        return mask(mobile, 3, 4, DEFAULT_PLACEHOLDER, -1);
    }

    /**
     * 身份证脱敏 (保留前4后4，中间等长掩盖，使用默认占位符 *)
     *
     * @param idCard 身份证字符串
     * @return 脱敏后的字符串
     */
    public static String maskIdCard(String idCard) {
        return mask(idCard, 4, 4, DEFAULT_PLACEHOLDER, -1);
    }

    /**
     * API Key 脱敏 (保留前7后4，中间等长掩盖，使用默认占位符 *)
     *
     * @param apiKey API Key 字符串
     * @return 脱敏后的字符串
     */
    public static String maskApiKey(String apiKey) {
        return mask(apiKey, 7, 4, DEFAULT_PLACEHOLDER, -1);
    }

}
