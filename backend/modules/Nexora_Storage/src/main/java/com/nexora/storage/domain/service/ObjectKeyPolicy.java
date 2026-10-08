package com.nexora.storage.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import com.nexora.storage.domain.model.ObjectKey;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/**
 * 对象键的<strong>签发</strong>与<strong>校验</strong>（{@code 02-domain-model.md} §五）。
 *
 * <h2>⚠️⚠️ 签发与校验<u>必须在同一处</u></h2>
 * <p>把「生成权」和「认可权」分到两个类里，就会出现<strong>两边规则不一致而没人发现</strong>。
 * 本类是本模块<strong>唯一</strong>能回答「什么样的键是合法的」的地方 ——
 * {@code StorageObject} 的构造器也调 {@link #requireMatches}，而不是自己再写一遍
 * （{@code MEMORY.md} 1.12：同一规则只能有一个实现）。
 *
 * <h2>⚠️ 它与库层的关系</h2>
 * <p>库层有两条对应的 CHECK：{@code ck_storage_object_key_shape}（形状）与
 * {@code ck_storage_object_key_tenant}（租户前缀）。
 * <p><strong>两层都要有</strong>，且<strong>不是重复</strong>：
 * <ul>
 *   <li>库层挡住「<strong>绕过领域层直接写库</strong>」（含手工 SQL、将来的批量导入）；</li>
 *   <li>领域层给出<strong>可读的 400</strong>，而不是一个看不懂的 500。</li>
 * </ul>
 *
 * <h2>⚠️ ULID 为什么不用第三方库</h2>
 * <p>它是 <strong>48 位时间戳 + 80 位随机数</strong>的 Crockford Base32 编码，
 * 约 30 行；而引一个依赖要过 License 审查（{@code 08-reference-projects.md} §2.1）。
 * <p>⚠️ 本类<strong>只编码，不做密码学</strong> —— 随机性来自 {@link SecureRandom}。
 */
public final class ObjectKeyPolicy {

    /** Crockford Base32：**不含 {@code I} / {@code L} / {@code O} / {@code U}**。 */
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

    /** 时间戳占 10 个字符（48 位 ÷ 5 位向上取整）。 */
    private static final int TIME_CHARS = 10;

    /** 随机数占 16 个字符（80 位 ÷ 5 = 16）。 */
    private static final int RANDOM_CHARS = 16;

    /** 随机数位数：10 字节 = 80 位。 */
    private static final int RANDOM_BYTES = 10;

    /** 每个字符承载 5 位。 */
    private static final int BITS_PER_CHAR = 5;

    /**
     * ⚠️ {@code SecureRandom} 是<strong>线程安全</strong>的，可以共享一个实例；
     * 而每次 {@code new} 它会重新播种（在容器里很贵）。
     */
    private static final SecureRandom RANDOM = new SecureRandom();

    private ObjectKeyPolicy() {
    }

    /**
     * 签发一个对象键。
     *
     * <p>形状：{@code t{tenantId}/{yyyy}/{MM}/{26 位 ULID}}。
     *
     * <p>⚠️ <strong>年月取自 {@code at} 的 UTC 视角</strong> ——
     * 用本地时区会让「同一批对象在跨时区的部署上落到不同前缀」。
     *
     * @param tenantId 租户标识，必须为正数
     * @param at       签发时刻
     * @return 对象键
     * @throws NexoraException 租户标识非正
     */
    public static ObjectKey issue(long tenantId, Instant at) {
        if (tenantId <= 0) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_KEY_TENANT_MISMATCH, "租户标识必须为正数：" + tenantId);
        }
        if (at == null) {
            throw new NexoraException(StorageErrorCode.STORAGE_KEY_INVALID, "签发时刻不可为空");
        }

        ZonedDateTime utc = at.atZone(ZoneOffset.UTC);
        String value =
                "t" + tenantId
                        + "/" + String.format("%04d", utc.getYear())
                        + "/" + String.format("%02d", utc.getMonthValue())
                        + "/" + encodeUlid(at);

        return new ObjectKey(value);
    }

    /**
     * 要求键的租户前缀等于给定租户。
     *
     * <p>⚠️ <strong>本模块最重要的一条校验</strong>（{@code 02-domain-model} 不变式 1）：
     * 不校验它，「往别人的前缀里登记附件」就是一件<strong>不报错</strong>的事。
     *
     * @param key      对象键
     * @param tenantId 当前租户
     * @throws NexoraException 前缀不符
     */
    public static void requireMatches(ObjectKey key, long tenantId) {
        if (key == null) {
            throw new NexoraException(StorageErrorCode.STORAGE_KEY_INVALID, "对象键不可为空");
        }
        if (key.tenantId() != tenantId) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_KEY_TENANT_MISMATCH,
                    "对象键的租户前缀与当前租户不符：key=" + key.value() + "，tenantId=" + tenantId);
        }
    }

    /**
     * 编码 ULID（26 个 Crockford Base32 字符）。
     *
     * <p>⚠️ <strong>定长 26 字符</strong>是「字典序 = 时间序」的前提 ——
     * 变长会让 {@code t1/2026/10/0001…} 排在 {@code t1/2026/10/0000…} 前面
     * （短的字符串在字典序里更小）。
     *
     * @param at 时刻
     * @return 26 个字符
     */
    private static String encodeUlid(Instant at) {
        char[] out = new char[TIME_CHARS + RANDOM_CHARS];

        long timestamp = at.toEpochMilli();
        for (int i = TIME_CHARS - 1; i >= 0; i--) {
            out[i] = ALPHABET.charAt((int) (timestamp & 0x1F));
            timestamp >>>= BITS_PER_CHAR;
        }

        byte[] randomness = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(randomness);
        for (int i = 0; i < RANDOM_CHARS; i++) {
            int value = 0;
            for (int bit = 0; bit < BITS_PER_CHAR; bit++) {
                int index = i * BITS_PER_CHAR + bit;
                int byteIndex = index / Byte.SIZE;
                int bitIndex = 7 - (index % Byte.SIZE);
                value = (value << 1) | ((randomness[byteIndex] >> bitIndex) & 1);
            }
            out[TIME_CHARS + i] = ALPHABET.charAt(value);
        }

        return new String(out);
    }
}
