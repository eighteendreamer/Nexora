package com.nexora.billing.application;

import com.nexora.billing.domain.model.UsageRecord;
import com.nexora.billing.domain.repository.UsageRecordStore;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 记用量（{@code 04} §2.5 端点 17 —— 全模块唯一<b>不需要二次确认</b>的写端点）。
 *
 * <h2>⚠️ 为什么不确认</h2>
 * <p>它只<b>记录事实</b>（「发生了 N 次调用」），<b>不改任何钱</b>：
 * 不出账、不改账单、不动订阅（{@code 01} D2109）。二次确认是给「不可逆 / 动钱」的动作用的，
 * 用在这里只会让人习惯性点确认，然后对真正危险的那 11 处也失去警觉。
 *
 * <h2>⚠️ 但它仍然要 {@code billing:manage}</h2>
 * <p>写库 ≠ 无害：用量是将来按量计费的<b>唯一历史来源</b> ——
 * 能伪造用量的人将来能伪造账单依据。
 *
 * <h2>⚠️ 不写审计</h2>
 * <p>{@code 01} D2112 定的是<b>恰好 6 个</b>审计动作，用量不在其中（它不改钱也不改配置）。
 * 记用量本身是高频动作（每次调用一条），进审计会把审计表变成用量表的副本。
 */
@Component("billingUsageService")
public class UsageCommandService {

    private final UsageRecordStore usageStore;

    /**
     * 构造。
     *
     * @param usageStore 用量仓储
     */
    public UsageCommandService(UsageRecordStore usageStore) {
        this.usageStore = usageStore;
    }

    /**
     * 记一条用量。
     *
     * @param tenantId   租户
     * @param metric     指标
     * @param quantity   数量
     * @param occurredAt 发生时间（可空 → 现在）
     * @param now        时间
     * @return 视图
     * @throws NexoraException 指标非法 / 数量非正（400）
     */
    @Transactional
    public BillingViews.UsageView record(
            long tenantId, String metric, Long quantity, Instant occurredAt, Instant now) {
        if (quantity == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定用量数量（quantity）");
        }
        // ⚠️ 补报要能如实落位：occurredAt 缺省才用 now，有值就照用（不夹取到「现在」之前 ——
        //    跨时区 / 离线补报都会出现「未来几分钟」，夹取会静默改数据）
        Instant effective = occurredAt == null ? now : occurredAt;
        UsageRecord stored = usageStore.insert(
                UsageRecord.create(tenantId, metric, quantity, effective));
        return BillingViews.UsageView.of(stored);
    }
}
