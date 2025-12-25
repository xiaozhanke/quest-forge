package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.Region;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 地区持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface RegionRepository extends JpaRepository<Region, Long> {

    /**
     * 根据父级 ID 查询子地区列表
     *
     * @param parentId 父级地区 ID
     * @return 子地区列表
     */
    List<Region> findByParentIdOrderBySortAsc(Long parentId);

    /**
     * 查询所有顶级地区（parentId 为 null）
     *
     * @return 顶级地区列表
     */
    List<Region> findByParentIdIsNullOrderBySortAsc();

    /**
     * 查询所有地区并按层级和排序号排序
     *
     * @return 所有地区列表
     */
    List<Region> findAllByOrderByLevelAscSortAsc();

}
