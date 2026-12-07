package com.nexora.cicd.application;

import com.nexora.cicd.application.command.SaveSecretCommand;
import com.nexora.cicd.application.command.SaveVariableCommand;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.SecretKey;
import com.nexora.cicd.domain.model.SecretValue;
import com.nexora.cicd.domain.model.VariableKey;
import com.nexora.cicd.domain.model.VariableValue;
import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 变量与秘密的写入（{@code 04} §2.5 端点 19 / 20 / 22 / 23）。
 *
 * <h2>⚠️ upsert 语义（两端点共用）</h2>
 * <p>同键同作用域存在 → **更新 / 轮换**（秘密 = 加密后行内替换 + rotationNo+1）；
 * 不存在 → 新建。⚠️ 作用域创建后**不可改**（改作用域 = 删建）。
 *
 * <h2>⚠️⚠️ 跨表同键冲突（{@code CI_SECRET_KEY_CONFLICT}）</h2>
 * <p>同键的 variable 与 secret **不能并存**（创建时校验——「写错名字的静默陷阱」：
 * 脚本读 {@code $NX_SECRET_FOO} 而值建在变量里，会拿到空字符串且**不报错**）。
 * 库层表达不了（跨两表）——这里双向校验。
 *
 * <h2>⚠️ 秘密的明文生命周期</h2>
 * <p>明文只在本服务的入参里存在：{@code SecretCipher.encrypt} 之后即丢——
 * 库里只有密文（{@code CiSecret} **没有**返回明文的方法）。
 */
@Component("ciSecretCommandService")
public class SecretCommandService {

    private final CiVariableRepository variableRepository;

    private final CiSecretRepository secretRepository;

    private final PipelineQueryService pipelineQueryService;

    private final CiWriteSupport writeSupport;

    private final SecretCipher secretCipher;

    /**
     * 构造。
     *
     * @param variableRepository   变量仓储
     * @param secretRepository     秘密仓储
     * @param pipelineQueryService 流水线查询（作用域归属校验）
     * @param writeSupport         写支持
     * @param secretCipher         ⚠️ 平台唯一加解密 bean（由 M10 声明——§57 统一 Secret Service）
     */
    public SecretCommandService(
            CiVariableRepository variableRepository,
            CiSecretRepository secretRepository,
            PipelineQueryService pipelineQueryService,
            CiWriteSupport writeSupport,
            SecretCipher secretCipher) {
        this.variableRepository = variableRepository;
        this.secretRepository = secretRepository;
        this.pipelineQueryService = pipelineQueryService;
        this.writeSupport = writeSupport;
        this.secretCipher = secretCipher;
    }

    /**
     * 保存变量（新建 / 更新——**不要求 confirmed**，{@code 04} §一 的刻意区分）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 视图
     */
    @Transactional
    public VariableView saveVariable(
            long tenantId, SaveVariableCommand command, String operator, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        VariableKey key = new VariableKey(command.key());
        VariableValue value = new VariableValue(command.value());
        Long scope = validateScope(tenantId, command.pipelineId());
        requireNoSecretConflict(tenantId, scope, command.key());

        Optional<CiVariable> existing = variableRepository.findByKey(tenantId, scope, key);
        if (existing.isPresent()) {
            CiVariable variable = existing.orElseThrow();
            variable.updateValue(value, operator, now);
            CiVariable updated = writeSupport.updateVariable(variable);
            writeSupport.audit(
                    updated.id(), CiWriteSupport.ACTION_VARIABLE_SAVE, false,
                    "更新变量：" + updated.key().value() + "（作用域=" + scopeText(scope) + "）");
            return VariableView.from(updated);
        }
        CiVariable created = variableRepository.insert(
                new CiVariable(tenantId, scope, key, value, operator, now));
        writeSupport.audit(
                created.id(), CiWriteSupport.ACTION_VARIABLE_SAVE, false,
                "新建变量：" + created.key().value() + "（作用域=" + scopeText(scope) + "）");
        return VariableView.from(created);
    }

