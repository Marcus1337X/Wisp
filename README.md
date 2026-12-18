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
- `app/src/main/assets/android-display-profiles-filtered.json` 是应用读取的唯一配置库。自 1.4 起仅保留 [1.3 实测通过](https://github.com/Marcus1337X/Wisp/actions/runs/50230171526) 的 D01、D02、D03、D04、D07、D10，创建环境时等概率抽取。其余六组仅供调试版显式执行原有显示测试，保留原验收标准。
- `fixtures/probe.html` 是网页实测探针，仅供测试。
- `.github/workflows/geckoview-acceptance.yml` 在 GitHub Actions 启动一台 Android 模拟器并检查用例覆盖。

## 工程与验证

使用 JDK 17 和 Gradle Wrapper。应用支持 Android 9 及以上的 arm64-v8a、x86_64 设备。首页输入内容时使用当前选中的环境。没有选中环境时先打开列表选择。首页「新建环境」创建后进入浏览，管理页「新建环境」只添加条目。首次创建默认选中，后续从管理页新建不改变选择。点击条目可切换，点信息图标查看属性。左滑后连续点击两次垃圾桶才会删除。

环境编号、创建时的出口 IP、网页状态和历史只留在内存。退回首页保留当前会话。切换时通过匿名共享内存保留 Gecko 页面状态和历史，清理原浏览进程后为目标环境创建独立运行时。返回旧环境会恢复页面，必要时重新加载。Cookie、登录状态、脚本和未提交的内容不保证跨切换保留。删除环境或主进程退出后无法恢复。首页的浏览设置保存在本机，每次进入环境时应用。

新建时通过 [ipwho.is](https://ipwhois.io/documentation) 查询出口 IP、国家代码和时区。服务方能看到出口 IP。查询失败或不在支持列表时停止创建，保留原有环境。一键配置仅支持中国、日本、韩国、新加坡、马来西亚、泰国、越南、印度尼西亚、菲律宾、印度、土耳其、美国、加拿大、英国、德国、中国台湾、香港、澳门。语言由地区自动确定，不提供手动切换。

网页首选语言按地区设置，香港、澳门优先各自的中文地区标签，繁体中文资源使用 zh-TW，菲律宾优先 fil-PH 并使用 GeckoView 内置的 tl 资源作为后备。语言设置只影响浏览进程，网站可能按账号偏好或自身语言支持显示内容。

### 地址与搜索

在首页或底部地址栏输入 HTTP 或 HTTPS 网址可直接访问，域名默认补全 HTTPS。普通关键词在提交后通过 Google 搜索，输入时不发送搜索建议请求。搜索服务会收到查询词和出口 IP。首页地址栏使用 [Chrome 图标](https://www.google.com/chrome/static/images/chrome-logo-m100.svg) 标识 Google 搜索，浏览内核仍为 GeckoView。浏览页地址栏右侧是历史记录，下排从左到右依次为退回主界面、后退、刷新、前进。

### 出口时区

新建环境时，Wisp 把地区服务返回并经 Android 校验的 IANA 时区作为 `TZ` 传给 Gecko 浏览进程和内容进程，不修改手机系统设置。网页按时区规则计算夏令时。环境存续期间保持创建时的选择，切换网络出口后需新建环境。网站主动指定的时区和账号设置仍由网站决定。

该功能依赖锁定版本的 [GeckoThread](https://github.com/mozilla-firefox/firefox/blob/release/mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoThread.java) 和 [SpiderMonkey 的 Android 时区处理](https://github.com/mozilla-firefox/firefox/blob/release/js/src/vm/DateTime.cpp)。升级引擎时须用 M04 复核网页 `Intl` 与冬夏两季的 `Date` 偏移。

运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease` 构建。验收工作流用 API 35 运行 `:app:connectedDebugAndroidTest`，实际结果和逐组观测见 [Actions](https://github.com/Marcus1337X/Wisp/actions/workflows/geckoview-acceptance.yml)。配置值与网页观测值可能不同，Gecko 以每 CSS 像素 60 个内部单位进行布局。工作流保留原始验收容差。

`tools/sign.sh` 使用本地受保护的 Wisp 密钥，签名前后核对 `tools/certificate.sha256`。覆盖验证使用 `python3 tools/verify_candidate.py 旧运行ID 旧未签名包 旧交付包 新运行ID 新未签名包 新签名包`。手动工作流根据公开签名块和 ZIP 目录，从对应的两份构建制品还原 APK，核对整包哈希、固定签名、包名、版本和 ABI。在全新模拟器先安装旧包，再覆盖安装新版，检查首次安装时间保持一致，两个版本都能创建环境、加载网页并销毁。

## 交付约定

签名与升级要求见《开发计划》和《测试方法》。手机安装包固定落在工作目录根部的 `debug/Wisp.apk`。GitHub 托管运行器退出后工作区会消失，必须将成品取回开发工作目录。仅提交源码，密钥和 APK 均不随公开仓库提交。
