package com.xiaozhanke.questforge.model.base;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 基础数据传输对象
 *
 * @author xiaozhanke
 */
@Data
public abstract class BaseDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @Schema(description = "主键")
    private String id;

    /**
     * 创建用户
     */
    @Schema(description = "创建用户", example = "admin")
    private String createUser;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间", example = "2025-05-20 13:14:00")
    private LocalDateTime createTime;

    /**
     * 更新用户
     */
    @Schema(description = "更新用户", example = "admin")
    private String updateUser;

    /**
     * 更新时间
     */
    @Schema(description = "更新时间", example = "2025-05-20 13:14:00")
    private LocalDateTime updateTime;

}
