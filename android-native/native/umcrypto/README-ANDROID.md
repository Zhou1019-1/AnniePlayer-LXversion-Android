# um_crypto（QQ mflac / mgg 等加密音频解密）— 本项目内的位置与用法

`native/umcrypto/` 是 **um_crypto** 的 Android 移植：上游源码取自 `D:\lib_um_crypto_rust`
（Apache-2.0 + MIT 双许可，各 crate `0.1.13`），本项目只额外写了一层 JNI 门面 `umcrypto-jni`。

## 目录里有什么

| 路径 | 说明 |
|---|---|
| `um_crypto/` | 上游 11 个子 crate 原样：`qmc`（QQ）/ `ncm`（网易）/ `kgm`（酷狗）/ `kuwo` / `joox` / `xiami` / `xmly` / `qtfm` / `qrc` / `mg3d` / `utils` |
| `umcrypto-jni/` | 本项目新增。`src/format.rs` 是**格式注册表**，`src/lib.rs` 只有 5 个 JNI 导出 |
| `umcrypto-jni/tests/fixtures/` | 真值夹具：`qmc_head_enc.bin` / `qmc_head_dec.bin`（各 64 KiB）+ `qmc_head.ekey` |
| `build-android.ps1` | 交叉编译 → `app/src/main/jniLibs/arm64-v8a/libumcrypto.so` |
| `Cargo.toml` | workspace：`um_crypto/*` + `umcrypto-jni` |

目前只接了 QMC（`mflac` / `mgg` / `qmc*`），其余格式的 crate 已经躺在 `um_crypto/` 里，
**加格式 = `format.rs` 里加一个 `Decoder` 分支 + Kotlin `UmCryptoFormat` 加一个枚举值**，
播放/下载两条链路一行都不用动。

## 构建

```powershell
powershell -ExecutionPolicy Bypass -File native\umcrypto\build-android.ps1
```

Gradle 的 `buildUmcrypto` 挂在 `preBuild` 上，源码/清单变更会自动重编；没装 cargo 时
用仓库里已提交的 `libumcrypto.so` 并打 WARN（与 `native/temari` 同一套降级逻辑）。

## 与 Kotlin 的关系

```
core/audio/umcrypto/UmCrypto.kt        JNI façade（loadLibrary("umcrypto")、句柄生命周期）
  └─ libumcrypto.so                    umcrypto-jni（format.rs 分发 + lib.rs 导出）
       └─ um_crypto/qmc                 上游 QMC v2（map / RC4 双密码器）
```

JNI 面（全部走 JSON，不抛 Java 异常给对方拼字符串）：

| 符号 | 作用 |
|---|---|
| `nativeProbe(head, tail, total)` | 尾 1 KiB 找 footer + 头 16 B 判明文 → `{"format","footerSize","plainLen","ekey"}` 或 `{"encrypted":false}` |
| `nativeOpen(probeJson, ekeyOverride)` | → `{"handle":N}` 或 `{"error":"…"}`；ekey 优先用 override |
| `nativeDecrypt(handle, buffer, offset)` | 原地解密整个 buffer，`offset` 是**明文流偏移**（QMC 是 1:1 等长） |
| `nativeDestroy(handle)` | 释放 |
| `nativeFormats()` | `{"formats":["qmc2"],"version":"0.1.0"}` |

## 验证

```powershell
# 真值：用坤音接口的 ekey 解 64 KiB，逐字节等于 sample.flac 的同段
cargo test -p umcrypto-jni --release

# 吞吐（解密不是瓶颈）
cargo test -p umcrypto-jni --release --test throughput -- --nocapture
# decrypted 64 MiB in 6.320 ms -> 10127 MiB/s
```

`qmc_head_enc.bin` / `qmc_head_dec.bin` 直接截自 `D:\lib_um_crypto_rust\samples\sample.mflac`
与 `sample.flac`；`qmc_head.ekey` 与坤音 `/app/getUrl` 返回的 ekey **逐字节相同**。

## 一条必须知道的事实

`samples/sample.mflac` 是 55,397,039 字节、**没有任何 footer**（尾部搜不到 `QTag/STag/MusicEx/EKey`），
key 完全由接口给。所以整条链路的形态是：**接口给 `url` + `ekey` → 插件把 ekey 放进 URL fragment →
宿主登记 → 解密器按需取用**。文件自带 ekey 的包（QTag / PC1legacy）只是兜底路径。

## JNI 符号里的下划线要转义

包名 `com.annieplayer.annie_music.kt` 里 `annie_music` 的 `_` 在 JNI 命名里必须写成 `_1`，
所以导出符号是：

```
Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeProbe
Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeOpen
Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeDecrypt
Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeDestroy
Java_com_annieplayer_annie_1music_kt_core_audio_umcrypto_UmCrypto_nativeFormats
```

写成 `annie_music` 不会编译失败、也不会链接失败，**只在真机调用那一刻**报
`No implementation found for … (tried Java_com_annieplayer_annie_1music_…)`。
改完核对一下导出表：

```powershell
& "$env:ANDROID_NDK_HOME\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-nm.exe" -D --defined-only `
    app\src\main\jniLibs\arm64-v8a\libumcrypto.so | Select-String UmCrypto_native
```
