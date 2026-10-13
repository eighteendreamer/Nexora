package com.nexora.cicd.application;

import com.nexora.cicd.infrastructure.CiSettings;
import org.springframework.stereotype.Component;

/**
 * 上限元数据（{@code 04} §2.6 端点 25 —— 前端**不硬编码**，照 M13/M17 的端点 9/11）。
 *
 * <p>页面要显示「日志保留 N 天」「单步超时上限」——这些值在服务端配置里（可被 M04 改），
 * 前端硬编码会在配置一改就**悄悄说错话**。
 */
@Component("ciLimitsQueryService")
public class LimitsQueryService {

    private final CiSettings settings;

    /**
     * 构造。
     *
     * @param settings 配置读取
     */
    public LimitsQueryService(CiSettings settings) {
        this.settings = settings;
    }

    /**
     * 取本租户的有效上限。
     *
     * @param tenantId 租户
     * @return 上限视图
     */
    public LimitsView limits(long tenantId) {
        return new LimitsView(
                settings.stepTimeoutSeconds(tenantId),
                settings.runRetentionDays(tenantId),
                settings.logSegmentMaxKb(tenantId));
    }

    /**
     * 上限视图（{@code 04} §2.6 端点 25 的形状）。
     *
     * @param stepTimeoutSeconds 单步超时（秒）
     * @param runRetentionDays   运行/日志保留天数
     * @param logSegmentMaxKb    单日志段上限（KB）
     */
    public record LimitsView(int stepTimeoutSeconds, int runRetentionDays, int logSegmentMaxKb) {
    }
}
