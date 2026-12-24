# HiveMobile · Android

HiveMobile是HiveOS工作台的开源Android客户端。首次打开时填入团队提供的服务器地址，即可在手机上使用HiveOS的聊天、技能和个人设置。可以保存多套环境，各自保留登录状态。

## 下载Android版

前往[Android 0.1.3发布页](https://github.com/xiiiblue/hive-android/releases/tag/android-v0.1.3)，下载`HiveMobile-v0.1.3-android.apk`并打开安装。如果Android提示需要授权，请按系统提示为打开APK的浏览器或文件管理器允许安装。发布页另外提供`SHA256SUMS.txt`用于校验文件。

- 系统需要Android 9或更新版本，并使用支持多档案的系统WebView。如果App提示更新WebView，请更新Android System WebView后重试。
- HiveOS工作台须启用移动端页面。手机需要能访问服务器；支持HTTP与HTTPS地址，使用HTTPS时服务器证书须受手机系统信任。
- iOS开发在独立的[HiveMobile iOS仓库](https://github.com/xiiiblue/hive-ios)进行。

## 首次连接

1. 打开HiveMobile，点击「添加环境」。
2. 给环境起个名字，再填团队提供的HTTP或HTTPS地址，例如`https://hive.example.com/`或`http://10.10.51.8/`。如果工作台部署在子目录，填入完整前缀，例如`https://hive.example.com/workspace/`。App会打开对应的`/m/`页面，也可以直接填写移动端地址。
3. 点击「保存并连接」，在打开的HiveOS工作台上登录。

## 切换和管理环境

- **切换环境。** 长按手机桌面的HiveMobile图标，选择「切换环境」，再点要打开的服务器。连接失败时，也可以从错误页点「更换服务器」。
- **管理服务器。** 在切换面板底部点「管理服务器」。可以新增环境，也可以通过环境卡片右侧的「⋯」编辑或移除。
- **登录状态。** 各环境的网页数据单独保存在手机上。改名会保留登录。修改地址会使用新的数据区，移除环境会清除它在这台设备上的本地登录状态。

## Android截图

截图使用演示环境。连接成功后，工作台内容由你的HiveOS服务器提供。

| 首次添加环境 | 连接失败时切换环境 |
| --- | --- |
| <img src="docs/screenshots/android/add-environment.png" width="240" alt="填写HiveOS服务器名称和HTTPS地址"> | <img src="docs/screenshots/android/switch-environment.png" width="240" alt="切换面板显示多套环境及当前环境"> |

| 管理服务器 | 编辑环境 |
| --- | --- |
| <img src="docs/screenshots/android/manage-environments.png" width="240" alt="环境管理页显示环境列表和添加入口"> | <img src="docs/screenshots/android/edit-environment.png" width="240" alt="在编辑面板修改已保存环境的名称和地址"> |

## 从源码构建

使用JDK 21、Android SDK 36及仓库附带的Gradle Wrapper。从仓库根目录运行：

```sh
TMPDIR=/tmp ./android/gradlew -p android :app:assembleDebug :app:lintDebug
```

调试APK位于`android/app/build/outputs/apk/debug/app-debug.apk`，应用标识为`io.github.xiiiblue.hivemobile.qa`。调试版与正式版均支持HTTP与HTTPS工作台地址。

使用`:app:assembleRelease :app:lintRelease`可构建和检查发布版本。产物为`android/app/build/outputs/apk/release/app-release-unsigned.apk`，签名后才能安装。GitHub发布包使用应用标识`io.github.xiiiblue.hivemobile`。

## 本地联调

运行`node scripts/fixture.mjs`启动本地测试服务器。测试页通过网页存储模拟登录，并生成一份样本文件供下载验证。

- Android在专用模拟器上全新安装Debug APK，运行`adb -s <序列号> reverse tcp:18765 tcp:18765`，再执行`python3 scripts/android-smoke.py --serial <序列号>`。测试覆盖环境添加、切换、编辑和移除、连接恢复、登录隔离和文件下载。

## 反馈与许可

请通过[GitHub Issues](https://github.com/xiiiblue/hive-android/issues)提交问题。描述复现步骤，并附上HiveMobile版本、手机系统和WebView版本。上传前请遮盖服务器地址、账号和聊天内容等内部信息。

HiveMobile源码采用[MIT许可证](LICENSE)。应用图标沿用HiveOS的蜂巢标志。Gradle Wrapper采用[Apache 2.0许可证](android/gradle/wrapper/LICENSE)。
