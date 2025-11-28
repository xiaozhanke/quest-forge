package com.xiaozhanke.questforge.repository;

import com.xiaozhanke.questforge.model.entity.FileRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * 文件记录持久层接口
 *
 * @author xiaozhanke
 */
@Repository
public interface FileRecordRepository extends JpaRepository<FileRecord, Long> {
}
