package com.nexora.server.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.ServerErrorCode;

/**
 * SSH 端口。
 *
 * <p>依据 {@code 02-domain-model.md} §5。库层同源：{@code ck_server_port_range}。
 *
 * @param value 端口号，1–65535
 */
public record SshPort(int value) {

    /** 端口下界。 */
    private static final int MIN = 1;

    /** 端口上界（2^16 − 1）。 */
    private static final int MAX = 65535;

    /** SSH 的默认端口。 */
    public static final SshPort DEFAULT = new SshPort(22);

    /**
     * 构造并校验。
     *
     * @param value 端口号
     * @throws NexoraException 超出 1–65535
     */
    public SshPort {
        if (value < MIN || value > MAX) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_PORT_INVALID,
                    "SSH 端口必须在 " + MIN + "–" + MAX + " 之间，实际：" + value);
        }
    }

    /**
     * 从可空值构造，{@code null} 时用默认端口 22。
     *
     * <p>⚠️ 这是<strong>唯一的「缺省」入口</strong> ——
     * 不在构造器里给默认值，因为那会让「显式传 0」被静默当成 22。
     *
     * @param value 端口号，可为 {@code null}
     * @return 端口
     */
    public static SshPort orDefault(Integer value) {
        return value == null ? DEFAULT : new SshPort(value);
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }
}
