package com.nexora.cicd.application;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.PipelineDefinition;
import com.nexora.cicd.domain.model.PipelineRevision;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.VariableKey;
import com.nexora.cicd.domain.model.VariableValue;
import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import com.nexora.cicd.domain.service.PipelineYamlParser;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 一次 run 执行所需的**上下文装载**（{@code RunOrchestrationService} 的协作类——
 * 从 593 行的编排点里抽出的「装载面」；编排链本身仍只有一处）。
 *
 * <h2>三件事，各自的失败语义不同（调用方据此决定怎么失败）</h2>
 * <ul>
 *   <li>{@link #loadDefinition}：**修订快照**（D201——不是「现在的定义」）；
 *       修订缺失 / 不可解析 → {@code Optional.empty()}（调用方落 FAILED，
 *       步名用 {@code revision-<n>} 哨兵）；</li>
 *   <li>{@link #loadVariables}：租户级打底 → pipeline 级覆盖 → 本次覆盖最高
 *       （**显式分层**——不依赖仓储返回顺序）；</li>
 *   <li>{@link #loadSecrets}：解密全部（失败即抛——调用方在第一步上落 FAILED）。</li>
 * </ul>
 */
@Component("ciRunContextLoader")
public class RunContextLoader {

    private static final Logger log = LoggerFactory.getLogger(RunContextLoader.class);

    /** 无状态纯函数——静态共享（解析器线程安全：内部 mapper 配置后只读）。 */
    private static final PipelineYamlParser PARSER = new PipelineYamlParser();

    private final CiVariableRepository variableRepository;

    private final CiSecretRepository secretRepository;

    private final PipelineRevisionRepository revisionRepository;

    private final GitRepositoryRepository gitRepositoryRepository;

    private final SecretCipher secretCipher;

    /**
     * 构造。
     *
     * @param variableRepository      变量仓储
     * @param secretRepository        秘密仓储
     * @param revisionRepository      修订仓储（定义快照）
     * @param gitRepositoryRepository 仓库仓储（注入仓库 URL / 分支等运行时变量）
     * @param secretCipher            解密（执行期注入秘密）
     */
    public RunContextLoader(
            CiVariableRepository variableRepository,
            CiSecretRepository secretRepository,
            PipelineRevisionRepository revisionRepository,
            GitRepositoryRepository gitRepositoryRepository,
            SecretCipher secretCipher) {
        this.variableRepository = variableRepository;
        this.secretRepository = secretRepository;
        this.revisionRepository = revisionRepository;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.secretCipher = secretCipher;
    }

    /**
     * 变量覆盖的形状校验（**提交前同步**——它会进 {@code NX_VAR_} 前缀的命令文本）。
     *
     * @param override 原始覆盖（可空）
     * @return 校验后的覆盖（保持插入顺序）
     */
    public static Map<String, String> validateOverride(Map<String, String> override) {
        if (override == null || override.isEmpty()) {
            return Map.of();
        }
        Map<String, String> validated = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : override.entrySet()) {
            String key = new VariableKey(entry.getKey()).value();
            String value = new VariableValue(entry.getValue()).value();
            validated.put(key, value);
        }
        return validated;
    }

    /**
     * 装载定义（**修订快照**——{@code run.revisionNo} 直取当时的 YAML）。
     *
     * @param run 运行（用它的 pipelineId + revisionNo）
     * @return 定义；修订缺失或不可解析时为空
     */
    public Optional<PipelineDefinition> loadDefinition(PipelineRun run) {
        Optional<PipelineRevision> revision =
                revisionRepository.findByPipelineAndRevision(run.pipelineId(), run.revisionNo());
        if (revision.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(PARSER.parse(revision.orElseThrow().yamlText()));
        } catch (NexoraException unparsable) {
            // 修订是**保存时已解析通过**的原文——到这里解析失败 = 数据异常（fail-closed）
            log.error(
                    "修订 YAML 无法解析（pipeline {}，修订 {}）", run.pipelineId(), run.revisionNo(), unparsable);
            return Optional.empty();
        }
    }

    /**
     * 装载本次运行绑定的 Git 仓库元数据（未绑定或已被软删时为空）。
     *
     * @param run 运行记录
     * @return Git 仓库
     */
    public Optional<GitRepository> loadRepository(PipelineRun run) {
        if (run.repositoryId() <= 0) {
            return Optional.empty();
        }
        return gitRepositoryRepository.findById(run.tenantId(), run.repositoryId());
    }

    /**
     * 解析本次运行生效的 Git 分支（优先使用触发指定的分支，否则回落到仓库默认分支）。
     */
    public String resolveGitBranch(long tenantId, long repositoryId, String requestedBranch) {
        if (requestedBranch != null && !requestedBranch.isBlank()) {
            return requestedBranch.trim();
        }
        if (repositoryId <= 0) {
            return null;
        }
        return gitRepositoryRepository.findById(tenantId, repositoryId)
                .map(repo -> repo.defaultBranch().value())
                .orElse(null);
    }

    /**
     * 装载本次运行的全部注入变量：内置运行时与 Git 仓库上下文打底 → 租户级 → pipeline 级 → 本次覆盖。
     *
     * @param run        运行记录
     * @param repository 已装载的 Git 仓库（可为空）
     * @param override   本次覆盖（已校验）
     * @return 合并后的变量
     */
    public Map<String, String> loadVariables(
            PipelineRun run, Optional<GitRepository> repository, Map<String, String> override) {
        Map<String, String> merged = new LinkedHashMap<>();
        merged.put("CI_RUN_ID", String.valueOf(run.id()));
        merged.put("CI_PIPELINE_ID", String.valueOf(run.pipelineId()));
        merged.put("CI_REVISION_NO", String.valueOf(run.revisionNo()));
        repository.ifPresent(repo -> {
            merged.put("GIT_REPO_URL", repo.repoUrl().value());
            merged.put("GIT_BRANCH", run.gitBranch() != null ? run.gitBranch() : repo.defaultBranch().value());
            merged.put("GIT_PROVIDER", repo.providerKind().name());
            if (repo.checkoutSecretKey() != null && !repo.checkoutSecretKey().isBlank()) {
                merged.put("GIT_CHECKOUT_SECRET_KEY", repo.checkoutSecretKey());
            }
        });
        if (run.gitBranch() != null && !merged.containsKey("GIT_BRANCH")) {
            merged.put("GIT_BRANCH", run.gitBranch());
        }
        if (run.commitSha() != null) {
            merged.put("GIT_COMMIT_SHA", run.commitSha());
        }
        merged.putAll(loadVariables(run.tenantId(), run.pipelineId(), override));
        return merged;
    }

    /**
     * 变量注入面：租户级 + pipeline 级（后者**覆盖**前者）+ 本次覆盖（最高优先）。
     *
     * @param tenantId 租户
     * @param pipelineId 流水线
     * @param override 本次覆盖（已校验）
     * @return 合并后的变量
     */
    public Map<String, String> loadVariables(
            long tenantId, long pipelineId, Map<String, String> override) {
        Map<String, String> tenantLevel = new LinkedHashMap<>();
        Map<String, String> pipelineLevel = new LinkedHashMap<>();
        for (CiVariable variable : variableRepository.findForScope(tenantId, pipelineId)) {
            if (variable.pipelineId() == null) {
                tenantLevel.put(variable.key().value(), variable.value().value());
            } else {
                pipelineLevel.put(variable.key().value(), variable.value().value());
            }
        }
        Map<String, String> variables = new LinkedHashMap<>(tenantLevel);
        variables.putAll(pipelineLevel);
        variables.putAll(override);
        return variables;
    }

    /**
     * 秘密注入面：解密全部（同名时 pipeline 级覆盖租户级）。
     *
     * @param tenantId   租户
     * @param pipelineId 流水线
     * @return 明文映射（**只应在执行线程内存在**）
     * @throws NexoraException 任一秘密无法解密（密钥版本不匹配 / 密文损坏）
     */
    public Map<String, String> loadSecrets(long tenantId, long pipelineId) {
        Map<String, String> tenantLevel = new LinkedHashMap<>();
        Map<String, String> pipelineLevel = new LinkedHashMap<>();
        for (CiSecret secret : secretRepository.findForScope(tenantId, pipelineId)) {
            String plaintext;
            try {
                plaintext = secretCipher.decrypt(secret.encryptedValue());
            } catch (NexoraException decryptFailure) {
                // SecretCipherException 继承 NexoraException——密钥版本不匹配 / 密文损坏
                throw new NexoraException(
                        CiErrorCode.CI_SECRET_INVALID, "秘密 " + secret.key().value() + " 无法解密");
            }
            if (secret.pipelineId() == null) {
                tenantLevel.put(secret.key().value(), plaintext);
            } else {
                pipelineLevel.put(secret.key().value(), plaintext);
            }
        }
        Map<String, String> secrets = new LinkedHashMap<>(tenantLevel);
        secrets.putAll(pipelineLevel);
        return secrets;
    }

    /**
     * 定义里的第一个步骤名（预启动失败时的失败步名——形状约束要求 FAILED 必有步名）。
     *
     * @param definition 定义
     * @return 第一个步骤名
     */
    public static String firstStepName(PipelineDefinition definition) {
        return definition.stages().get(0).steps().get(0).name();
    }
}
