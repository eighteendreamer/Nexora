/**
 * 计算文件的 sha256（`07` §3.4 的第 ⓿ 步）。
 *
 * ## ⚠️⚠️ 为什么由**前端**算
 *
 * 后端**拿不到字节**（字节直传对象存储，`01` D211）—— 它无法自己算校验和。
 * 因此 `sha256` 是**客户端声明**，后端只能做形状校验（64 位小写 hex）。
 *
 * ## ⚠️ 算不出来时必须**阻止提交**
 *
 * `crypto.subtle` 只在**安全上下文**（https / localhost）可用。拿不到它时
 * **不能**提交一个假校验和（例如全 0）—— 那会让「校验和是制品身份」这件事失效，
 * 而且**没有任何报错**。这里抛出可读错误，由对话框展示并禁用提交。
 */

/**
 * 计算一个文件的 sha256（小写 hex）。
 *
 * @param file 文件
 * @returns 64 位小写十六进制
 * @throws Error 当前环境不支持 `crypto.subtle`（非安全上下文）
 */
export async function sha256OfFile(file: File): Promise<string> {
  const subtle = globalThis.crypto?.subtle;
  if (subtle === undefined) {
    throw new Error("当前环境无法计算校验和（需要 https 或 localhost）—— 请在安全上下文中打开本页");
  }
  const buffer = await file.arrayBuffer();
  const digest = await subtle.digest("SHA-256", buffer);
  return Array.from(new Uint8Array(digest))
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}
