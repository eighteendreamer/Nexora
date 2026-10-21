package com.nexora.plugin.application;

import com.nexora.plugin.domain.model.PluginExtensionPoint;
import com.nexora.plugin.domain.model.PluginRegistration;
import com.nexora.plugin.domain.repository.PluginExtensionPointStore;
import com.nexora.plugin.domain.repository.PluginRegistrationStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 插件登记的校验器（{@code 04} §3.3 的落点）。
 *
 * <h2>⚠️⚠️ 它<b>不</b>实例化实现类</h2>
 * <p>{@code Class.forName(name, false, cl)} —— 第二个参数是 {@code initialize=false}。
 * ⚠️ 若写 {@code Class.forName(name)}（默认 {@code initialize=true}），
 * **检查这一步就会执行插件的静态初始化块** —— 那已经是「装载」了
 * （{@code 01} D2301 明确不做的事）。这是本类最容易写错的一行。
 *
 * <h2>⚠️ 它也不判 {@code apiVersion}</h2>
 * <p>{@code apiVersion} 在 {@link PluginRegistration} 构造期就由枚举解析过了
 * （非法值根本构造不出聚合）→ 在这里再判一次是**死代码**。
 * → 所以校验只有 **4 步**，`04` §3.3 的表格已按此更正。
 */
@Component("pluginValidator")
public class PluginValidator {

    private static final Logger log = LoggerFactory.getLogger(PluginValidator.class);

    private final PluginExtensionPointStore extensionPointStore;

    private final PluginRegistrationStore registrationStore;

    /**
     * 构造。
     *
     * @param extensionPointStore 扩展点仓储
     * @param registrationStore   登记仓储
     */
    public PluginValidator(
            PluginExtensionPointStore extensionPointStore,
            PluginRegistrationStore registrationStore) {
        this.extensionPointStore = extensionPointStore;
        this.registrationStore = registrationStore;
    }

    /**
     * 执行校验（**第一个失败就返回**）。
     *
     * @param registration 待校验的登记
     * @return 结果（不抛异常 —— 不通过是**正常结果**，要落库给人看）
     */
    public PluginViews.ValidationView validate(PluginRegistration registration) {
        // ① 扩展点必须存在
        Optional<PluginExtensionPoint> point = extensionPointStore.findByCode(
                registration.extensionPointCode().value());
        if (point.isEmpty()) {
            return fail("扩展点不存在：" + registration.extensionPointCode().value());
        }
        // ② 实现类必须在 classpath 上（⚠️ 不初始化 —— 见类注释）
        String className = registration.implementationClass().value();
        if (!isLoadable(className)) {
            return fail("实现类不在 classpath 上：" + className);
        }
        // ③④ 依赖必须已登记、且已启用
        List<String> problems = new ArrayList<>();
        for (String dependency : registration.dependencies()) {
            Optional<PluginRegistration> found = registrationStore.findByPluginId(dependency);
            if (found.isEmpty()) {
                problems.add(dependency + "（未登记）");
            } else if (!found.get().enabled()) {
                problems.add(dependency + "（已登记但未启用）");
            }
        }
        if (!problems.isEmpty()) {
            return fail("依赖不满足：" + String.join("、", problems));
        }
        return new PluginViews.ValidationView(true, null, null);
    }

    /**
     * ⚠️ 类是否可加载（**不初始化**）。
     *
     * @param className 全限定名
     * @return {@code true} 表示在 classpath 上
     */
    private boolean isLoadable(String className) {
        try {
            // ⚠️ initialize=false：见类注释（写成 true 就等于执行了第三方代码）
            Class.forName(className, false, getClass().getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError missing) {
            log.debug("实现类不可加载：{}（{}）", className, missing.toString());
            return false;
        }
    }

    /**
     * 构造「校验不通过」的结果。
     *
     * @param message 原因
     * @return 结果
     */
    private PluginViews.ValidationView fail(String message) {
        // ⚠️ 用 200 返回、把原因放 body：校验是**动作**，不是错误
        return new PluginViews.ValidationView(false, message, null);
    }

}
