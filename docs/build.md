# 从底包重建

仓库里的 `src/map/` 保存高德启动、导航音频和仪表提示的适配代码，`src/shortcut/` 保存桌面入口。只安装的话，直接用 [Releases](https://github.com/1922558420/arcfox-t1-amap/releases/latest) 的成品即可。

## 准备文件

- 底包为高德车机版 `V3.15.872.11.910.1.202608311746.2`，包名 `com.autonavi.amapautp`。与实测底包相同的 SHA-256 为 `a6303e70f94e2642fe66090257694debbf936047e50b88950600d051c1bb6d4b`。脚本会检查散列值，避免把补丁套到其他版本。
- 准备 Java 21、Python 3.11 或更新版本、`zip` 和 `openssl`。
- 将下表的依赖放在仓库根目录的 `tools/`，或用相应环境变量指定本机已有文件。`tools/` 默认由 Git 忽略。

| `tools/` 文件 | 实测版本或来源 | 环境变量 |
| --- | --- | --- |
| `android.jar` | Android 29 的 API 库 | `FOX_ANDROID_JAR` |
| `aapt2` | 与电脑系统匹配的 Android SDK Build-Tools | `FOX_AAPT2` |
| `ecj.jar` | Eclipse Compiler for Java 3.41.0 | `FOX_ECJ_JAR` |
| `apksig.jar` | `com.android.tools.build:apksig:8.10.1` | `FOX_APKSIG_JAR` |
| `r8.jar` | 含 D8 的 R8 8.10.24 | `FOX_D8_JAR` |
| `dexlib2.jar` | `org.smali:dexlib2:2.5.2` | `FOX_DEXLIB2_JAR` |
| `guava.jar` | `com.google.guava:guava:27.1-android` | `FOX_GUAVA_JAR` |

Android SDK 组件和签名库可从 Android 开发者站点获取。其他 Java 库可分别从 Eclipse 和 Maven Central 获取。

- [Android SDK Build-Tools](https://developer.android.com/tools/releases/build-tools)
- [SDK Manager](https://developer.android.com/tools/sdkmanager)
- [R8 / D8](https://r8.googlesource.com/r8)
- [Eclipse Compiler for Java](https://central.sonatype.com/artifact/org.eclipse.jdt/ecj/3.41.0)
- [dexlib2](https://central.sonatype.com/artifact/org.smali/dexlib2/2.5.2)
- [Guava](https://central.sonatype.com/artifact/com.google.guava/guava/27.1-android)

## 构建与签名

主 APK 的脚本校验操作使用的签名证书与实测底包一致，以便覆盖这份高德并保留应用数据。桌面入口可以用自己的证书完整构建。覆盖更新已经安装的桌面入口时，必须使用它原先的签名证书。请把私钥放在仓库以外。

```bash
./scripts/build-map.sh /path/to/base.apk /path/to/map-key.pk8 /path/to/map-cert.pem
./scripts/build-shortcut.sh /path/to/shortcut-key.pk8 /path/to/shortcut-cert.pem
```

产物在 `dist/`。如要重建保留启动和声道修复的回退包，运行下面的命令。两种构建脚本都会检查 APK 签名。

```bash
FOX_DISABLE_CLUSTER=1 ./scripts/build-map.sh /path/to/base.apk \
  /path/to/map-key.pk8 /path/to/map-cert.pem dist/arcfox-t1-amap-rollback.apk
```

脚本只接受验证过的底包。换高德版本、车机平台或车机系统后，需要重新验证导航声音、真实路线的仪表提示和正常退出后的清除行为。
