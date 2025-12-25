package com.xiaozhanke.questforge.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 地区视图对象
 * 用于返回树形结构数据，适配前端 el-cascader 组件
 *
 * @author xiaozhanke
 */
@Getter
@Setter
@Schema(description = "地区树形结构")
public class RegionVO {

    /**
     * 地区 ID，用作级联选择器的 value
     */
    @Schema(description = "地区 ID")
    private Long value;

    /**
     * 地区名称，用作级联选择器的 label
     */
    @Schema(description = "地区名称")
    private String label;

    /**
     * 地区代码
     */
    @Schema(description = "地区代码")
    private String code;

    /**
     * 子地区列表
     */
    @Schema(description = "子地区列表")
    private List<RegionVO> children;

}
