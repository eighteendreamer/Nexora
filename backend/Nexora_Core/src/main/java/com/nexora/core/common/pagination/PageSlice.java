package com.nexora.core.common.pagination;

import java.util.List;

/**
 * 领域层分页结果（平台统一实现）。
 *
 * <p><strong>刻意不复用 {@link com.nexora.core.common.response.PageResult}</strong>：
 * 后者是面向 API 的响应体结构（对外契约是 {@code records/page/pageSize/total}），
 * 领域层依赖它，等于让 API 契约一变就动领域模型。本类型刻意落在
 * {@code common.pagination} 而不是 {@code common.response}，
 * 就是为了让「领域读模型的形状」与「对外传输的形状」在包结构上就分开。
 *
 * <p><strong>为什么放在 Core</strong>：本类型不含任何业务语义，只是
 * 「一页数据 + 总数 + 分页参数」的通用载体。Nexora_Organization（M02）、
 * Nexora_IAM（M03）与 Nexora_Tenant（M01）曾各自持有一份<strong>字节级完全相同</strong>
 * 的副本，三份之间没有任何差异可承载模块个性，照抄只会让「分页字段的含义」
 * 随抄写次数漂移（例如某一份把 {@code pageNumber} 悄悄改成从 0 开始）。
 * 上提后副本已删除，各模块仓储接口一律引用本类。
 *
 * <p><strong>为什么不与 PageResult 合并成一个类型</strong>：两者语义不同——
 * 领域层的页码从 1 开始，且 {@code items} 不接受 {@code null}；
 * API 响应体则要兼容外部输入。合并会让领域层被迫接受「输入可能是 null」
 * 这种由对外契约引入的宽松语义。
 *
 * @param items      当前页数据
 * @param total      总条数
 * @param pageNumber 页码，从 1 开始
 * @param pageSize   每页条数
 * @param <T>        元素类型
 */
public record PageSlice<T>(List<T> items, long total, int pageNumber, int pageSize) {

    public PageSlice {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 构造空分页结果。
     *
     * @param pageNumber 页码
     * @param pageSize   每页条数
     * @param <T>        元素类型
     * @return 空分页结果
     */
    public static <T> PageSlice<T> empty(int pageNumber, int pageSize) {
        return new PageSlice<>(List.of(), 0L, pageNumber, pageSize);
    }
}
