package com.nexora.iam.infrastructure;

import cn.dev33.satoken.secure.BCrypt;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.service.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * BCrypt 密码编码器。
 *
 * <p>选用 Sa-Token 自带的 {@code cn.dev33.satoken.secure.BCrypt}（随
 * {@code sa-token-spring-boot3/4-starter} 已在 {@code Nexora_Core} 引入），
 * 不额外引入 Spring Security —— 本项目不需要其过滤器链，只为 BCrypt 引一整套安全框架
 * 会带来大量用不上的自动配置。
 *
 * <p>安全约定（实施文档 §57）：
 * <ul>
 *   <li>只存散列，永不存明文；</li>
 *   <li>散列本身等同凭据，同样不得进入日志、审计与事件。</li>
 * </ul>
 */
@Component
public class BcryptPasswordEncoder implements PasswordEncoder {

    @Override
    public PasswordHash encode(String rawPassword) {
        return PasswordHash.of(BCrypt.hashpw(rawPassword, BCrypt.gensalt()));
    }

    @Override
    public boolean matches(String rawPassword, PasswordHash hash) {
        if (rawPassword == null || hash == null) {
            return false;
        }
        return BCrypt.checkpw(rawPassword, hash.value());
    }
}
