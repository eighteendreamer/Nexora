# Nexora_Storage　M19　参考项目

> 承接前八份。依据：**§53（开源项目参考规则）** / **§54（参考项目清单）** / §29。
> ⚠️ 本稿**不含任何代码片段**（连「改写过的」也不含）—— 见 §一。

---

## 一、⚠️ 先复述 §53 的规则（**它比 License 更严**）

§53 原文要求记录：`项目 / 模块 / 参考项目 / GitHub / License / 参考(Domain·UI·API·Workflow·Data Model) / 不采用 / 原因`。

**并沿用 M10/M11 已经确立的那条更严的规则**：

> **不复制任何参考项目的代码，无论它的 License 是什么。**

**判据**：**License 决定「法律上能不能抄」，项目规则决定「工程上该不该抄」。**

> ⚠️ **本稿因此不包含任何代码片段**，所有内容都是**结论性描述**，且标注核实来源与日期。

---

## 二、⭐ License 核对 —— **本模块的核心结论在这里**

| 项目 | License | 核实方式（2026-10-06） |
|---|---|---|
| **MinIO 服务端 / 网关 / 客户端（SDK）** | ⚠️⚠️ **AGPL-3.0** | MinIO **官方博客**原文：「MinIO **服务器、网关和客户端**的许可证现在是 **AGPL v3**」（2021 年随 `RELEASE.2021-05-11T23-27-41Z` 变更；少量 Apache-2.0 代码留在各自的 `-contrib` 文件里） |
| **AWS SDK for Java v2**（`software.amazon.awssdk:s3`） | ✅ **Apache-2.0** | 沿用 AWS 官方 SDK 的既有许可 |
| **S3 API 本身** | — | **协议**，不是代码 |

### 2.1 ⚠️⚠️ 这决定了 SDK 选型：**不用 MinIO 的 Java SDK**

| 选项 | License | 结论 |
|---|---|---|
| `io.minio:minio`（MinIO Java SDK） | ⚠️ **AGPL-3.0** | ❌ **不采用** —— 引入它会让**整个后端**落入 AGPL 的传染范围 |
| `software.amazon.awssdk:s3`（AWS SDK v2） | ✅ **Apache-2.0** | ✅ **采用** |

> ⚠️ **这是 `01-module-design` D1 的 License 依据**（那一稿只写了「5 个 Provider 都是 S3 兼容」，
> **没有写 License** —— 本稿补上，而它比技术理由**更硬**）。
>
> ⚠️ **但「MinIO 是 AGPL」不等于「不能用 MinIO」**：
> 我们**只通过 S3 API 与它通信**（**网络调用**），
> 而 AGPL 的网络条款约束的是「**把修改后的程序作为网络服务提供**」，
> **不约束它的客户端**。→ **用 MinIO 做开发/自建存储没有许可问题**；
> 有问题的只是「**把它的 SDK 链进我们的代码**」。

### 2.2 ⚠️ 一个**不能写**的理由

⚠️ 检索中看到一些文章暗示「MinIO SDK 已被弃用」，而**本次核实的一手材料（一份真实的迁移计划）明确未提及任何弃用状态**。
→ **本稿不写「MinIO SDK 已弃用」** —— 那是**未核实**的说法。

> ⚠️ 这正是 `MEMORY.md` **1.16** 的形态：**理由错了、结论却对**（我们确实不用它，但**不是因为弃用**）。
> **只写结论不写理由，比写一个错理由强**；而**写对理由，比两者都强**。

---

## 三、参考：**S3 API 与 MinIO**（§54 给的那一项）

§54 原文：`| M19 | Storage | P2 | Bucket、Object、上传下载 | S3/MinIO |`

⚠️ **但 S3/MinIO 是「产品」而不是「可借鉴代码的开源项目」** ——
它们给的是**接口语义**，而不是可读的实现。因此本模块的借鉴方式与 M06–M11 不同：

| 借鉴什么 | 从哪来 | 落到本模块的哪一处 |
|---|---|---|
| **对象键的语义**（key 是唯一的身份，桶是命名空间） | S3 API 规范 | `02-domain-model` §4.1 的 `ObjectKey` |
| **预签名 URL 的语义**（**凭据内嵌在 URL 里、有时效、不可撤销**） | S3 API 规范 | `01-module-design` D7 / `06-event-contract` §五 |
| **分片上传的三段式**（`CreateMultipartUpload` → `UploadPart` → `CompleteMultipartUpload`） | S3 API 规范 | `01-module-design` D6 / `04-api-contract` §3.1–3.3 |
| **path-style 与 virtual-hosted-style 两种寻址** | S3 API 规范 | `01-module-design` D1（MinIO/Ceph **必须** path-style） |
| **「目录」在前缀里，不在实体里** | S3 API 规范 | `00-scope` D4（**不建 `folder` 表**） |

