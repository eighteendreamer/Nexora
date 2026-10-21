package com.nexora.plugin.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.plugin.domain.model.ExtensionPointCode;
import com.nexora.plugin.domain.model.ImplementationClass;
import com.nexora.plugin.domain.model.PluginApiVersion;
import com.nexora.plugin.domain.model.PluginAuthor;
import com.nexora.plugin.domain.model.PluginId;
import com.nexora.plugin.domain.model.PluginName;
import com.nexora.plugin.domain.model.PluginRegistration;
import com.nexora.plugin.domain.model.PluginVersion;
import com.nexora.plugin.domain.repository.PluginExtensionPointStore;
import com.nexora.plugin.domain.repository.PluginRegistrationStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 插件登记写操作（{@code 04} §2.2 的端点 4–9）。
 *
 * <h2>⚠️ 校验与启用的联动全在这里</h2>
 * <ul>
 *   <li>登记 → 未校验、不可用；</li>
 *   <li>改元数据 → 校验结果作废 + 自动停用（{@code PluginRegistration#changeMetadata}）；</li>
 *   <li>启用 → 未校验抛 428；</li>
 *   <li>停用 / 删除 → 有<b>启用的</b>依赖方就 409。</li>
 * </ul>
 */
@Component("pluginRegistrationCommandService")
public class PluginRegistrationCommandService {

    private final PluginRegistrationStore registrationStore;

    private final PluginExtensionPointStore extensionPointStore;

    private final PluginValidator validator;

    private final PluginWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param registrationStore   登记仓储
     * @param extensionPointStore 扩展点仓储
     * @param validator           校验器
     * @param writeSupport        审计载体
     */
    public PluginRegistrationCommandService(
            PluginRegistrationStore registrationStore,
            PluginExtensionPointStore extensionPointStore,
            PluginValidator validator,
            PluginWriteSupport writeSupport) {
        this.registrationStore = registrationStore;
        this.extensionPointStore = extensionPointStore;
        this.validator = validator;
        this.writeSupport = writeSupport;
    }

    /**
     * 登记。
     *
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 扩展点不存在（404）/ 重复（409）/ 形状非法（400）
     */
    @Transactional
    public PluginViews.RegistrationView create(
            PluginRequests.SavePlugin request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "登记插件");
        requireText(request.pluginId(), "pluginId");
        requireText(request.name(), "name");
        requireText(request.version(), "version");
        requireText(request.author(), "author");
        requireText(request.apiVersion(), "apiVersion");
        requireText(request.extensionPoint(), "extensionPoint");
        requireText(request.implementationClass(), "implementationClass");
        // ⚠️ 扩展点先查一次：给 404（而不是等到 validate 才说「扩展点不存在」）
        if (extensionPointStore.findByCode(request.extensionPoint()).isEmpty()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_EXTENSION_POINT_NOT_FOUND,
                    "扩展点不存在：" + request.extensionPoint());
        }
        PluginRegistration created = registrationStore.insert(PluginRegistration.create(
                PluginId.of(request.pluginId()),
                PluginName.of(request.name()),
                PluginVersion.of(request.version()),
                PluginAuthor.of(request.author()),
                PluginApiVersion.parse(request.apiVersion()),
                ExtensionPointCode.of(request.extensionPoint()),
                ImplementationClass.of(request.implementationClass()),
                request.dependencies(),
                request.permissions(),
                now));
        writeSupport.audit(
                created.id(),
                PluginWriteSupport.ACTION_REGISTRATION_SAVE,
                true,
                "登记插件「" + created.pluginId().value() + "」→ "
                        + created.extensionPointCode().value() + "（实现类 "
                        + created.implementationClass().value() + "，依赖 "
                        + created.dependencies().size() + " 个，声明权限 "
                        + created.permissions().size() + " 个）");
        return PluginViews.RegistrationView.of(created);
    }

    /**
     * 改登记（⚠️ 会清空校验结果并自动停用）。
     *
     * @param id      标识
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 缺 version（400）/ 版本冲突（409）
     */
    @Transactional
    public PluginViews.RegistrationView update(
            long id, PluginRequests.UpdatePlugin request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "修改插件登记");
        if (request.lockVersion() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改登记必须携带 lockVersion");
        }
        PluginRegistration current = require(id);
        PluginWriteSupport.requireVersionMatches(request.lockVersion(), current.lockVersion());
        if (request.extensionPoint() != null
                && extensionPointStore.findByCode(request.extensionPoint()).isEmpty()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_EXTENSION_POINT_NOT_FOUND,
                    "扩展点不存在：" + request.extensionPoint());
        }
        List<String> changed = new ArrayList<>();
        PluginRegistration updated = current.changeMetadata(
                request.name() == null ? current.name() : PluginName.of(request.name()),
                request.pluginVersion() == null
                        ? current.version() : PluginVersion.of(request.pluginVersion()),
                request.author() == null ? current.author() : PluginAuthor.of(request.author()),
                request.apiVersion() == null
                        ? current.apiVersion() : PluginApiVersion.parse(request.apiVersion()),
                request.extensionPoint() == null
                        ? current.extensionPointCode()
                        : ExtensionPointCode.of(request.extensionPoint()),
                request.implementationClass() == null
                        ? current.implementationClass()
                        : ImplementationClass.of(request.implementationClass()),
                request.dependencies() == null
                        ? current.dependencies() : request.dependencies(),
                request.permissions() == null
                        ? current.permissions().stream().map(permission -> permission.value()).toList()
                        : request.permissions(),
                now);
        // ⚠️ 只记「改了哪几个字段」—— 全量明细会淹没在长文本里
        if (request.name() != null) {
            changed.add("name");
        }
        if (request.pluginVersion() != null) {
            changed.add("version");
        }
        if (request.author() != null) {
            changed.add("author");
        }
        if (request.apiVersion() != null) {
            changed.add("apiVersion");
        }
        if (request.extensionPoint() != null) {
            changed.add("extensionPoint");
        }
        if (request.implementationClass() != null) {
            changed.add("implementationClass");
        }
        if (request.dependencies() != null) {
            changed.add("dependencies");
        }
        if (request.permissions() != null) {
            changed.add("permissions");
        }
        PluginRegistration persisted = registrationStore.updateWithVersion(updated)
                .orElseThrow(PluginWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                PluginWriteSupport.ACTION_REGISTRATION_SAVE,
                true,
                "修改插件登记「" + persisted.pluginId().value() + "」，字段："
                        + String.join("、", changed) + "（⚠️ 校验结果已作废并自动停用）");
        return PluginViews.RegistrationView.of(persisted);
    }

    /**
     * 校验（⚠️ 不通过也返回 200）。
     *
     * @param id  标识
     * @param now 时间
     * @return 结果
     * @throws NexoraException 不存在（404）
     */
    @Transactional
    public PluginViews.ValidationView validate(long id, Instant now) {
        PluginRegistration current = require(id);
        PluginViews.ValidationView raw = validator.validate(current);
        PluginRegistration persisted = raw.passed()
                ? current.markValidated(now)
                : current.markValidationFailed(raw.message(), now);
        registrationStore.updateWithVersion(persisted);
        writeSupport.audit(
                current.id(),
                PluginWriteSupport.ACTION_REGISTRATION_VALIDATE,
                true,
                "校验插件「" + current.pluginId().value() + "」：passed=" + raw.passed()
                        + (raw.passed() ? "" : "，原因：" + abbreviate(raw.message())));
        return new PluginViews.ValidationView(raw.passed(), raw.message(), now);
    }

    /**
     * 登记为可用。
     *
     * @param id      标识
     * @param request 请求（lockVersion / confirmed）
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 未校验（428）/ 版本冲突（409）
     */
    @Transactional
    public PluginViews.RegistrationView enable(
            long id, PluginRequests.StateChange request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "登记插件为可用");
        PluginRegistration current = require(id);
        // ⚠️ 状态先判（未校验 → 428），再判版本 —— 与 M22 的 2231 同一纪律
        PluginRegistration enabled = current.enable(now);
        PluginWriteSupport.requireVersionMatches(request.lockVersion(), current.lockVersion());
        PluginRegistration persisted = registrationStore.updateWithVersion(enabled)
                .orElseThrow(PluginWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                PluginWriteSupport.ACTION_REGISTRATION_ENABLE,
                true,
                "插件「" + persisted.pluginId().value() + "」登记为可用（apiVersion "
                        + persisted.apiVersion().wireValue() + "）");
        return PluginViews.RegistrationView.of(persisted);
    }

    /**
     * 停用（⚠️ 有启用的依赖方 → 409）。
     *
     * @param id      标识
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 被依赖（409）/ 版本冲突（409）
     */
    @Transactional
    public PluginViews.RegistrationView disable(
            long id, PluginRequests.StateChange request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "停用插件登记");
        PluginRegistration current = require(id);
        requireNoEnabledDependents(current.pluginId().value());
        PluginWriteSupport.requireVersionMatches(request.lockVersion(), current.lockVersion());
        PluginRegistration persisted = registrationStore.updateWithVersion(current.disable(now))
                .orElseThrow(PluginWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                PluginWriteSupport.ACTION_REGISTRATION_DISABLE,
                true,
                "停用插件登记「" + persisted.pluginId().value() + "」（无启用的依赖方）");
        return PluginViews.RegistrationView.of(persisted);
    }

    /**
     * 删除（⚠️ 有启用的依赖方 → 409）。
     *
     * @param id      标识
     * @param request 请求
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 被依赖（409）/ 版本冲突（409）
     */
    @Transactional
    public void delete(long id, PluginRequests.StateChange request) {
        CommandSupport.requireConfirmed(request.confirmed(), "删除插件登记");
        PluginRegistration current = require(id);
        requireNoEnabledDependents(current.pluginId().value());
        PluginWriteSupport.requireVersionMatches(request.lockVersion(), current.lockVersion());
        registrationStore.delete(id);
        writeSupport.audit(
                current.id(),
                PluginWriteSupport.ACTION_REGISTRATION_DELETE,
                true,
                "删除插件登记「" + current.pluginId().value() + "」（扩展点 "
                        + current.extensionPointCode().value() + "）");
    }

    /**
     * ⚠️ 查「有没有<b>启用的</b>插件依赖我」（{@code 02} §5.2）。
     *
     * <p>⚠️ 只拦启用的依赖方：一个**已停用**的插件依赖我，不构成阻塞（它本来就没在用）。
     *
     * @param pluginId 我的 pluginId
     * @throws NexoraException 有启用的依赖方（409）
     */
    private void requireNoEnabledDependents(String pluginId) {
        List<String> dependents = registrationStore.findAll().stream()
                .filter(candidate -> candidate.enabled())
                .filter(candidate -> candidate.dependencies().contains(pluginId))
                .map(candidate -> candidate.pluginId().value())
                .toList();
        if (!dependents.isEmpty()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_ILLEGAL_STATE,
                    "有启用的插件依赖它：" + String.join("、", dependents) + "（请先停用它们）");
        }
    }

    private PluginRegistration require(long id) {
        return registrationStore.findById(id).orElseThrow(
                () -> new NexoraException(PluginErrorCode.PLUGIN_NOT_FOUND, "插件登记不存在"));
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定 " + field);
        }
    }

    private static String abbreviate(String message) {
        if (message == null) {
            return "";
        }
        return message.length() <= 200 ? message : message.substring(0, 200) + "…";
    }
}
