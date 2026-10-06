package com.nexora.core.security.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link SecretFormat} 的单元测试（<strong>纯函数，不碰密钥</strong>）。
 *
 * <p>为什么把它与 {@link AesGcmSecretCipher} 分开测：
 * 格式编解码是<strong>可以用固定输入穷尽</strong>的，而加解密需要密钥。
 * 分开让「格式错」与「密钥错」在测试里也分得开 ——
 * 否则一个格式 bug 会表现为「解密失败」，指向错误的方向。
 */
class SecretFormatTest {

    /** 一个合法的 12 字节 nonce。 */
    private static final byte[] NONCE = {
        0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x0C
    };

    /** 一个合法的 payload（密文 + 16 字节 tag）。 */
    private static final byte[] PAYLOAD = new byte[32];

    @Test
    @DisplayName("encode → parse 往返一致")
    void 往返一致() {
        String encoded = SecretFormat.encode("v1", NONCE, PAYLOAD);
        SecretFormat.Parsed parsed = SecretFormat.parse(encoded);

        assertThat(parsed.keyVersion()).isEqualTo("v1");
        assertThat(parsed.nonce()).isEqualTo(NONCE);
        assertThat(parsed.payload()).isEqualTo(PAYLOAD);
    }

    @Test
    @DisplayName("密文串的格式：v<数字>:<base64>")
    void 格式正确() {
        String encoded = SecretFormat.encode("v1", NONCE, PAYLOAD);

        assertThat(encoded).startsWith("v1:");
        // ⚠️ 这条断言守的是「库层 ck_server_credential_secret_prefix」那条 CHECK
        //    （密文必须以 v<数字>: 开头）—— 格式变了那条约束会拦住合法数据
        assertThat(encoded).matches("^v\\d+:[A-Za-z0-9+/=]+$");
        // nonce 12 + payload 32 = 44 字节 → Base64 后 60 字符（含 1 个 '='）
        assertThat(encoded.substring(3)).hasSize(60);
    }

    @Test
    @DisplayName("keyVersionOf 不解密就能取版本（运维查旧密钥用）")
    void 取版本不解密() {
        String encoded = SecretFormat.encode("v7", NONCE, PAYLOAD);

        assertThat(SecretFormat.keyVersionOf(encoded)).isEqualTo("v7");
    }

    @Test
    @DisplayName("nonce 长度不对时被拒")
    void nonce长度校验() {
        assertThatThrownBy(() -> SecretFormat.encode("v1", new byte[11], PAYLOAD))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.encode("v1", new byte[13], PAYLOAD))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.encode("v1", null, PAYLOAD))
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("payload 不足 16 字节（放不下 tag）时被拒")
    void payload长度校验() {
        assertThatThrownBy(() -> SecretFormat.encode("v1", NONCE, new byte[15]))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.encode("v1", NONCE, null))
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("版本号格式非法时被拒（必须是 v + 数字）")
    void 版本号格式() {
        assertThatThrownBy(() -> SecretFormat.encode("1", NONCE, PAYLOAD))
                .as("缺 v 前缀")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.encode("va", NONCE, PAYLOAD))
                .as("v 后面不是数字")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.encode("v1a", NONCE, PAYLOAD))
                .as("数字后面还有字符")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.encode("v", NONCE, PAYLOAD))
                .as("只有 v")
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("parse 对坏输入抛错（不返回半个结果）")
    void parse坏输入() {
        assertThatThrownBy(() -> SecretFormat.parse(null))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse(""))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse("   "))
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse("v1"))
                .as("没有分隔符")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse("v1:"))
                .as("分隔符后为空")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse(":AAAA"))
                .as("版本为空")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse("v1:!!!not-base64!!!"))
                .as("Base64 非法")
                .isInstanceOf(SecretCipherException.class);
        assertThatThrownBy(() -> SecretFormat.parse("v1:" + Base64.getEncoder().encodeToString(new byte[10])))
                .as("解出的字节数不足（放不下 nonce + tag）")
                .isInstanceOf(SecretCipherException.class);
    }

    @Test
    @DisplayName("parse 拒绝版本号非法的串（不静默接受）")
    void parse拒绝坏版本() {
        String good = SecretFormat.encode("v1", NONCE, PAYLOAD);
        String bad = good.replaceFirst("^v1:", "abc:");

        assertThatThrownBy(() -> SecretFormat.parse(bad))
                .isInstanceOf(SecretCipherException.class);
    }
}
