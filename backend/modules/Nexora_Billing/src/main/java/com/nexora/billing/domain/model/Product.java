package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 商品聚合（{@code 02} §二 —— <b>平台级</b>、极简）。
 *
 * <h2>⚠️ 为什么这么薄</h2>
 * <p>真正的商业内容（价格 / 周期 / 试用）全在 {@link Plan} 上 ——
 * 两者合并会让「一个商品多个套餐」无处表达，而那是 SaaS 的常态。
 *
 * <h2>⚠️ 不可删、只停用</h2>
 * <p>有套餐引用（{@code MEMORY.md} 4.14）。停用后不能再建新套餐。
 */
public final class Product {

    /** code 正则（与库层 CHECK 同源）。 */
    private static final Pattern CODE = Pattern.compile("^[a-z][a-z0-9-]{1,31}$");

    /** 名字上限。 */
    public static final int MAX_NAME_LENGTH = 64;

    private final Long id;
    private final String code;
    private final String name;
    private final String description;
    private final boolean enabled;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Product(
            Long id,
            String code,
            String name,
            String description,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.code = code;
        this.name = name;
        this.description = description;
        this.enabled = enabled;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建商品。
     *
     * @param code        编码
     * @param name        名字
     * @param description 描述（可空）
     * @param now         时间
     * @return 聚合
     */
    public static Product create(String code, String name, String description, Instant now) {
        return new Product(
                null, requireCode(code), requireName(name), normalizeDescription(description),
                true, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id          标识
     * @param code        编码
     * @param name        名字
     * @param description 描述
     * @param enabled     启用态
     * @param version     版本
     * @param createdAt   创建
     * @param updatedAt   更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Product restore(
            Long id,
            String code,
            String name,
            String description,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Product(id, code, name, description, enabled, version, createdAt, updatedAt);
    }

    /**
     * 改名 / 改描述。
     *
     * @param newName        新名字（可空 = 不改）
     * @param newDescription 新描述（可空 = 不改）
     * @param now            时间
     * @return 新实例
     */
    public Product rename(String newName, String newDescription, Instant now) {
        return new Product(
                id,
                code,
                newName == null ? name : requireName(newName),
                newDescription == null ? description : normalizeDescription(newDescription),
                enabled,
                version,
                createdAt,
                now);
    }

    /**
     * 启用 / 停用（幂等）。
     *
     * @param target 目标态
     * @param now    时间
     * @return 新实例或自身
     */
    public Product setEnabled(boolean target, Instant now) {
        if (enabled == target) {
            return this;
        }
        return new Product(id, code, name, description, target, version, createdAt, now);
    }

    private static String requireCode(String code) {
        if (code == null || !CODE.matcher(code.trim()).matches()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PRODUCT_NAME_DUPLICATE,
                    "商品编码必须以小写字母开头、只含小写字母数字与短横线、2–32 字符，实际：" + code);
        }
        return code.trim().toLowerCase(Locale.ROOT);
    }

    private static String requireName(String name) {
        if (name == null || name.isBlank()) {
            throw new NexoraException(BillingErrorCode.BILLING_AMOUNT_INVALID, "商品名不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "商品名不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private static String normalizeDescription(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > 200) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "商品描述不能超过 200 个字符");
        }
        return trimmed;
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 编码 */
    public String code() {
        return code;
    }

    /** @return 名字 */
    public String name() {
        return name;
    }

    /** @return 描述（可空） */
    public String description() {
        return description;
    }

    /** @return 启用态 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
