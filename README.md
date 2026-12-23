# 刷你个头 · 刷题 App

> 1.3.0 的现行功能（三套内置题库、科目切换、组卷方式、选项打乱、刷题标记、答题卡、错题本与斩题本）

1.3.0 起内置三套题库（`assets/bay.json` 湾区财经概论 723 题、`assets/labor.json` 劳动教育 894 题、`assets/military.json` 军事理论 695 题）

## 安装到手机
1.把 `dist\刷你个头-1.0.0.apk` 拷到手机，点开安装，允许「安装未知应用」。

APK 信息：包名 `com.shuanitou.quiz`，versionName 1.0.0，minSdk 24（Android 7.0+），targetSdk 35，
单 dex，R8 混淆 + 资源压缩，APK Signature Scheme v2 签名，证书 `CN=ShuanNiGeTou`。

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

## 功能与规则

- **两种模式**：模拟考试（交卷后统一出分 + 逐题看答案）/ 刷题（做一道判一道，显示对错、正确答案、解析，可「再答一次」）。
- **五种题型**：单选、多选、判断（点选）、填空（逐空输入框）、简答（多行文本框）。
- **组卷**：按题型勾选 + 题数，随机抽题、同卷不重复；题数超出可用题量时按上限出卷并提示。
- **切题**：左右滑动（ViewPager2 原生手势）+ 上一题/下一题按钮，顶部「第 x / n 题」+ 进度条。
- **判分**：单选/判断完全相等；多选忽略顺序集合相等；填空按 `slots` 逐空比对（去空格标点、全半角归一）；简答按要点命中率 ≥60% 视为通过，界面标注「仅供参考」。
- **缺选项选择题（39 道）**：按计划书方案 A 处理 —— 降级成「填字母」输入框，题不丢，题卡标注「该题缺选项」。
- **解析**：这套卷没有解析文本，`analysis` 全为空 → App 统一显示「本题库暂无解析」，不做假解析。
- **导入题库**：首页「导入题库（JSON）」走系统文件选择器，先完整校验（type 枚举/题干/答案），通过才写入应用私有目录并切换来源；「恢复内置题库」一键还原内置 673 题。
