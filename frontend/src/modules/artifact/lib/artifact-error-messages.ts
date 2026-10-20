/**
 * Nexora_Artifact 的展示层错误文案（**只补「然后我该做什么」**）。
 *
 * ## ⚠️⚠️ 它不是后端文案的副本
 *
 * 与 M06–M20 同一纪律：后端 `ArtifactErrorCode` 的 `message` 已是一句可读中文，
 * 但它回答不了「**我该改哪里**」。例如「版本已存在」—— 用户需要知道
 * 「版本不可覆盖，请换一个版本号」而不是「请重试」。
 *
 * ⚠️ **没有映射的码回落后端 `message`**（设计内行为，不是缺口）。
 *
 * ⚠️ **20 个码里只映射 19 个**：`ARTIFACT_STORAGE_KEY_REQUIRED` **刻意不映射** ——
 * 它只可能来自「前端漏传 `storageKey`」，那是**程序错误**，不是用户能犯的错；
 * 给它写文案等于给一个用户永远看不到的码做翻译（`07` §7.3 已登记这条差异）。
 */
import { errorCodeOf } from "@/lib/api-client";

/** 错误码 → 「事实 + 下一步」。 */
export const ARTIFACT_ERROR_MESSAGES: Record<string, string> = {
  ARTIFACT_REPOSITORY_NOT_FOUND:
    "制品仓库不存在。请刷新仓库列表；若刚被删过，它可能已不在本租户下。",
  ARTIFACT_REPOSITORY_NAME_DUPLICATE: "已存在同名制品仓库。换个名字，或直接编辑已有的那个仓库。",
  ARTIFACT_REPOSITORY_DISABLED:
    "该仓库已停用。先到「制品仓库」页把它启用，或登记到别的仓库；已登记的制品不受影响。",
  ARTIFACT_REPOSITORY_KIND_LOCKED:
    "仓库类型建后不可改。请新建一个另一种类型的仓库（OCI 与文件不能混在同一个仓库里）。",
  ARTIFACT_NOT_FOUND: "制品不存在。它可能已被删除；已删除的制品不再出现在列表与详情里。",
  ARTIFACT_VERSION_EXISTS:
    "该仓库下已存在这个版本。版本不可覆盖 —— 请换一个版本号（例如加构建号 `-b2`）。",
  ARTIFACT_ALREADY_DELETED: "该制品已被删除。刷新页面查看最新状态；删除是一次性的。",
  ARTIFACT_NAME_INVALID: "名称不合法。名称不能为空、不超过 64 字符、不含控制字符。",
  ARTIFACT_VERSION_INVALID:
    "版本号不合法。只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符（例如 `1.2.3` 或 `1.2.3-rc.1`）。",
  ARTIFACT_CHECKSUM_INVALID:
    "校验和不合法。sha256 必须是 64 位十六进制；由前端对文件计算（上传对话框会自动算）。",
  ARTIFACT_SIZE_INVALID:
    "文件大小越界。上限见「限额」（默认 2 GiB，租户可收紧）；超过上限请改用分片或外部制品库。",
  ARTIFACT_FILE_TYPE_INVALID:
    "文件类型不合法。只能是 JAR / ZIP / TAR / BINARY / APK / DEB / RPM 之一。",
  ARTIFACT_OCI_COORDINATE_INVALID:
    "OCI 坐标不合法。四段（registry / project / repository / tag）都要填，且不能含空白。",
  ARTIFACT_KIND_MISMATCH:
    "制品类型与仓库类型不一致。OCI 仓库只收镜像坐标，文件仓库只收文件 —— 请换一个匹配的仓库。",
  ARTIFACT_STORAGE_NOT_READY:
    "字节还没到齐。等上传完成（状态变成 READY）再点「登记」；文件大时请稍等片刻。",
  ARTIFACT_STORAGE_UNAVAILABLE:
    "对象存储模块当前不可用。这是平台侧问题（缺少存储模块），不是你填错了 —— 请联系平台管理员。",
  ARTIFACT_SOURCE_RUN_NOT_FOUND:
    "来源构建不存在或不属于本租户。检查 run id；留空也是允许的（只是少了溯源信息）。",
  ARTIFACT_RETENTION_INVALID: "保留天数越界。填 0 表示永久保留；上限见「限额」。",
  ARTIFACT_VERSION_CONFLICT: "数据已被他人修改。刷新页面拿到最新版本号后重试。",
};

/**
 * 把任意错误翻成一句可操作的中文。
 *
 * ⚠️ 顺序：**先认码，再认 message**。反过来会让「后端改了一句文案」把
 * 精心写好的「下一步」覆盖掉。
 *
 * @param error 捕获到的错误
 * @returns 展示文案
 */
export function describeArtifactError(error: unknown): string {
  const code = errorCodeOf(error);
  if (code !== null) {
    const mapped = ARTIFACT_ERROR_MESSAGES[code];
    if (mapped !== undefined) {
      return mapped;
    }
  }
  if (error instanceof Error) {
    return error.message;
  }
  return "请求未能完成，请稍后重试。";
}
