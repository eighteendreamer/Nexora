package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;

/**
 * 数据库主机名 / IP（{@code 02} §3.2 不变式 2）—— ⚠️ **注入面的第一道闸**。
 *
 * <p><b>为什么禁 {@code ?} / {@code /} / 空白</b>（{@code 01} D103）：
 * 本值对象的值最终会进入 JDBC URL 的「主机段」——若允许 {@code ?}，
 * 攻击者可用 {@code host = "db?options=-c%20..."} 把**平台白名单之外的连接参数**
 * 塞进 URL。这是 JDBC URL 攻击（BlackHat EU 2019 / CVE-2022-44645）的**最短入口**
 * （{@code 08} §3.1）——在**值对象这一层**斩断，而不是指望 URL 构造器记得转义。
 *
 * <p>允许的形状：域名（含 IDN 中文域名的 Unicode 形式）、IPv4、IPv6 字面量（{@code ::1} 等），
 * 以及主机内网名——因此**不做**更严的字符集白名单（会误杀合法主机名）；
 * 只禁「会把 URL 结构撑破」的字符。
 *
 * @param value 主机名
 */
public record HostName(String value) {

    /** 最长 255（与库层 varchar(255) 同宽）。 */
    private static final int MAX_LENGTH = 255;

    /**
     * 构造并校验。
     *
     * @param value 主机名
     * @throws NexoraException 为空 / 过长 / 含 {@code ?}、{@code /}、空白或控制字符
     */
    public HostName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "主机名不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                    "主机名不能超过 " + MAX_LENGTH + " 个字符");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '?' || ch == '/' || Character.isWhitespace(ch) || ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(
                        DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                        "主机名不得包含 ? 、/ 、空白或控制字符（防连接串注入）");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
