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
//    @Null(
//            message = "主键必须为空",
//            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class, ValidationGroups.Patch.class}
//    )
    private Long id;

    /**
     * 创建用户
     */
    @Schema(description = "创建用户", example = "admin", accessMode = Schema.AccessMode.READ_ONLY)
//    @Null(
//            message = "创建用户必须为空",
//            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class, ValidationGroups.Patch.class}
//    )
    private String createUser;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间", example = "2025-05-20 13:14:00", accessMode = Schema.AccessMode.READ_ONLY)
//    @Null(
//            message = "创建时间必须为空",
//            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class, ValidationGroups.Patch.class}
//    )
    private LocalDateTime createTime;

    /**
     * 更新用户
     */
    @Schema(description = "更新用户", example = "admin", accessMode = Schema.AccessMode.READ_ONLY)
//    @Null(
//            message = "更新用户必须为空",
//            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class, ValidationGroups.Patch.class}
//    )
    private String updateUser;

    /**
     * 更新时间
     */
    @Schema(description = "更新时间", example = "2025-05-20 13:14:00", accessMode = Schema.AccessMode.READ_ONLY)
//    @Null(
//            message = "更新时间必须为空",
//            groups = {ValidationGroups.Create.class, ValidationGroups.Update.class, ValidationGroups.Patch.class}
//    )
    private LocalDateTime updateTime;

}
