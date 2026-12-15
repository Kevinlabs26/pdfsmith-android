# PDF Smith — Android

No ads. No account. Files never leave your phone.

## 这一版做了什么（基于竞品逆向的 5 条修正）

对 7 个 F-Droid PDF 竞品做了静态逆向（报告在 `../recon/逆向分析报告.md`），
按里面的结论改了这一版：

| # | 修正 | 依据 |
|---|---|---|
| 1 | `TaskEntity` 增加 `requestedTargetBytes` / `metTarget` / `interrupted` | Folio 的 `exp_*` 与 `out_*` 分离设计，`out_target_met` 独立落库 |
| 2 | 压缩档位从 5 档改为 **High / Balanced / Small + 可选体积上限** | Folio 的 quality 三档 + size_custom，PaperKnife 也是两档 |
| 3 | 未达标文案改成**两条可执行路径**，不写"失败" | Folio `result_try_bw` / `result_remove_pages` |
| 4 | 进度提示写出具体目标：`Fitting under 2 MB…` | Folio `processing_fitting` |
| 5 | 纯文字 PDF 压不动时**显式解释原因** | PDF Toolkit `compress_note_optimized` |

额外加的差异化功能（报告里指出的空缺）：

- **压缩前估算**：改参数就自动重算，显示「x MB → ~y MB，小 78%」，基于采样 2 页外推。PaperKnife 有类似交互，但它没做端上采样估算。
- **上次没做完的任务**：Worker 先落一条 `RUNNING`，App 被杀后下次启动标成 `INTERRUPTED`，History 里如实显示。7 个竞品里只有 Folio 有 `export_interrupted`。
- **压缩未达标 → 一键带着文件跳 Organize 删页**，闭环掉「压缩救不回来」的场景。

## 已实现

| 功能 | 入口 | 引擎 |
|---|---|---|
| 压缩（3 档质量 + 可选 50KB–50MB 上限 + 预估） | Home → Compress | `PdfRenderer` 栅格化 + `JPEGFactory` 嵌入，13 档 DPI/质量阶梯 |
| 合并（可调顺序、可删） | Home → Merge | PDFBox `importPage` |
| 拆分（`1-3,7,9-` 页码范围） | Home → Split | PDFBox + `PageRange` |
| 页面管理（重排 / 旋转 / 删除） | Home → Organize | PDFBox + `PdfRenderer` 缩略图网格 |
| 历史（压缩率、达标状态、未完成提示） | 底部 History | Room |
| 接收其他 App 分享的 PDF | 系统分享面板 | 1 个进 Compress，多个进 Merge |

未实现：OCR、填表、签名、涂黑、加密、打印。

## 上一轮新加的：OCR + 填表 + 签名

| 功能 | 入口 | 实现 |
|---|---|---|
| **OCR 加文字层** | Home → OCR | ML Kit 端上识别；在每页上叠一层 `renderMode=NEITHER` 的不可见文字，页面视觉不变但可搜索可复制 |
| **OCR 只取文本** | 同上，切模式 | 不写回 PDF，只抽文字，可复制 / 存 txt |
| **填表** | Home → Fill & Sign | PDFBox `AcroForm`：文本框、复选、单选、下拉、列表 |
| **手写签名** | 同上 | 画板采集 → 白底转透明 PNG → 点击页面放置，可调大小 |
| **签名复用** | 同上 | **全名签名与首字母分开存**，AES-GCM 经 Android Keystore 加密 |

### 为什么签名要拆成"全名"和"首字母"

逆向 PdfCraft 时发现的：它把 `signature` 和 `initials` 作为两个独立持久化项。
欧美签合同要全名，翻页小签（initial each page）只要缩写。这是一个真实使用习惯，
不做的话用户每页都得重画一遍。

### OCR 的几个技术要点

