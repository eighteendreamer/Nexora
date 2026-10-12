package com.nexora.log.domain.repository;

import com.nexora.log.domain.model.SourceCursor;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 游标仓储（<strong>独立写路径</strong> —— 每次采集都写，与源的乐观锁无关）。
 */
public interface LogCursorRepository {

    /**
     * upsert（一个源一行；不存在则插入）。
     *
     * @param cursor 游标
     */
    void upsert(SourceCursor cursor);

    /**
     * 按源查。
     *
     * @param sourceId 源标识
     * @return 游标
     */
    Optional<SourceCursor> findBySourceId(long sourceId);

    /**
     * 批量查（源列表页的「游标摘要」—— 一次查询，不是 N+1）。
     *
     * @param sourceIds 源标识集合
     * @return 源 id → 游标（缺失的源不在 map 里）
     */
    Map<Long, SourceCursor> findBySourceIds(Collection<Long> sourceIds);
}
