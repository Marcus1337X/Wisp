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

使用 JDK 17 和 Gradle Wrapper。应用支持 Android 9 及以上的 arm64-v8a、x86_64 设备。首页进入「环境管理」，点「按出口 IP 一键配置」可预览地区、语言和时区，成功后启用自动查询并清除手选语言，失败则保留偏好。查询使用 [ipwho.is](https://ipwhois.io/documentation) 的免费 HTTPS 接口，服务方能看到出口 IP。应用不保存原始 IP，创建时重新查询。IP 定位可能有误，语言也可手选。浏览页使用底部双层操作栏，点盾牌图标可查看当前配置、调整设置或销毁。历史记录只保留在当前环境的内存中，可查找、重新打开或清空。首页的浏览设置保存为本机默认偏好，网页内调整仅对当前环境有效。网页使用无痕会话，销毁或异常退出后执行清理。网站仍可能通过出口、账号或行为关联访问。

一键配置仅支持中国、日本、韩国、新加坡、马来西亚、泰国、越南、印度尼西亚、菲律宾、印度、土耳其、美国、加拿大、英国、德国、中国台湾、香港、澳门。其他出口不会覆盖原设置。若成功配置后换到列表外的出口，新建时会提示，进入「地区与语言」保存即可退出一键配置。

一键模式下，创建时无法确认地区会提示重试，避免误用手机语言。网页首选语言按地区设置，香港、澳门优先各自的中文地区标签，繁体中文资源使用 zh-TW，菲律宾优先 fil-PH 并使用 GeckoView 内置的 tl 资源作为后备。语言设置只影响浏览进程，网站可能按账号偏好或自身语言支持显示内容。

### 地址与搜索

在首页或底部地址栏输入 HTTP 或 HTTPS 网址可直接访问，域名默认补全 HTTPS。普通关键词在提交后通过 Google 搜索，输入时不发送搜索建议请求。搜索服务会收到查询词和出口 IP。底部第二行从左到右依次为后退、前进、历史记录、环境管理、设置。刷新在地址栏右侧，销毁在环境管理内。

### 出口时区

新建环境时，Wisp 把地区服务返回并经 Android 校验的 IANA 时区作为 `TZ` 传给 Gecko 浏览进程和内容进程，不修改手机系统设置。网页按时区规则计算夏令时。查询关闭、超时或结果无效时沿用系统时区。环境存续期间保持创建时的选择，切换网络出口后需新建环境。网站主动指定的时区和账号设置仍由网站决定。

该功能依赖锁定版本的 [GeckoThread](https://github.com/mozilla-firefox/firefox/blob/release/mobile/android/geckoview/src/main/java/org/mozilla/gecko/GeckoThread.java) 和 [SpiderMonkey 的 Android 时区处理](https://github.com/mozilla-firefox/firefox/blob/release/js/src/vm/DateTime.cpp)。升级引擎时须用 M04 复核网页 `Intl` 与冬夏两季的 `Date` 偏移。

运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease` 构建。验收工作流用 API 35 运行 `:app:connectedDebugAndroidTest`，实际结果和逐组观测见 [Actions](https://github.com/Marcus1337X/Wisp/actions/workflows/geckoview-acceptance.yml)。配置值与网页观测值可能不同，Gecko 以每 CSS 像素 60 个内部单位进行布局。工作流保留原始验收容差。

`tools/sign.sh` 使用本地受保护的 Wisp 密钥，签名前后核对 `tools/certificate.sha256`。覆盖验证使用 `python3 tools/verify_candidate.py 旧运行ID 旧未签名包 旧交付包 新运行ID 新未签名包 新签名包`。手动工作流根据公开签名块和 ZIP 目录，从对应的两份构建制品还原 APK，核对整包哈希、固定签名、包名、版本和 ABI。在全新模拟器先安装旧包，再覆盖安装新版，检查首次安装时间保持一致，两个版本都能创建环境、加载网页并销毁。

## 交付约定

签名与升级要求见《开发计划》和《测试方法》。手机安装包固定落在工作目录根部的 `debug/Wisp.apk`。GitHub 托管运行器退出后工作区会消失，必须将成品取回开发工作目录。仅提交源码，密钥和 APK 均不随公开仓库提交。