> ⚠️ **第 5 条是本模块最受益的一条借鉴**：
> 「对象存储没有目录」这件事**在 S3 的 API 设计里就已经回答了** ——
> `ListObjectsV2` 的 `delimiter` 参数说明**目录是查询时的投影，不是存储时的实体**。
> 若没有这一条，很容易按「文件系统」的直觉去建 `folder` 表。

---

## 四、⭐ 一个**真实的迁移方案**（GitHub 上找到的，2026-10-06）

**来源**：`github.com/pinpols/file-batch-system` → `docs/plans/2026-06-06-migrate-minio-sdk-to-aws-sdk-v2.md`

⚠️ **它是一份「执行计划」而不是「理由说明」** —— 文档**没有论述为什么要迁移**
（只说「本对话已批准的 3 决策」）。**本稿如实标注这一点**，只借鉴它给出的**方法映射**：

| 借鉴点 | 内容 | 对本模块的意义 |
|---|---|---|
| ⚠️ **presigner 是<u>独立的 bean</u>** | MinIO SDK 在 client 上直接 presign；AWS SDK v2 要**单独构造 `S3Presigner`** | → 本模块的 `S3CompatibleStorageProvider` 要注入**两个**对象（`S3Client` + `S3Presigner`），不是一个 |
| ⚠️ **path-style 必须<u>显式</u>开启** | `forcePathStyle(true)` / `pathStyleAccessEnabled(true)` —— AWS SDK v2 **默认 virtual-hosted-style**，而 MinIO/Ceph 需要 path-style | → `01-module-design` D1 的「每组参数」里 **path-style 是必填项**，不是可选项 |
| ⚠️ **异常模型不同** | MinIO：`ErrorResponseException.errorResponse().code()`；v2：`S3Exception.awsErrorDetails().errorCode()` + 类型化异常（`NoSuchKeyException` / `NoSuchBucketException`） | → `stat(key)` 的「不存在」判定要**认 v2 的异常类型**，不能照搬 MinIO 的写法 |
| **`ResponseInputStream` 是 `InputStream` 的子类** | 该文档特意标注以保证签名兼容 | → ⚠️ **与本模块无关**：本模块**刻意不给** `get(): InputStream`（`00-scope` D10） |
| **`listObjects` → `listObjectsV2`** | v2 用 V2 API | → 与本模块**无关**（本模块不列举对象，`00-scope` §六） |

> ⚠️ **该方案也迁移了「服务端不动、只换客户端」** ——
> 这与本模块的结论一致：**MinIO 可以继续作为服务端**（§2.1 的 AGPL 分析）。

---

## 五、⚠️ 本模块**不采用**的清单

| # | 不采用 | 原因 |
|---|---|---|
| 1 | **MinIO Java SDK** | ⚠️ **License**（AGPL-3.0 传染）—— 见 §2.1 |
| 2 | **任何参考项目的代码** | §53：**无论 License 一律不抄** |
| 3 | **「对象浏览器」类 UI** | `07-ui-pages` §二 —— §34 没给存储页面，且会造成「只能传不能关联」的死胡同 |
| 4 | **`folder` 表 / 目录移动改名** | `00-scope` D4 —— S3 的 `delimiter` 已经说明目录是投影不是实体 |
| 5 | **服务端代理上传/下载** | `00-scope` D5/D6 |
| 6 | **对象级 ACL** | `00-scope` D8 |
| 7 | **存储层级转换（IA/Glacier）** | `00-scope` D9 —— 云厂商特有，R2/MinIO 无等价物 |

---

## 六、⚠️ 本模块**没有**新增参考项目（**说明理由**）

§54 给 M19 的参考是 **S3/MinIO**，本稿**沿用，没有另找**。理由：

1. **§54 的清单是权威** —— M06–M11 都遵循「§54 给什么就用什么」；
2. ⚠️ **本模块的功能面窄**（元数据 + 签名），而 **S3 规范已经覆盖了它的全部语义**；
3. ⚠️ **另找开源项目会引入 License 审查负担**，而**收益不明** ——
   本模块**没有**「领域模型怎么设计」「工作流怎么编排」这类需要借鉴的问题
   （它只有 **1 个聚合**、**0 个页面**、**3 个事件**）。

> ⚠️ **判据：参考项目的价值在于「它解决了我解决不了的问题」。**
> 本模块的问题（**怎么用 S3 兼容 API**）**已有权威答案**（S3 规范 + 官方 SDK），
> **再找第三方项目只是增加审查面**。

---

## 七、下一步

1. **本稿待你确认** —— 特别是：
   - **§2.1 不用 MinIO Java SDK（AGPL-3.0）**，改用 AWS SDK v2（Apache-2.0）；
   - **§2.2 不写「MinIO SDK 已弃用」**（未核实）；
   - **§四 只借鉴方法映射**，且该方案**未论述迁移理由**（如实标注）。
2. 确认后写 `09-test-plan.md`（测试计划）—— **9 份里的最后一份**。
3. ⚠️ **迁移文件（`V1900`）与代码在 `09` 之后才写**。

> ⚠️ **本稿只做参考项目分析，不含实现**。实现结构见 `01-module-design.md`。
