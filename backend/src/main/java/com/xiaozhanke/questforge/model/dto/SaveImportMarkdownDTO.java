package com.xiaozhanke.questforge.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 保存工坊校对后 Markdown 文稿的请求载荷
 *
 * @author xiaozhanke
 */
@Data
@Schema(description = "保存导入任务校对稿载荷")
public class SaveImportMarkdownDTO {

    @Schema(description = "校对后的 Markdown 文本", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "校对稿 Markdown 内容不能为空")
    private String editedMarkdown;

}
