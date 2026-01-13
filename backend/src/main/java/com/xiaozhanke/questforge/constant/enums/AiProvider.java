package com.xiaozhanke.questforge.constant.enums;

import lombok.Getter;

/**
 * AI 服务商枚举
 *
 * @author xiaozhanke
 */
@Getter
public enum AiProvider {

    DEEPSEEK("DeepSeek"),
    OPENAI("OpenAI"),
    ANTHROPIC("Anthropic");

    private final String description;

    AiProvider(String description) {
        this.description = description;
    }

}
