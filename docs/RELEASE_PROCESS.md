# 发布流程：开发目录与发布目录分离

> 目的：让日常开发（含半成品、实验分支、临时文件）与 GitHub 发布彻底隔离。
> 开发目录随便折腾；**只有发布目录能接触 GitHub**。

## 一、两个目录的职责

| 目录 | 角色 | 允许的操作 |
|---|---|---|
| `D:\OPEN\DSP` | **开发目录**（唯一开发入口） | 任意提交、分支实验、`rebase`、`reset`、临时文件 |
| `D:\OPEN\DSP-GITHUB` | **发布镜像**（唯一推送出口） | 只接受 `tools/publish_sync.ps1` 同步进来的快照；禁止手改代码 |

## 二、同步内容规则

### 硬性要求（不可妥协）

**发布镜像里不允许存在任何被排除的文件或文件夹。**

- `robocopy /XD /XF` 只跳过**源侧**；目标里已存在的排除项**不会**被自动删除；
- 因此 `tools/publish_sync.ps1` 在每次同步后**强制剪枝**：删除目标中的排除目录、排除文件、
  以及残留的空目录（只保留镜像自身的 `.git`）；
- 手工操作镜像时同样禁止放入这些内容；一旦发现残留，立即删除并重跑脚本；
- 该规则同时写入项目 skill `dsp-release-sync`，任何自动化流程都必须遵守。

### 会同步（发布必需）

`app/`、`core/`、`integration/`、`scripts/`、`.github/`、`gradle/`、
`tools/`（**仅代码，不含截图**）、`*.gradle*`、`gradlew*`、`README.md`、`LICENSE`、
`THIRD-PARTY-NOTICES.md`、`.gitattributes`、`.gitignore`、`licenses/`、
**发布类文档（根目录）**：`PRIVACY_POLICY.md`、`RELEASE_NOTES.md`

> 发布类文档已从 `docs/` 迁到仓库根目录，`docs/` 整目录排除后它们仍能随仓库发布。
> `EQ_USER_MANUAL.md` 与 `M8_MULTIBAND_USER_GUIDE.md` 属内部使用手册，**仅本地保留、不上传**。

### 不同步（开发产物 / 敏感文件 / 本地文件）

| 排除项 | 原因 |
|---|---|
| `build/`、`.cxx/`、`.gradle/`、`.kotlin/` | 构建产物 |
| `.codebuddy/`、`.idea/` | IDE / AI 工具数据 |
| `node_modules/` | 前端依赖 |
| `keystore/`、`*.jks`、`*.keystore`、`keystore.properties` | **签名材料，永不入库** |
| `dist/`、`*.apk` | 历史安装包，用 Release 附件分发 |
| `local.properties` | 本机 SDK 路径 |
| `*.log` | 运行日志 |
| `AGENTS.md`、`README.public.md` | 本地工作文件，不属于发布内容 |
| **`docs/`** | **开发笔记（设计/计划/路线图/评估），不上传远端** |
| **`CHANGELOG.md`** | **内部变更履历，不上传远端** |
| **`EQ_USER_MANUAL.md`**、**`M8_MULTIBAND_USER_GUIDE.md`** | **内部使用手册，仅本地** |
| **`tools/` 下的图片**（`*.png`/`*.jpg`/`*.jpeg`/`*.gif`/`*.webp`/`*.bmp`） | **取证/调试截图，仅本地** |

> 注意：图片剪枝**只作用于 `tools/`**，不用全局 `*.png` 过滤——否则会误删 `app/src/main/res/**` 的应用图标。
> `docs/` 整目录排除后，`README.md` 中指向 `docs/**` 的链接在远端会失效（本地开发不受影响）。

## 三、标准推送流程（顺序不可颠倒）

```
① 开发目录验证
   - Kotlin/UI 改动：gradlew :app:assembleDebug
   - native 改动：tools/host-harness/build_host.bat（ALL PASS）
   - 新增/改动 DSP 节点：python scripts/check_node_replay.py（零退出）

② 开发目录提交
   - git add <本次改动文件>（不要 git add -A）
   - git commit -F <UTF-8 消息文件，放仓库外>

③ 开发目录打 tag（仅发版时）
   - git tag -a vX.Y.Z -m "..."

④ 运行同步脚本（唯一入口）
   - .\tools\publish_sync.ps1 -Version vX.Y.Z
   - 远端未配置时用 -NoPush

⑤ 发布镜像补 tag（仅发版时）
   - cd D:\OPEN\DSP-GITHUB; git tag -a vX.Y.Z -m "..."; git push origin vX.Y.Z

⑥ 校验
   - 镜像内无任何排除项（脚本已强制）
   - GitHub 页面确认最新 commit 与 tag
```

## 四、必须遵守的规则

1. **只在开发目录改代码**。镜像里发现的任何问题，回开发目录改，再同步。
2. **发布镜像单线**：只有 `main`（或 `master`，按远端设置），不建 feature 分支。
3. **历史独立**：镜像是全新首版，不继承开发历史；每个 `sync:` 提交对应一个开发快照。
   **不要从开发目录直接 `git push` 到远端**；推送统一走脚本。
