# HiveMobile

HiveMobile是HiveOS手机工作台的Android和iOS客户端。首次打开后添加团队提供的工作台地址，App会打开该环境的`/m/`页面。聊天、技能和设置由HiveOS网页提供。HiveMobile单独保存每个环境的网页数据，让你在多套环境之间切换并保留各自登录。

## 使用

1. 点击「添加环境」，填写名称和工作台HTTPS地址，例如 `https://hive.example.com/`。若工作台部署在路径前缀下，填写完整地址，例如 `https://hive.example.com/workspace/`。
2. 点击「保存并连接」，在HiveOS网页中登录。
3. Android长按主屏幕的HiveMobile图标选择「切换环境」。无法连接时可以在错误页点击「更换服务器」。iOS点击顶部的「切换环境」。可以连接、编辑或移除已保存的环境。改名保留登录，改址会建立新的网页数据区，移除会清理对应的本地数据。

Android要求系统WebView支持多档案。iOS要求iOS 17或更新版本。手机须能访问填写的服务器，并信任其HTTPS证书。Debug构建另允许回环地址用于本机模拟器测试。

## 构建测试版

### Android

使用JDK 21、Android SDK 36和仓库附带的Gradle Wrapper。从仓库根目录运行：

```sh
TMPDIR=/tmp ./android/gradlew -p android :app:assembleDebug :app:lintDebug
```

APK位于 `android/app/build/outputs/apk/debug/app-debug.apk`。测试应用标识为 `io.github.xiiiblue.hivemobile.qa`。APK使用本机Android调试签名，覆盖安装须保持同一签名。

### iOS

在安装Xcode和iOS模拟器运行时的Mac上运行：

```sh
TMPDIR=/tmp xcodebuild -project ios/HiveMobile.xcodeproj -scheme HiveMobile \
  -configuration Debug -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath dist/ios-build build
```

模拟器应用位于 `dist/ios-build/Build/Products/Debug-iphonesimulator/HiveMobile.app`。用 `xcrun simctl install <模拟器UDID> <应用路径>` 安装。iPhone真机安装须使用已配置的Apple签名资料。测试应用标识为 `io.github.xiiiblue.hivemobile.qa`。

## 本地联调

运行 `node scripts/fixture.mjs`，使用同一回环地址下的 `/alpha/` 和 `/beta/` 模拟两套环境。测试页使用网页存储模拟登录，并生成一份已知内容的文件，用于核对下载。

- Android先在专用模拟器安装Debug APK，再运行 `adb -s <序列号> reverse tcp:18765 tcp:18765` 和 `python3 scripts/android-smoke.py --serial <序列号>`。测试使用新的QA安装，系统文件选择器的目标目录为「下载」。
- iOS使用新的QA安装，在专用模拟器上执行下方命令。测试会操作环境和系统保存面板。

```sh
TMPDIR=/tmp xcodebuild -project ios/HiveMobile.xcodeproj -scheme HiveMobile \
  -destination 'platform=iOS Simulator,id=<模拟器UDID>' \
  -parallel-testing-enabled NO test
```

## 许可

HiveMobile源码采用[MIT许可证](LICENSE)。应用图标沿用HiveOS手机工作台的蜂巢图标。Gradle Wrapper采用[Apache 2.0许可证](android/gradle/wrapper/LICENSE)。
