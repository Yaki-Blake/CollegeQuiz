# 刷你个头 · 刷题 App

> 1.3.0 的现行功能（三套内置题库、科目切换、组卷方式、选项打乱、刷题标记、答题卡、错题本与斩题本）以 `README-功能说明.md` 为准；本文是 1.0.0 阶段的构建记录，题量、APK 大小等数字已过时。

极轻量 Android 原生刷题 App（Kotlin + 原生 View + ViewPager2，无网络、无数据库、无第三方 UI 框架）。
按《刷题APP-计划书.md》实现；1.3.0 起内置三套题库（`assets/bay.json` 湾区财经概论 723 题、`assets/labor.json` 劳动教育 894 题、`assets/military.json` 军事理论 695 题），原 1.0.0 记录里的 673 题 `questions.json` 已清空退役。

## 目录

```
D:\刷你个头
├─ app\                         应用源码
│  ├─ src\main\assets\              内置三套题库：bay.json 723 题 / labor.json 894 题 / military.json 695 题
│  ├─ src\main\java\com\shuanitou\quiz
│  │  ├─ MainActivity.kt        单 Activity，四个页面切换
│  │  ├─ HomeFragment.kt        首页：考试 / 刷题 / 导入题库 / 恢复内置
│  │  ├─ SetupFragment.kt       组卷：题型多选 + 题数（10/20/50/全部）
│  │  ├─ QuizFragment.kt        答题页：ViewPager2 + 进度 + 交卷 + 退出确认
│  │  ├─ QuestionFragment.kt    单题卡片：五种题型控件 + 即时判题反馈
│  │  ├─ ResultFragment.kt      成绩页：总分 + 逐题你的答案/正确答案/解析
│  │  ├─ Bank.kt                题库读取 / 校验 / SAF 导入 / 恢复内置
│  │  ├─ Grading.kt             判分规则（纯函数）
│  │  ├─ Question.kt            QType 枚举 + Question 数据类
│  │  └─ QuizViewModel.kt       Session（作答状态）+ 随机组卷
│  └─ src\test\...              判分单元测试 8 项 + Robolectric 冒烟 4 项
├─ keystore\shuanitou.jks       签名密钥（口令 shuanitou2026，别外传）
├─ dist\刷你个头-1.0.0.apk       已签名发布包（886,131 字节，v2 签名）
├─ screenshots\                 真机截图（OPPO PEYM00 · Android 13 · 1080x2400）
│  ├─ home.png / setup.png
│  ├─ quiz-exam.png / quiz-practice.png
│  └─ submit-dialog.png / result.png
├─ build.bat                    一键构建 → 自动拷进 dist\
├─ test.bat                     一键跑 12 项单元测试
├─ install.bat                  一键安装到已连 USB 的手机
├─ design\icon512.png           图标原稿
└─ tools\                       旧的技能安装辅助脚本（与本 App 无关）
```

## 构建

环境（均在本机就绪，装 `F:\devenv`）：

| 组件 | 路径 |
|---|---|
| JDK 17 | `C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot` |
| Android SDK | `F:\devenv\AndroidSdk`（platform 35 / build-tools 35.0.0） |
| Gradle 8.13 | `F:\devenv\AndroidSdk\gradle-8.13` |
| 依赖与构建缓存 | `F:\devenv\gradle-home` |

双击 `build.bat` 就行，产物在 `dist\刷你个头-1.0.0.apk`。命令行等价：

```bat
set JAVA_HOME=C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot
set ANDROID_HOME=F:\devenv\AndroidSdk
set GRADLE_USER_HOME=F:\devenv\gradle-home
F:\devenv\AndroidSdk\gradle-8.13\bin\gradle :app:assembleRelease
```

### 中文目录的两个坑（已处理，别改回去）

1. `gradle.properties` 里 **不能**给 `org.gradle.jvmargs` 加 `-Dfile.encoding=UTF-8`。
   Gradle 会把 UTF-8 的 worker argfile 交给 `java.exe` 读，而 JDK 17 启动器按系统 GBK 解码，
   `D:\刷你个头\...` 就变成乱码，单元测试一上来就 `ClassNotFoundException`。去掉这个参数即正常。
2. `android.overridePathCheck=true` 保留：AGP 默认会拒绝含非 ASCII 的项目路径。

