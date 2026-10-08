package com.nexora.storage.domain.model;

/**
 * 对象的状态（{@code 02-domain-model.md} §三）。
 *
 * <p>⚠️ <strong>本枚举刻意<u>不</u>提供「从任意值还原」的宽松入口</strong> ——
 * 库层的 {@code ck_storage_object_status} 已经限制了取值，
 * 而多一个宽松入口只会让「库里出现了未知取值」这件事被静默吞掉。
 */
public enum StorageStatus {

    /**
     * 已签发、未核实。
     *
     * <p>⚠️ 它的语义是「<strong>已签发</strong>」，<strong>不是</strong>「正在传」——
     * 因此一个对象可以长期停在 {@code PENDING}（客户端放弃了）。
     * <strong>「放弃」与「失败」从状态上是可区分的，但从事件流上不可区分</strong>
     * （{@code 06-event-contract.md} §7.3）。
     */
    PENDING,

    /** 已核实：字节确实在对象存储里，且拿到了 size / etag。 */
    READY,

    /** 核实失败：服务端 {@code stat()} 发现存储里没有字节。 */
    FAILED,

    /** 已删除（终态）。⚠️ 只标记，真删字节由独立动作做。 */
    DELETED;

    /**
     * 是否是终态。
     *
     * @return {@code DELETED} 为终态
     */
    public boolean isTerminal() {
        return this == DELETED;
    }
}