4. **同步前开发目录必须干净**（脚本会二次确认）。
5. **行尾由 `.gitattributes` 统一**：`*.kt` 存 LF、`*.bat/*.cmd/*.ps1` 存 CRLF；`git add` 自动规范化。
6. **签名文件永不入库**（排除列表 + `.gitignore` 双保险）。
7. **发布目录不装 IDE**，避免 `.idea/` 污染。
8. **tag 两处同名**：开发目录与发布目录打同一个 `vX.Y.Z`。

## 五、回滚

| 场景 | 操作 |
|---|---|
| 镜像刚提交、需要撤回 | `git revert <commit>` 后 `git push`，**不要 force push** |
| 开发目录改错了 | 正常 `git revert` 或新提交修复，不要重写已同步过的历史 |
| 镜像内容异常/被污染 | 删除镜像目录，重新 `git init` + 跑脚本；或 `git clone` 远端后重跑 |

## 六、首次初始化（独立首版，无历史）

```powershell
# 1. 清空镜像目录（如有旧内容）
Remove-Item D:\OPEN\DSP-GITHUB -Recurse -Force

# 2. 跑同步脚本（自动 git init + 镜像 + 剪枝 + 首次提交；无远端时用 -NoPush）
.\tools\publish_sync.ps1 -Version vX.Y.Z -NoPush
```

首次执行后：镜像是只有 1 个提交（`sync: ...`）的独立仓库。配好远端后：

```powershell
cd D:\OPEN\DSP-GITHUB
git remote add origin <新仓库地址>
git push -u origin HEAD
```

> 之后日常发布只需重复「跑脚本」。

## 七、Gitee 展示页（第三个仓库，只发 3 个文件）

Gitee 仅作为**展示页**，不上传代码：

| 项 | 值 |
|---|---|
| 目录 | `D:\OPEN\DSP-GITEE`（独立仓库，分支 **`master`**） |
| 远端 | `https://gitee.com/jiangjie977/Sonicraft-DSP.git` |
| 内容 | `README.md`、`LICENSE`、`RELEASE_NOTES.md`——**就这三个** |
| 脚本 | `.\tools\publish_gitee.ps1 -Version vX.Y.Z`（支持 `-DryRun` / `-NoPush`） |

脚本每次从开发目录重新生成，保证不脱节：

- `README.md`：把 `PRIVACY_POLICY.md`、`THIRD-PARTY-NOTICES.md` 的相对链接改写成
  GitHub 绝对 URL（这两个文件不在 Gitee）；`RELEASE_NOTES.md` 是本地文件，保留相对链接；
  标题下插入「本页为 Gitee 展示页」横幅；
- `LICENSE`、`RELEASE_NOTES.md` 直接复制。

**合规**：GPL-3.0 只要求「获得二进制者能取得源码」，单一权威仓库（GitHub）+ README 内的
源码地址即可，无需在 Gitee 复制代码。

**分支注意**：Gitee 新建仓库默认分支是 `master`（不是 `main`）；脚本初始化时即用 `master`，
首次对接已有 `main` 仓库时用 `git push origin main:master` 映射一次，再 `git branch -M master`。

**发版顺序**（三条命令）：

```powershell
.\tools\publish_sync.ps1   -Version vX.Y.Z -Tag vX.Y.Z   # ① GitHub 全量 + tag
.\tools\publish_gitee.ps1  -Version vX.Y.Z               # ② Gitee 三文件
```

## 八、用户配置的升级兼容（发版前必查）

用户全部效果参数存在 `SharedPreferences`，靠 `ConfigBackup` 导出/导入：

- **导出**：`下载/Sonicraft/sonicraft_config_<时间戳>.json`（公共目录，卸载/清数据都不丢）
- **导入**：同一目录选文件；`version <= FORMAT_VERSION` 一律放行
- 另有一份自动备份在 `Android/media/<pkg>/Sonicraft/autobackup.json`（**注意：本 ROM 的
  `pm clear` 与卸载会清掉它**，只能兜「崩溃/数据损坏」，不能兜卸载）

**发版前检查清单**：

| 项 | 要求 |
|---|---|
| 新增 prefs 键 | 无需迁移，老备份导入后取默认值 |
| **重命名 prefs 键** | **必须**在 `ConfigBackup.KEY_MIGRATIONS` 补 `"旧键" to "新键"`，否则用户设置静默丢失 |
| 改 JSON 结构 | 递增 `ConfigBackup.FORMAT_VERSION`（导入端只拒绝更高版本） |
| 单测 | `:app:testDebugUnitTest` 全绿（`ConfigBackupTest` 覆盖版本兼容/迁移表/往返） |
| 真机冒烟 | 「导出 → 导入 → 重启」走一遍，确认关键参数与脉冲库选择都在 |

**脉冲文件不在 JSON 里**：导出只记录 `irFiles` 文件名清单（用于导入时提示缺件），
音频文件本身要用户另行拷贝。
