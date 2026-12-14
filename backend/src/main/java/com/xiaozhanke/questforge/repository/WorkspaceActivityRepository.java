package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.enums.WorkspaceBizType;
import com.xiaozhanke.questforge.model.entity.WorkspaceActivity;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;

/**
 * 工作台业务动态持久层接口
 *
 * @author xiaozhanke
 */
public interface WorkspaceActivityRepository extends BaseRepository<WorkspaceActivity, Long> {

    /**
     * 按业务类型与业务 ID 查找对应动态（用于单任务原地 Upsert 演进）
     *
     * @param bizType 业务类型
     * @param bizId   业务 ID
     * @return 最新一条匹配动态
     */
    Optional<WorkspaceActivity> findFirstByBizTypeAndBizIdOrderByIdDesc(WorkspaceBizType bizType, Long bizId);

    /**
     * 批量软删除关联业务对象对应的工作台动态（删除联动）
     *
     * @param bizType    业务类型
     * @param bizIds     业务 ID 集合
     * @param updateTime 更新时间
     * @param updateUser 更新人
     * @return 软删除行数
     */
    @Modifying
    @Query("""
            UPDATE WorkspaceActivity a
            SET a.deleted = 1,
                a.updateTime = :updateTime,
                a.updateUser = :updateUser
            WHERE a.bizType = :bizType
              AND a.bizId IN :bizIds
              AND a.deleted = 0
            """)
    int softDeleteByBizTypeAndBizIdIn(@Param("bizType") WorkspaceBizType bizType,
                                      @Param("bizIds") Collection<Long> bizIds,
                                      @Param("updateTime") LocalDateTime updateTime,
                                      @Param("updateUser") String updateUser);

}
