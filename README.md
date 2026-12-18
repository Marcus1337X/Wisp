# Wisp · Android 自用隐私浏览器 · Codex 开发任务

应用、项目与公开仓库统一使用 `Wisp`，包名固定为 `app.wisp.browser`。中文说明可称“微烟浏览器”。

## 开发第一步

使用当前已登录的 GitHub 账户执行 `gh auth status` 和 `gh api user --jq .login`，检查该账户下的同名仓库。不存在时先执行 `gh repo create Wisp --public --clone`，核对所有者与公开状态，再将任务包内容合入仓库根目录，保留隐藏目录。Git 提交作者信息不代表登录账户。若已有同名公开 Wisp 项目，核对身份后复用。遇到私有库或无关项目不得擅自公开、覆盖或删除。

## Codex 任务

> 请阅读《开发需求.md》《开发计划.md》《测试方法.md》，按上述顺序先创建公开仓库，再开发 Wisp 单环境 Android 自用浏览器。优先采用最少的代码和依赖。使用随包的显示参数和测试页面，完成真实 GeckoView 的 Android 仪器测试。在有权限的 GitHub 仓库运行随附工作流，检查失败日志并修复，直至 20 个必测用例全部通过或明确记录无法解决的阻塞。无需用户在手机上调试。最后提供 Actions 运行链接、结果摘要及固定签名的 `debug/Wisp.apk` 下载链接。禁止用模拟网页返回值、跳过用例或修改预期来取得通过。

## 文件导航

- [开发需求](开发需求.md) 规定界面行为、GeckoView API、12 组参数和能力边界。
- [开发计划](开发计划.md) 给出最小实现顺序和每一步完成条件。
- [测试方法](测试方法.md) 给出 8 项功能测试和 12 项显示测试。
- `app/src/main/assets/android-display-profiles-filtered.json` 是应用读取的唯一配置库。
- `fixtures/probe.html` 是网页实测探针，仅供测试。
- `.github/workflows/geckoview-acceptance.yml` 在 GitHub Actions 启动一台 Android 模拟器并检查用例覆盖。

本包是开发任务和测试起点。尚未包含 Android 工程、Gradle Wrapper、测试服务器或 Kotlin 测试实现，工作流要在这些文件就绪后运行。若 Codex 没有仓库写入或 Actions 权限，须准确说明缺少的权限，不得声称已执行。

## 交付约定

签名与升级要求见《开发计划》和《测试方法》。手机安装包固定落在工作目录根部的 `debug/Wisp.apk`。GitHub 托管运行器退出后工作区会消失，必须将成品取回开发工作目录。仅提交源码，密钥和 APK 均不随公开仓库提交。
