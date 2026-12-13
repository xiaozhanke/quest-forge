package com.xiaozhanke.questforge.model.vo.chat;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

/**
 * 联网检索与读链接引用来源视图对象
 *
 * @author xiaozhanke
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "联网检索与读链接引用来源")
public class PaperChatCitationVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "来源页面标题")
    private String title;

    @Schema(description = "来源 URL")
    private String url;

    @Schema(description = "引用摘要片段（可选）")
    private String snippet;

    @Schema(description = "来源工具类型（如 web_search / read_url，可选）")
    private String source;

}
