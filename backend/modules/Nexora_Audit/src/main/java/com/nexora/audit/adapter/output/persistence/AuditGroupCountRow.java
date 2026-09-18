package com.nexora.audit.adapter.output.persistence;

/**
 * 分组计数查询的投影行（仅持久化层内部使用）。
 *
 * <p><strong>为什么不直接映射成领域层的 {@link com.nexora.audit.domain.model.AuditGroupCount}</strong>：
 * 那是一个 {@code record}，MyBatis 要实例化它得靠「构造器参数名映射」，
 * 而参数名是否保留取决于编译期 {@code -parameters} 开关——把持久化的正确性
 * 挂在编译参数上，一旦某次构建配置变了就会在运行期静默映射错列。
 * 用一个带 setter 的普通 POJO 承接，再在仓储实现里显式转换，代价是几行代码，
 * 换来的是「映射失败会在编译期/启动期暴露」。
 *
 * <p>字段名与查询里的列别名 {@code group_key} / {@code group_count} 对应，
 * 由 camelToUnderline 自动转换。刻意不把别名取成 {@code key} / {@code count}：
 * 它们在 SQL 里是关键字，且 {@code count} 是函数名，作为别名在不同数据库上行为不一致。
 */
public class AuditGroupCountRow {

    private String groupKey;

    private Long groupCount;

    public String getGroupKey() {
        return groupKey;
    }

    public void setGroupKey(String groupKey) {
        this.groupKey = groupKey;
    }

    public Long getGroupCount() {
        return groupCount;
    }

    public void setGroupCount(Long groupCount) {
        this.groupCount = groupCount;
    }
}