- **用 ML Kit 不用 Tesseract**：竞品 PDF Toolkit 为 OCR 付了 15.8MB / 4 个 ABI 的体积代价（`libtesseract.so` + `libleptonica.so`）。ML Kit bundled 版约 4MB 单 ABI，精度更高。
- **渲染 150 DPI** 给识别器：太高慢，太低认不准。
- **文字层用 `RenderingMode.NEITHER`**：PDF 规范里这个模式让文字参与搜索但不绘制，所以页面看起来完全没变。
- **坐标要翻转**：屏幕坐标原点在左上，PDF 在左下，`y = boxH - top * boxH`。
- **超宽行缩小字号而不是截断**，否则文字被 PDF 裁掉、搜索只能搜到半句。
- 目前只支持**拉丁语系**。中文需换 `ChineseTextRecognizerOptions`，会多 3MB 模型。

### 签名存储为什么走 Keystore

签名图属于生物特征类数据，不该明文躺磁盘，也不该进云备份。
`SignatureStore` 用 Android Keystore 里的 AES-GCM 密钥加密后写 SharedPreferences；
Keystore 不可用时**选择不存**，而不是降级成明文。

---

## 最后一批：涂黑 / 密码 / 水印页码

| 功能 | 入口 | 实现 |
|---|---|---|
| **涂黑（真遮盖）** | Home → Redact | 栅格化整页 + **删除原内容流** + 刷黑指定区域；另有「按文字搜索」模式（OCR 找词后自动涂） |
| **密码** | Home → Password | PDFBox `StandardProtectionPolicy`，AES-128；可加锁也可移除密码；可设打印/复制/修改/注释四项权限 |
| **水印** | Home → Watermark | 可调字号/透明度/角度/颜色/平铺，用 `PDExtendedGraphicsState` 做真透明度 |
| **页码** | 同上，切模式 | 4 种格式、4 个位置、可跳过首页、可设起始值 |

### 涂黑是这个 App 最重要的一件事

逆向报告里我写过：**7 个竞品没有一个做真遮盖**。

「在 PDF 上画个黑块」是错的。黑色矩形画上去，**下面的文字仍然在文件里**，
用任何阅读器选中、复制，或 `pdftotext` 都能读出来。真实世界因此泄露过大量敏感文件。

正确做法只有一条路：**栅格化**。

```kotlin
// 1. 高 DPI 渲染整页成位图
// 2. 在位图上把敏感区域刷成纯黑
// 3. ★ 删掉页面原有的所有内容流 —— 这一步不做，等于没涂
target.cosObject.removeItem(COSName.CONTENTS)
target.cosObject.removeItem(COSName.ANNOTS)   // 注释里也可能有敏感文本
// 4. 把涂改后的位图作为唯一内容写回去
```

代价：该页变成图片，文字不可选中。这是安全性的必然成本，UI 里用红框明确写了。
**不告诉用户，用户会以为这是 bug。**

### 水印只支持拉丁字符（这是有意为之）

`PDType1Font.HELVETICA` 只能用 WinAnsi 编码，`showText("中文")` 会抛异常并让整页失败。
想做中文水印必须嵌入 TrueType 字体（几百 KB）。

第一版不嵌，但**不能让它崩**：`sanitizeForWinAnsi()` 把不支持的字符换成 `?`，
UI 用 `supportsText()` 提前告诉用户。

### 页码的排版细节

- 文字宽度按 `字符数 × 字号 × 0.5` 粗估（Helvetica 平均字宽）。
  精确测量要用 `font.getStringWidth() / 1000 * fontSize`，但那要处理异常，粗估够用。
- 水印居中要先平移到目标点、再按 `halfWidth * cos/sin` 回退 —— PDFBox 没有
  「以某点为中心旋转文字」的 API，得自己算矩阵。
- 字号用**页面宽度比例**而不是绝对磅值，换纸型才不会被挤爆。

## 环境要求

- Android Studio Ladybug+（AGP 8.7.3）
- JDK 17（Studio 自带）
- Android SDK 35 + Build-Tools 35
- 设备或模拟器 Android 7.0 (API 24)+

## 首次构建

仓库里没有 `gradle-wrapper.jar`（二进制不便随源码分发）：

**A. Android Studio（推荐）**：`File → Open` 选 `PdfSmith` 目录，提示 wrapper 缺失时点 OK，装好 API 35，`Sync`。

