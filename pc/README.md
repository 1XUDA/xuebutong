# 学不通 PC

[在脚本猫安装](https://scriptcat.org/zh-CN/script-show-page/9674) · [电脑端教程](https://xudaco.online/xuebutong-site/#pc) · [测试版下载](https://github.com/1XUDA/xuebutong/releases/tag/pc-v1.0.0-beta.9) · [示例题库](https://xudaco.online/xuebutong-site/downloads/xuebutong-pc-sample.xlsx)

**1.0.0-beta.9** 是适用于桌面浏览器的用户脚本。在支持脚本猫的普通 HTTP 和 HTTPS 练习页中，鼠标指向一道题，或选中完整题干和选项，用快捷键调出参考答案。脚本不会自动勾选、填写或提交答案。

## 第一次查题

1. 在 Edge 或 Chrome 中安装[脚本猫](https://docs.scriptcat.org/docs/use/use/)，打开[学不通 PC](https://scriptcat.org/zh-CN/script-show-page/9674)，点击「安装脚本」并确认。允许扩展访问练习网站后刷新网页。已安装早期版本时请先备份题库，避免同时启用两份脚本。
2. 在练习页面按 **Alt + S**，或从脚本猫菜单打开「学不通 · 设置」。首次安装题库为空。到「本地题库」导入示例或 Android 7.0 导出的 Excel，检查预览并确认。
3. 试着查询示例题「以下哪些是行星？」。选项依次为地球、太阳、火星、月球时，答案为 **AC**。换成月球、地球、太阳、火星后，答案会变成 **BD**。题干和全部选项需要匹配，结果必须唯一。
4. 如需 AI，在「模型与 API」选择供应商、输入自己的 Key，选择文字模型，按需验证截图模型。在「搜题策略」中选择优先查库或直接使用模型，保存后回到练习页。

| 默认快捷键 | 操作 |
| --- | --- |
| Alt + Q | 读取鼠标指向的一道题，已选中的文字优先 |
| Alt + W | 选择共享标签页，框选图片题并确认发送，需要识图模型 |
| Alt + E | 收起或重新显示当前答案 |
| Alt + S | 打开设置，可将以上四项改为单键 Q、W、E、S |
| Esc | 取消查询、退出框选或清除答案 |

「答案显示 → 显示提示」默认开启。关闭后网页只显示答案，没有结果时不弹消息。拖动答案可调整位置，点击复制需要手动开启。

![学不通 PC 在 Edge 中的答案显示设置](../docs/assets/pc-display.png)

## 使用范围和数据

- 默认仅查本地题库。题库、模型配置、快捷键由同一脚本跨站共用，历史记录默认关闭。请在可信网页配置 Key。
- 列出可用模型或验证识图时会访问所选供应商。联网查题会向所选模型发送题目文字或确认过的截图选区，第三方可能收费。请勿发送敏感信息。
- 浏览器内部页面及受限页面可能无法运行用户脚本。自动读题遇到复杂排版时，尝试选中文字或使用框选截图。请在允许使用辅助工具的场景中使用，并核对答案。

## 从源码构建

在本目录运行以下命令。使用 Python 3.12、Node.js 和已安装的 Edge 可复现本地检查。构建脚本按文件名顺序合并 `src/`，并嵌入本地样式。用户脚本本身无需外部运行库。

```sh
python -m pip install openpyxl playwright
python build.py
node --check dist/xuebutong-pc-1.0.user.js
python tests/check.py
python tests/scope.py
python tests/allsites.py
python tests/singlekeys.py
python tests/model.py
```

`python build.py release` 将脚本、离线体验页、示例表格、说明与许可证打包至 `dist/`。测试使用本地练习页、模拟模型响应和模拟截图，不需要真实 API Key。离线体验页内置五道示例，刷新后重置。完整安装说明见[使用说明](使用说明.txt)。

本项目按 [PolyForm Noncommercial 1.0.0](../LICENSE) 提供。