产物仍落在工程内 `app\build\outputs\apk\release\`（Gradle 8.13 要求 build 目录与工程同根，不能挪到别的盘）。

## 安装到手机

1. 手机开启「开发者选项 → USB 调试」，插上 USB 后运行 `install.bat`（内部就是 `adb install -r`）。
2. 或者把 `dist\刷你个头-1.0.0.apk` 拷到手机，点开安装，允许「安装未知应用」。

APK 信息：包名 `com.shuanitou.quiz`，versionName 1.0.0，minSdk 24（Android 7.0+），targetSdk 35，
单 dex，R8 混淆 + 资源压缩，APK Signature Scheme v2 签名，证书 `CN=ShuanNiGeTou`。

## 响应优先：全程零动画

明确要求「一切以快为准、不要渐变」，所以把能看到的过渡动画全部拿掉了，只保留操作本身的即时反馈：

| 位置 | 处理 |
|---|---|
| 页面切换（首页/组卷/答题/成绩） | `setCustomAnimations(0, 0)`，原来那对 `fade_in / fade_out` 已删；实测点「开始」到答题页只渲染 **2 帧** |
| 切页/切题按钮 | `setCurrentItem(pos, false)` 直接跳转，不做平滑滚动；实测「下一题」**2 帧**到位（原来要 10 帧以上） |
| 窗口进出（Activity、从桌面进入） | 主题用 `Anim.None`，open/close/task 动画全为 `@null` |
| Android 12+ 强制启动页 | `windowSplashScreenAnimationDuration = 0`，图标不做放大淡出 |
| 对话框（交卷/退出/恢复内置） | `window.setWindowAnimations(0)`，遮罩和卡片直接出现 |
| 题型复选框 | 换成静态 `drawableLeft`（`cb_on` / `cb_off`），去掉 Material 那 300ms 勾选动画 |
| 成绩页列表 | `itemAnimator = null`，条目直接布局 |
| 按钮/选项 | 已经是 selector 瞬时配色，`stateListAnimator = @null`；列表/ScrollView 关掉 overscroll 光效 |

留着的动态只有两种：手指滑动切题本身（跟不跟手靠它，动了反而不自然）、输入框光标闪烁。

## 功能与规则

- **两种模式**：模拟考试（交卷后统一出分 + 逐题看答案）/ 刷题（做一道判一道，显示对错、正确答案、解析，可「再答一次」）。
- **五种题型**：单选、多选、判断（点选）、填空（逐空输入框）、简答（多行文本框）。
- **组卷**：按题型勾选 + 题数，随机抽题、同卷不重复；题数超出可用题量时按上限出卷并提示。
- **切题**：左右滑动（ViewPager2 原生手势）+ 上一题/下一题按钮，顶部「第 x / n 题」+ 进度条。
- **判分**：单选/判断完全相等；多选忽略顺序集合相等；填空按 `slots` 逐空比对（去空格标点、全半角归一）；简答按要点命中率 ≥60% 视为通过，界面标注「仅供参考」。
- **缺选项选择题（39 道）**：按计划书方案 A 处理 —— 降级成「填字母」输入框，题不丢，题卡标注「该题缺选项」。
- **解析**：这套卷没有解析文本，`analysis` 全为空 → App 统一显示「本题库暂无解析」，不做假解析。
- **导入题库**：首页「导入题库（JSON）」走系统文件选择器，先完整校验（type 枚举/题干/答案），通过才写入应用私有目录并切换来源；「恢复内置题库」一键还原内置 673 题。

## 验收情况

本机 + OPPO PEYM00 真机（Android 13，1080x2400，无线 adb）均已跑过：

- [x] 构建：`:app:assembleRelease` 成功，产出 886,131 字节签名 APK；`apksigner verify` 通过（v2）
- [x] 包信息：`aapt2 dump badging` → `com.shuanitou.quiz`、minSdk 24 / targetSdk 35、label「刷你个头」
- [x] 内置题库：APK 里 `assets/questions.json` 解析 673 题（单选 172 / 多选 88 / 判断 392 / 填空 10 / 简答 11），39 道缺选项
- [x] 单元测试 12 项全绿：判分规则 8 项（多选乱序、填空逐空、简答要点、缺选项字母、展示文案）+ Robolectric 4 项（673 题加载、坏 JSON 拒绝、首页启动并显示「673」、交卷计分）
- [x] 真机装包并实操（截图见 `screenshots\`）：首页 → 组卷（5 类题型默认全选、可用 673 题）→ 作答 → 左右滑切题 → 交卷确认框 → 成绩页；填空题型输入框 + 确认答案；导入自定义 JSON（2 题）→ 恢复内置（673 题）均正常
- [x] 冷启动：`am start -W` 5 次实测 **192 / 204 / 205 / 218 / 224 ms**（门槛 < 2s）
- [x] 滑动帧率：10 次左右滑动 **244 帧，jank 3.28%**，p50 7ms / p90 11ms / p99 24ms（GPU p90 4ms），不断帧
- [x] 内存：稳态 **PSS ≈ 42MB**（刚启动含首次 inflate 时约 85MB），无泄漏式增长

## 已知限制

- **题型归一**：源数据 14 道“单选”其实选项只有「对/错」，加载时按判断题处理（选项固定对/错、答案 A/B 转文字）；因此首页显示单选 172 / 判断 392。
- 解析全空 → 成绩页/刷题反馈统一显示「本题库暂无解析」，等有带解析的卷直接换 `questions.json` 即可，代码不用改。
- 39 道选择/多选题缺选项，只能填字母作答。
- 简答判分天然不精确，只做要点包含匹配并标注「仅供参考」。