**B. 命令行**：
```bash
gradle wrapper --gradle-version 8.9
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

## 验证状态（本轮实际执行过的）

本机无 Android SDK，**完整编译未执行**。执行过的检查：

| 检查 | 结果 |
|---|---|
| `PageRange` 单独编译 + 运行 15 个测试 | **15 passed, 0 failed**（真实执行，真编译真运行） |
| Kotlin 编译器全量语法解析 | 无未解决语法错误 |
| `strings.xml` 96 个定义 vs 83 个引用 | 0 缺失 |
| 字符串格式化参数个数匹配 | 0 不匹配 |
| 所有 XML 语法 | 全部通过 |
| Kotlin 括号配平 / import 位置 | 全部通过 |
| 版本目录 `libs.*` 引用对应 | 19/19 |

加入 OCR / 填表 / 签名后重跑：`strings.xml` 137 个定义 vs 119 个引用，**0 缺失、0 参数不匹配**。

### 这一轮修掉的真实编译错误

1. **`SignEngine.apply` 缺返回值** — `return` 写在 `use {}` 里面，外层 `try` 无返回值。改成 lambda 末行返回。
2. **`SignatureStore` 的 `.edit().remove(k).apply()`** — Kotlin 把 `apply()` 解析成作用域函数 `apply { block }`，报 "no value passed for parameter 'block'"。改成显式 `val editor = ...; editor.remove(k); editor.apply()`。
3. **`Tab` 名称冲突** — Compose Material3 的 `Tab` 与我的私有 enum `Tab` 撞名。enum 改名 `SigTab`，import 加别名 `as M3Tab`。
4. **`android.graphics.Path.isEmpty` 是方法不是属性** — 有 4 处写成 `path.isEmpty`，改成 `path.isEmpty()`。
5. **`SnapshotStateMap.forEach { (k, v) -> }` 解构歧义** — `component1`/`component2` 有多个候选。改用 `for (e in map.entries)`。
6. **`buildCurrentPng` 恒返回 null** — 早期版本用 Compose `Path` 却想交给 `android.graphics.Canvas`，两者不兼容。改成全程用 `android.graphics.Path` 采集，屏上渲染时 `asComposePath()`。

### 涂黑/密码/水印这一轮修掉的

1. **`SecurityEngine` 的 `val permissions` 重复赋值** — `StandardProtectionPolicy(...).apply { permissions = ap }`，但 `permissions` 是 `val`，只能在构造时传。删掉那行。
2. **`annotations.remove(it)` 解析到已弃用的 `remove(index: Int)`** — Kotlin 把 `MutableList.remove(T)` 错配到索引重载，且边遍历边删会乱。改成先收集到临时列表再统一删。
3. **`RedactEngine.Region` 内嵌导致不可测** — 抽成独立文件 `RedactRegion.kt`，不依赖任何 Android 类，现在能脱离设备编译和测试。
4. **浮点相等断言是测试的 bug** — `0.6f - 0.2f == 0.40000004`，不是 `0.4f`。这是 IEEE 754 规格，不是代码问题。测试改用容差比较 `1e-5f`。

### 本轮修掉的真实编译错误

1. **`PageRange.kt` 空字符字面量** — `.replace(' ', '')` 第二个参数是空字符，Kotlin 不允许。改成 `""`。这是上一轮就存在的错误，会直接编译失败。
2. **`CompressWorker` 的 `Result` 歧义** — 解析成了 `kotlin.Result` 而非 `ListenableWorker.Result`。用 `import ... as WorkerResult` 别名修掉。
3. **`PdfCompressor.Result` 与 `kotlin.Result` 撞名** — 改名为 `Output`。
4. **`UriFiles.sizeOf` 在 `use {}` 内 `return`** — 改成先取值再返回。
5. **`PdfThumbs` 嵌套 `use` 内的 `return@withContext`** — 重构为「算出值最后 return」，避免作用于错误的作用域。
6. **`metTarget` 语义错误** — 原来在无上限时返回 `true`，UI 会误报「已满足限制」。改成 `Boolean?`，`null` 表示不适用。

## 装机后自测清单

1. Home 六张卡片；OCR / Fill 显示 "next step" 不可点。
2. Compress 选一个 >5MB 扫描件 → 预估卡片出现「x MB → ~y MB，小 78%」。
3. 切到 Small → 预估自动刷新（不用点按钮）。
4. 目标体积选 1 MB → 预估显示能否达标。
5. 执行 → 切后台再回来，任务继续，结果照出。
6. 结果页信息：尺寸变化、页数、保存路径、Share / Open。
7. **故意选 500KB + 一个文字密集 PDF** → 应出现「Still over your 500 KB limit」+ 「Try the Small setting」/「Remove pages first」两个按钮，**不是**「压缩失败」。
8. 点「Remove pages first」→ 带着文件跳到 Organize。
9. 压一个纯文字 PDF → 应出现「This PDF already compresses well」解释，而不是让用户以为坏了。
10. 压缩中强杀 App → 重开 → History 里该条显示「Didn't finish / 原文件未受影响」。
11. History 里有压缩率的显示 `x MB → y MB (−78%) · 3p`，设过上限的还显示 `Met 2 MB limit` 或 `Over 2 MB limit`。
12. Split 输入 `1-3,7` → 4 页；输入 `99`（超过总页数）→ 按钮禁用。
13. Organize 旋转一页、删一页 → 输出正确。

## 目录结构

```
app/src/main/java/com/pdfsmith/app/
├── PdfSmithApp.kt     Application：PDFBox 资源加载 + WorkManager Provider + 清理僵尸任务
├── MainActivity.kt    分享 Intent 解析 + 通知权限
├── data/              Room：TaskEntity / TaskDao / AppDatabase
├── entitlement/       Entitlement（收费开关，当前恒为 true）
├── engine/
│   ├── PdfCompressor.kt  ← 档位阶梯 + 目标体积 + estimate() 采样预估
│   ├── PdfOps.kt         PDFBox：合并 / 拆分 / 重排 / 表单 / 无损优化
│   ├── OcrEngine.kt      ML Kit 识别 + 不可见文字层写入
│   ├── SignEngine.kt     表单填充 + 签名盖章 + 笔迹转 PNG
│   ├── SignatureStore.kt 签名持久化（Keystore AES-GCM）
│   ├── PdfThumbs.kt      PdfRenderer 缩略图 + LruCache
│   ├── OutputStore.kt    MediaStore 落盘 + 分享 Intent
│   ├── PageRange.kt      "1-3,7,9-" 解析（有 15 个通过的测试）
│   └── UriFiles.kt       content:// → 本地 File
├── work/
│   └── CompressWorker.kt 前台 Worker，退出 App 不中断
└── ui/                Compose：Home / Compress / Merge / Split / Organize / OCR / Fill / History / Settings
```

## 关键取舍

- **压缩是栅格化的**：文字变图片、不可选中、不可搜索。UI 已明说。
- **先落地再解析**：云盘（Drive/OneDrive）给的 fd 常常不可 seek，`PdfRenderer` 会直接 `IOException`。`UriFiles.localCopy()` 统一先复制到 cacheDir。
- **不用存储权限**：Android 10+ 写 MediaStore Downloads，7–9 走应用专属目录 + FileProvider。
- **额度不防清数据**：`Entitlement` 用 SharedPreferences，清除数据可重置。故意不防。
- **`PdfRenderer` 单线程**：每次渲染自己开关 fd，绝不共享实例。

## 打开收费时改什么

1. `app/build.gradle.kts` 两个 buildType 里 `BILLING_ENABLED` / `LIMITS_ENABLED` 改 `true`，解开 billing 依赖。
2. `Entitlement.FREE_OPS_PER_MONTH` 改 `3`。
3. `Entitlement.FOUNDER_CUTOFF` 设成加墙时间点。
4. Play Console 建一次性非消耗型商品（如 `pro_lifetime`，$9.99）。

界面代码不用动，全部走 `Entitlement.isPro(ctx)`。

⚠️ **架构分叉还没定**：竞品 Folio 因为 manifest 里没有 `INTERNET` 权限，能写出「can't upload anything」这种可验证的断言，代价是无法用 Play Billing、一分钱不赚。你现在的做法是有 INTERNET 权限但只给 Billing 用 —— 隐私叙事从「证明」降为「承诺」。这个选择决定付费代码怎么写。

## 上架前必须补

1. **隐私政策 URL**（GitHub Pages 免费）
2. **Play Console Data safety**：全部选不收集 / 不共享
3. **14 天封闭测试**：新个人账号需 ≥12 名测试员连续 14 天
