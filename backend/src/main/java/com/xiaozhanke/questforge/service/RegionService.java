package com.xiaozhanke.questforge.service;

import com.xiaozhanke.questforge.model.entity.Region;
import com.xiaozhanke.questforge.model.vo.RegionVO;
import com.xiaozhanke.questforge.repository.RegionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 地区服务类
 *
 * @author xiaozhanke
 */
@Service
@RequiredArgsConstructor
public class RegionService {

    private final RegionRepository regionRepository;

    /**
     * 获取地区树形结构
     * 返回的数据格式适配前端 el-cascader 组件
     *
     * @return 地区树形列表
     */
    @Cacheable(value = "regions", key = "'tree'", unless = "#result == null")
    @Transactional(readOnly = true)
    public List<RegionVO> getRegionTree() {
        // 查询所有地区
        List<Region> allRegions = regionRepository.findAllByOrderByLevelAscSortAsc();

        // 构建 id -> RegionVO 映射
        Map<Long, RegionVO> regionMap = new HashMap<>();
        List<RegionVO> rootRegions = new ArrayList<>();

        // 第一遍：创建所有 RegionVO 对象
        for (Region region : allRegions) {
            RegionVO vo = new RegionVO();
            vo.setValue(region.getId());
            vo.setLabel(region.getName());
            vo.setCode(region.getCode());
            vo.setChildren(new ArrayList<>());
            regionMap.put(region.getId(), vo);
        }

        // 第二遍：建立父子关系
        for (Region region : allRegions) {
            RegionVO vo = regionMap.get(region.getId());
            if (region.getParentId() == null) {
                // 顶级节点
                rootRegions.add(vo);
            } else {
                // 找到父节点并添加到其 children 中
                RegionVO parent = regionMap.get(region.getParentId());
                if (parent != null) {
                    parent.getChildren().add(vo);
                }
            }
        }

        // 清理空的 children 列表（叶子节点不需要 children 字段）
        for (RegionVO vo : regionMap.values()) {
            if (vo.getChildren().isEmpty()) {
                vo.setChildren(null);
            }
        }

        return rootRegions;
    }

}
