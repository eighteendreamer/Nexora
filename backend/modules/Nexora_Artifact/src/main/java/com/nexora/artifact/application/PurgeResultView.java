package com.nexora.artifact.application;

import java.util.List;

/**
 * 批量清理结果（{@code 04} §2.3 端点 11）。
 *
 * <h2>⚠️ 部分失败<b>不报错</b>，而是如实分开计数</h2>
 * <p>「删了 9 个、第 10 个库写失败」不该让用户以为一个都没删（{@code 04} §2.3）。
 * 每个失败都单独记 WARN + 审计，用户看到的 {@code failed} 是<b>事实</b>，不是异常。
 *
 * <h2>⚠️ 没有可清理的 → {@code purged: 0}</h2>
 * <p>「正常但没数据」不是错误码（{@code 02} §六）。
 *
 * @param purged 成功软删的条数
 * @param failed 失败的条数（已记 WARN + 审计）
 * @param bytesRetained 提示：⚠️ <b>字节没有被删</b> —— 见下
 * @param hint   说明
 */
public record PurgeResultView(int purged, int failed, boolean bytesRetained, String hint) {

    /**
     * 装配。
     *
     * @param purged 成功条数
     * @param failed 失败条数
     * @return 视图
     */
    public static PurgeResultView of(int purged, int failed) {
        return new PurgeResultView(
                purged,
                failed,
                true,
                "只删了登记记录；字节在对象存储里，需在「存储」页按 storage:delete 删除"
                        + "（本模块不代删 —— 见 02 §3.5 的实现期修正）");
    }

    /**
     * 明细用：把失败项列出来（进日志与审计，不进响应体 —— 响应体只给计数）。
     *
     * @param ids 失败的制品标识
     * @return 便于日志输出的字符串
     */
    public static String describeFailures(List<Long> ids) {
        return ids.isEmpty() ? "无" : ids.toString();
    }
}
