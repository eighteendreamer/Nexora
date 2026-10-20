package com.nexora.artifact.domain.model;

/**
 * OCI 镜像坐标（值对象，{@code 02} §四）。
 *
 * <h2>⚠️ 四段而不是 Harbor 的「reference」</h2>
 * <p>Harbor 里 `tag` 与 `digest` 是**二选一**的 `reference`；本模块两者都要：
 * `tag` 让人看得懂，`sha256` 让人能校验内容（{@code 08} §四）。
 * ⚠️ 代价：**tag 与 digest 的对应关系由用户保证** —— 平台不核对（没有 Harbor 凭据，`01` D203）。
 *
 * <h2>⚠️ 不校验「registry 是否可达」</h2>
 * <p>那是网络动作，不是形状校验；且平台没有 Harbor 凭据。
 *
 * @param registry   注册中心主机（如 `harbor.example.com`）
 * @param project    项目（Harbor 的 project）
 * @param repository 仓库名（如 `app/web` —— ⚠️ **允许 `/`**，OCI 的 repository 就是分层的）
 * @param tag        标签（如 `1.2.3`）
 */
public record OciCoordinate(String registry, String project, String repository, String tag) {

    /**
     * 构造（四段都校验形状）。
     *
     * @param registry   注册中心
     * @param project    项目
     * @param repository 仓库
     * @param tag        标签
     */
    public OciCoordinate {
        registry = ArtifactShapes.requireNoWhitespace(registry, "registry");
        project = ArtifactShapes.requireNoWhitespace(project, "project");
        // ⚠️ repository 允许 `/`（OCI 的仓库名是分层的），但其它规则相同
        repository = ArtifactShapes.requireNoWhitespace(repository, "repository");
        tag = ArtifactShapes.requireNoWhitespace(tag, "tag");
    }

    /**
     * 拼成 `registry/project/repository:tag`（`docker pull` 的形态）。
     *
     * @return 拉取地址
     */
    public String pullReference() {
        return registry + "/" + project + "/" + repository + ":" + tag;
    }
}