    /**
     * 删除变量（硬删——无历史引用价值）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param operator 操作者
     */
    @Transactional
    public void deleteVariable(long tenantId, long id, String operator) {
        if (!variableRepository.delete(tenantId, id)) {
            throw new NexoraException(ErrorCode.NOT_FOUND, "变量不存在");
        }
        writeSupport.audit(id, CiWriteSupport.ACTION_VARIABLE_DELETE, false, "删除变量 #" + id);
    }

    /**
     * 保存秘密（新建 / 轮换——**要求 confirmed**，11 处之一）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 操作者
     * @param now      时间
     * @return 视图（**无值**）
     */
    @Transactional
    public SecretView saveSecret(
            long tenantId, SaveSecretCommand command, String operator, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        CommandSupport.requireConfirmed(command.confirmed(), "保存秘密");
        SecretKey key = new SecretKey(command.key());
        // 形状校验在值对象层（明文只在本方法生命周期内存在——加密后即丢）
        new SecretValue(command.value());
        Long scope = validateScope(tenantId, command.pipelineId());
        requireNoVariableConflict(tenantId, scope, command.key());

        String encrypted = secretCipher.encrypt(command.value());
        String keyVersion = secretCipher.currentKeyVersion();

        Optional<CiSecret> existing = secretRepository.findByKey(tenantId, scope, key);
        if (existing.isPresent()) {
            CiSecret secret = existing.orElseThrow();
            secret.rotate(encrypted, keyVersion, operator, now);
            CiSecret rotated = writeSupport.updateSecret(secret);
            writeSupport.audit(
                    rotated.id(), CiWriteSupport.ACTION_SECRET_SAVE, true,
                    "轮换秘密：" + rotated.key().value() + "（轮换号=" + rotated.rotationNo() + "）");
            return SecretView.from(rotated);
        }
        CiSecret created =
                secretRepository.insert(new CiSecret(tenantId, scope, key, encrypted, keyVersion, operator, now));
        writeSupport.audit(
                created.id(), CiWriteSupport.ACTION_SECRET_SAVE, true,
                "新建秘密：" + created.key().value() + "（作用域=" + scopeText(scope) + "）");
        return SecretView.from(created);
    }

    /**
     * 删除秘密（**要求 confirmed**——「使用该键的脚本步骤会拿不到值」）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param confirmed 二次确认
     * @param operator 操作者
     */
    @Transactional
    public void deleteSecret(long tenantId, long id, Boolean confirmed, String operator) {
        CommandSupport.requireConfirmed(confirmed, "删除秘密");
        if (!secretRepository.delete(tenantId, id)) {
            throw new NexoraException(ErrorCode.NOT_FOUND, "秘密不存在");
        }
        writeSupport.audit(id, CiWriteSupport.ACTION_SECRET_DELETE, true, "删除秘密 #" + id);
    }

    // ────────────────────────── 内部 ──────────────────────────

    /** 作用域校验：非空时流水线必须存在（悬空作用域 = 注入时永远取不到）。 */
    private Long validateScope(long tenantId, Long pipelineId) {
        if (pipelineId == null) {
            return null;
        }
        pipelineQueryService.requireExisting(tenantId, pipelineId);
        return pipelineId;
    }

    /** 变量写入前：同键的**秘密**必须不存在。 */
    private void requireNoSecretConflict(long tenantId, Long scope, String key) {
        if (secretRepository.findByKey(tenantId, scope, new SecretKey(key)).isPresent()) {
            throw new NexoraException(
                    CiErrorCode.CI_SECRET_KEY_CONFLICT,
                    "同名键已被秘密占用（变量与秘密不能同名——防写错名字的静默陷阱）");
        }
    }

    /** 秘密写入前：同键的**变量**必须不存在。 */
    private void requireNoVariableConflict(long tenantId, Long scope, String key) {
        if (variableRepository.findByKey(tenantId, scope, new VariableKey(key)).isPresent()) {
            throw new NexoraException(
                    CiErrorCode.CI_SECRET_KEY_CONFLICT,
                    "同名键已被变量占用（变量与秘密不能同名——防写错名字的静默陷阱）");
        }
    }

    private static String scopeText(Long scope) {
        return scope == null ? "租户级" : "pipeline #" + scope;
    }
}
