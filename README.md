# 学不通

用自己的 Excel 题库或 AI 模型核对练习题。手机端轻点悬浮球，电脑端使用浏览器快捷键。

| 平台 | 版本 | 安装与使用 |
| --- | --- | --- |
| Android 7.0 及以上 | 7.1.2 正式版 | [下载 APK](https://xudaco.online/xuebutong-site/downloads/xuebutong-7.1.2.apk) · [手机教程](https://xudaco.online/xuebutong-site/#tutorial) |
| 学不通 PC | 1.0.0-beta.9 测试版 | [在脚本猫安装](https://scriptcat.org/zh-CN/script-show-page/9674) · [完整包](https://github.com/1XUDA/xuebutong/releases/tag/pc-v1.0.0-beta.9) · [电脑教程](https://xudaco.online/xuebutong-site/#pc) |

## <img src="docs/assets/icon.png" width="36" alt=""> 学不通 PC

安装后刷新普通练习网页。按 **Alt + S** 导入 [Excel 示例题库](https://xudaco.online/xuebutong-site/downloads/xuebutong-pc-sample.xlsx) 或配置模型。指向一道题或手动选中文字，按 **Alt + Q** 查题，**Alt + W** 框选图片题，**Alt + E** 收起答案。也可以在设置中改成单键。

默认仅查本地题库。开启联网策略后，所选模型会收到题目文字或确认过的图片选区，可能产生费用。「显示提示」默认开启，关闭后只显示答案。请在允许使用辅助工具的练习中使用。

[查看 PC 源码与构建说明](pc/) · [答案显示设置截图](docs/assets/pc-display.png) · [查题示例](docs/assets/pc-answer.png)

## 7.1.2 更新（适配学习通更新）

学习通更新后，考试页不再向无障碍服务提供题目文字。学不通 7.1.2 同步调整：

- **学习通搜题改为整屏文字识别**：Android 11 及以上点悬浮球后，通过无障碍服务截取整屏（不占用系统屏幕共享 MediaProjection，不会与学习通抢占屏幕），本地 OCR 识别全部屏幕文字，先交给所选模型整理成当前题目，再请求模型作答。Android 7.0–10 回退为原有无障碍文字读取。
- **跨应用增强模式与悬浮窗设置**：新增「首页 → 悬浮窗设置」分步引导（跨应用增强模式、悬浮窗权限、无障碍服务、避开键盘、找回悬浮球），沿用红白配色。增强模式使用无障碍悬浮窗（`TYPE_ACCESSIBILITY_OVERLAY`），切换普通应用时不易消失；支持意外脱落限次恢复、旋转坐标恢复、进程被回收后无障碍重连自动恢复搜题服务。
- **应用内搜题**：首页新增「应用内搜题」，可输入文字或选图识字，不依赖悬浮窗。
- **截图搜题保持不变**：框选、本地识字查库、视觉模型流程与原来一致。
- 其他：答案窗口与悬浮球共用同一窗口宿主；联网说明列出实际模型接收方；原有题库、答案显示与历史记录保留。

## Android 7.1.2 正式版

[下载正式版 APK](https://xudaco.online/xuebutong-site/downloads/xuebutong-7.1.2.apk) · [官网](https://xudaco.online/xuebutong-site/) · [配置模型](https://xudaco.online/xuebutong-site/guide/deepseek.html) · [搜题教程](https://xudaco.online/xuebutong-site/#tutorial) · [GitHub Releases](https://github.com/1XUDA/xuebutong/releases)

| 首页 | 模型与 API | 本地题库 | 答案显示 |
|:---:|:---:|:---:|:---:|
| <img src="docs/assets/screen-home.png" width="200" alt="学不通 7.1.2 首页"> | <img src="docs/assets/screen-model.png" width="200" alt="获取文字与截图模型列表"> | <img src="docs/assets/screen-bank.png" width="200" alt="管理本地示例题库"> | <img src="docs/assets/screen-answer-settings.png" width="200" alt="调整答案显示内容"> |

以上为正式版界面截图，题目和配置为演示数据。

## Android 端配置好模型后怎么搜题

1. 在「模型与 API」点「保存并启用」。回到首页，确认显示已启用的模型数量。点「搜题策略」选「单模型」，有多个配置时点「选择主模型」。
2. 普通文字题选「学习通搜题」，图片或公式题选「截图搜题」。学习通搜题需要先在系统无障碍设置开启「学不通 · 学习通读题」，建议在首页「悬浮窗设置」打开跨应用增强模式；截图搜题需要系统屏幕共享授权。点击「启动搜题」，阅读本次数据使用说明并按系统提示授权。
3. 打开题目，确保题干和所有选项完整可见。轻点悬浮球，保持页面不动。学习通搜题会自动截取整屏、识别全部文字，交给模型整理成当前题目后作答，不需要框选；Android 7.0–10 会回退无障碍文字读取。截图搜题默认需拖动框选题目，松手提交，轻触取消。
4. 选择题默认只显示字母，例如 AC。点悬浮球收起答案，换题后再点一次。结束时回到首页点「停止搜题」。

### 两种搜题方式

- **学习通搜题**需要悬浮窗和「学不通 · 学习通读题」无障碍服务。无障碍服务用于跨应用增强模式的悬浮窗、窗口切换检测，以及点按后的整屏截图。Android 11 及以上每次点悬浮球都会截取整屏并识别全部屏幕文字（可能包含题目以外的信息），联网时先交给所选模型整理成当前题目，再请求模型作答，整理与作答都可能产生费用；Android 7.0–10 回退为原有无障碍文字读取。若开启「优先查库」，再检索本地题库。Android 13 及以上侧载安装如果无障碍开关为灰色，请先在应用信息右上角选择「允许受限设置」。
- **截图搜题**需要悬浮窗和系统屏幕共享授权。使用 AI 识图前，在「模型与 API」选择截图模型，可点「验证识图」发送测试图。截图模型留空时不会向该供应商发送截图。开启题库时先用设备端文字识别查库，未命中且已配置可用截图模型时才发送图片。在「搜题策略 → 截图与隐私」关闭框选会使用整屏。
- **仅本地题库**可在「搜题策略」中选择，两种方式均不发送题面。进入「本地题库 → 模板」导出 Excel 模板，填写后通过「导入」核对预览并确认。支持 A 至 H 八个选项，并兼容旧版八列表格。

### 显示与隐私

「悬浮外观 → 答案显示设置」默认透明、只显示答案，复制默认关闭。可勾选题目、解析、来源、模型名称或操作栏，也可点「恢复旧版显示」后保存。勾选解析后，新请求才会尝试获取解析。拖动文字可调整位置，长答案能上下滚动。

请勿在包含个人敏感信息的页面发起请求。联网的学习通搜题会把整屏识别出的文字发给所选模型，可能包含与题目无关的信息。第三方模型由你选择，调用可能收费。「并行对比」会向多个已启用的文字模型请求答案。搜题记录保存在本机，可在「隐私与历史」管理。请遵守课程规定并核对答案。

## Android 端安装与构建

本次正式版 versionName 为 7.1.2，versionCode 为 80，包名为 `com.xuebutong.app`。可覆盖同签名的旧正式版。独立测试版使用不同包名，题库可通过 Excel 导出后导入正式版。应用更新通过[官网版本清单](https://xudaco.online/xuebutong-site/releases/latest.json)检查。

使用 JDK 17、Android SDK Platform 34 和 Build Tools 34.0.0。设置 ANDROID_HOME 后，在项目根目录执行以下命令。

```sh
bash gradlew :android-app:testDebugUnitTest :android-app:lintRelease :android-app:assembleRelease
```

Windows 使用 `.\gradlew.bat` 替代 `bash gradlew`。release 默认生成未签名安装包，正式签名材料不在仓库内。preview 使用独立包名和测试签名，debug 包含合成数据测试入口，仅供隔离设备验证。

## 许可与反馈

软件免费，仅供非商业用途。源码适用 [PolyForm Noncommercial 1.0.0](LICENSE)，第三方组件见 [THIRD_PARTY.md](THIRD_PARTY.md)。问题可提交至 [Issues](https://github.com/1XUDA/xuebutong/issues)，也可通过 QQ 2899145437 反馈。反馈前请遮挡密钥及个人信息。
