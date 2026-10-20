package com.nexora.artifact.application;

/**
 * 下载跳转视图（{@code 04} §3.4）。
 *
 * <h2>⚠️⚠️ 两类制品的 {@code downloadUrl} <b>都是 null</b> —— 这是刻意的</h2>
 * <ul>
 *   <li><b>FILE</b>：字节在 M19，本模块<b>不代理</b>（代理 = 第二条下载路径，
 *       而两条路径必然有一条漏掉权限检查 —— {@code 01} D211）。前端拿
 *       {@code storageKey} 去调 M19 的 {@code /storage/objects/download-url}。</li>
 *   <li><b>OCI</b>：⚠️ <b>实现期修正（2026-10-20）</b>：{@code 04} §3.4 原本说
 *       「按配置的 registry 基址拼 Harbor 页面地址」。但平台<b>没有</b> Harbor 的
 *       页面路由权威来源（Harbor 的 {@code /harbor/projects/<段>} 里那一段
 *       既可能是 project <b>名字</b>也可能是 <b>id</b>，取决于版本与 API），
 *       拼错了就是让用户点到一个 404。且「registry 基址」会是<b>第 4 个配置键</b>
 *       （{@code 02} §七 定的是恰好 3 个）。
 *       → 改为只给<b>精确可推导</b>的 {@code pullReference}（{@code docker pull …}），
 *       它由坐标逐字拼成，不可能错。{@code 04} §3.4 已回写。</li>
 * </ul>
 *
 * @param kind          类型
 * @param storageKey    存储键（`OCI` 为 {@code null}）
 * @param downloadUrl   跳转地址（⚠️ 恒为 {@code null} —— 见类注释）
 * @param pullReference `docker pull` 的地址（`FILE` 为 {@code null}）
 * @param hint          下一步该做什么（人话）
 */
public record DownloadView(
        String kind, String storageKey, String downloadUrl, String pullReference, String hint) {

    /**
     * 文件类制品：把取字节的下一步指向 M19。
     *
     * @param storageKey M19 的对象键
     * @return 视图
     */
    public static DownloadView file(String storageKey) {
        return new DownloadView(
                "FILE",
                storageKey,
                null,
                null,
                "请用 storageKey 调 GET /api/v1/storage/objects/download-url?key=… 取预签名地址"
                        + "（需要 storage:download 权限）");
    }

    /**
     * OCI 制品：给精确的拉取命令。
     *
     * @param pullReference `registry/project/repository:tag`
     * @return 视图
     */
    public static DownloadView oci(String pullReference) {
        return new DownloadView(
                "OCI", null, null, pullReference, "镜像请用 docker pull " + pullReference);
    }
}
