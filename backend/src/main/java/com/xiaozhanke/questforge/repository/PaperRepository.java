package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.base.BaseRepository;
import com.xiaozhanke.questforge.model.entity.Paper;
import org.springframework.stereotype.Repository;

/**
 * 试卷持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface PaperRepository extends BaseRepository<Paper, Long> {
}
