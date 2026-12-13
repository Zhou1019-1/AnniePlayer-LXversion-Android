# usbdac 集成（`feat/usbdac-integration` 分支）

起点提交 `916c908`（main 上的 USB 独占收尾版本）。目标是**用 `dev.usbdac` 的库替换自研 USB / AAudio / DSD 传输**，保留 DAP 内置 DAC 通路。

## 1. 依赖事实（实测，不是推断）

```
app/libs/usbdac-0.2.6.aar       11,627,737 B   已入库
  AndroidManifest               minSdkVersion=26
  classes.jar                   1,272,169 B
  jni/arm64-v8a/libusbdac.so    5,485 KB   （另外还有 armeabi-v7a / x86 / x86_64）
来源：johnneerdael/usbdac releases/tag/v0.2.6
      source_sha f80af2701ef7bf253eddd18a77142ff9aad7d90c
许可：GPL-3.0-only（与本仓库一致）
```

- **不需要 GitHub Packages 的 PAT**：release 里的 AAR 直接可用；构建只走 `implementation(files(...))`。
- 只打 arm64 → APK 里只有 `lib/arm64-v8a/libusbdac.so`（已用 `jar tf` 核对）。
- APK 体积实测 25.77 MB → **28.46 MB**（+2.69 MB）。这是**还没删** `libannieuac.so` 时的数字。
- `minSdk 24 → 26` 已改；合并后的清单里 `minSdkVersion="26"`，库自带的 `hardware.usb.host`（`required=false`）与 `MODIFY_AUDIO_SETTINGS` 已并入。
- 基础 AAR **不依赖 Media3**，所以这次集成**不需要**动 media3 1.4.1，也不需要 `usbdac-media3` AAR。

## 2. 探测：库能替代，而且更结构化

| 我们现在 | 库里的对应物 |
|---|---|
| `nativeCapabilities` / `nativeDescribe` 字符串 | `DacSession.capabilities: DacCapabilities` |
| 自己解析 AC/AS 描述符、时钟拓扑 | `DacCapabilities.altSettings[]`（每个 alt 的 format / channels / subslotBytes / validBits / rateRanges / sampleRates / syncType / feedbackEndpoint / maxPacketBytes / serviceIntervalUs / pacing） |
| `DsdFormatProbe` | `supportsDop` / `dopMaxDsdBitRate` / `supportsNativeDsd` / `nativeDsdBitRates` |
| `AaudioProbe` / `MmapProfiles` 试开轨探测 | `AAudioExclusiveOutput` + `RejectionReason.EXCLUSIVE_NOT_GRANTED` / `NOT_AS_REQUESTED` / `platform grants` 回读 |
| `OutputMatrix` / `AudioText` 手写说明 | `OutputDecision.alternativesRejected: List<Rejection>`（`reason` 枚举 + `why` 句子 + `error` 码） |
| `nativeSnapshot` 的 detail 串 | `DacStreamStats`（underrun / lost / feedback / worker gap / adaptive queue 等 60+ 字段） |
| 能力面板读字符串 | `SignalPath`、`Diagnostics`（库自带 UI 辅助与 JSON） |

结论：**探测整套可以删**，换 `DacCapabilities` + `OutputDecision`。

## 3. 降级：库给一部分，链要我们编排

| 降级场景 | 库提供的 | 要不要我们自己写 |
|---|---|---|
| 采样率设备不支持 | `RatePolicy.NEAREST_SUPPORTED`（先找整数分频，再找同族低档，再找其它低档，最后才升档）+ `StreamFormat.rateDiffersFromRequest` | 重采样仍是我们做（我们已有 `PcmResamplerAudioProcessor` / `native-r8b-resampler`），库只告诉「现在不是原率」 |
| 位深/声道不匹配 | `allowConversion` + `ConversionPlan` + `ConversionOptions(headroomDb)` | 不用写，但 guarantee 会掉到 `NONE` |
| 独占拿不到 | `RejectionReason` 明确区分 `EXCLUSIVE_NOT_GRANTED` / `NOT_AS_REQUESTED` / `POLICY` / `BUSY` | 不用写 |
| 硬件音量不可用 | `DacErrorCode.VOLUME_UNAVAILABLE` + `requireHardwareVolume=false` | 不用写 |
| DSD 三级降级（native → DoP → PCM） | 只给能力位与请求类型（`dsdNative` / `dop` / `pcm`） | **要我们编排**，见 `UsbdacBridge.usbdacDsdChain()` |
| 按档位记忆失败（`native@705600` 这种） | 无 | **要我们保留**（这是 `DsdTransportPlan` 的记忆逻辑） |

结论：**降级的判定与错误分类可以全交给库**，我们要留的是两件编排：DSD 传输方式的降级链、以及「这次失败只否掉这个档位」的记忆。

## 4. 已经落地的东西

| 文件 | 作用 | 验证 |
|---|---|---|
| `app/build.gradle.kts` | `minSdk 26` + `implementation(files("libs/usbdac-0.2.6.aar"))` | `assembleDebug` 通过，APK 里有 arm64 的 `libusbdac.so` |
| `core/audio/UsbdacBridge.kt` | `StreamRequest` 构造（PCM/DoP/native）、`OutputPolicy` 构造、`DacErrorCode → UsbdacOutcome(RETRY/RESAMPLE/PLATFORM/FATAL)`、`usbdacDsdChain()`、`usbdacRateForDac()`、`usbdacSinkKind()`、`usbdacPcmRequest()` | `UsbdacBridgeTest` 19 条 |
| `core/audio/UsbdacPort.kt` | 把库的 `PcmOutput` 包成我们的 `OutputPort`（写、位置、结束、flush、discontinuity、健康） | `UsbdacPortTest` 10 条（用假 `PcmOutput`） |
| `core/audio/UsbdacOutputFactory.kt` | 用 `OutputSelector` 做探测（`probe` = `select`，不开流）与开流（`openDirect` 只接受 `DIRECT_USB`，否则立即 close 返回 null），并封装权限查询/请求、热插拔 `changes` | 编译通过；打开层要真机验 |
| `AnnieAudioSink` | 新增 `usbdacDirect: (Format) -> OutputPort?` 接缝：`chain` 要 `usbUac` 时先试它，返回 null 才走旧的 `ExclusiveOutput`；开成后 `routingReporter` 报实际通路与位深 | 默认 null，行为不变 |
| `AnnieRenderersFactory` | `internal var usbdacDirect`，与 `dapOpener` 同款注入点 | 编译通过 |
| `MediaPlayerBackend` | `_openUsbdacDirect(format)`：`MoreSettings.usbExclusive` 为真、非 raw DSD、`usbdacPcmRequest` 成得出来 → `UsbdacOutputFactory.openDirect()`（`forceDirect`、`allowConversion=false`）→ `UsbdacPort` | `assembleDebug` 通过 |

**现在的完整链路**（开关：设置里「USB 独占」开着）：

```
Media3 configure
  → AnnieAudioSink.configure  (chain 含 usbUac)
      → usbdacDirect(format)
          → MediaPlayerBackend._openUsbdacDirect
              → usbdacPcmRequest(rate, ch, pcmEncoding, EXACT)
              → usbdacPolicy(takeOver=true, allowConversion=false, allowFixedVolume=true, forceDirect=true)
              → UsbdacOutputFactory.openDirect → OutputSelector.open → SelectedOutput
              → UsbdacPort(SelectedOutput, counterRateHz)
      → 成功：用这个端口，并报 routingReporter(usbUac, null, bitDepth)
      → 失败/不满足：返回 null，原路退回 ExclusiveOutput（不消失、不改行为）
```

DSD 一律不进这条链（`_dsdTransport.isRaw` 直接返回 null），继续走原来的 DAP / DoP 通路。

当前 `:app:testDebugUnitTest` = **1164 tests / 0 failures**；`assembleDebug` = 29.13 MB。

### 设备侧核对（PLQ110 / Android 16，已装）

```
pm path          .../base.apk
dumpsys package  primaryCpuAbi=arm64-v8a   minSdk=26   targetSdk=36
ls lib/arm64     … libannieuac.so / libanniedsp.so / libannieoboe.so …
unzip -l base.apk 有 libusbdac.so
logcat           无 FATAL / UnsatisfiedLinkError / dlopen failed
```

即：新 AAR、minSdk 抬到 26、只打 arm64 这三件事在真机上成立，App 能正常启动。**DAC 通路本身还没响过**（这台平板当前没插 USB DAC）。

`libusbdac.so` 的 `DT_NEEDED` 只有 `liblog.so / libdl.so / libm.so / libc.so`（Rust 静态链，**不依赖 `libc++_shared.so`**，与我们已带的 `libusb-1.0.so` 也不共享 soname）。

开关：`MoreSettingsState.usbdacDirect`（默认 `true`），最终走不走库还要 `chain` 里含 `usbUac` —— 也就是设置里「USB 独占」开着。

## 5. 还没做（下一步顺序）

1. **真机验 DSD**：`native` / `dop` 各一首，看 `UsbdacNotes.lastOpenNote` 里的 `transport=` 与库返回的 `WriteFormat`。
2. 给 `usbdacDirect` 一条独立 UI 行（现在在设置页「USB 独占」下面，已有开关）。
3. 删自研：`native-uac.cpp`(3891) / `native-oboe-stream.cpp`(632) / `pcm-ring.h`(230) / `uac-policy.h`(51)、Kotlin 侧 `ExclusiveOutput` / `PcmEngine` / `AudioDirectProbe` / `AaudioProbe` / `ExclusiveVolume` / `DsdOutput` / `dsd/*`。
4. 保留：`dap/`（13 文件 2,976 行）+ `native-dap-dsd.cpp`(1087) + `OutputPort`/`UacRing`/`UacClock`/`ExclusiveClock`（DAP 依赖它们）。

## 5.1 DSD 交接（已完成的那一半）

库要的是**未打包的原始 1-bit 字节流**（每声道一字节、时间顺序、高位在前），而我们上游给的是已经打包好的线格式，所以加了一层逆变换 `dsd/DsdUnpack`：

| 上游形态 | 逆变换 | 单元测试 |
|---|---|---|
| `DSD_U32_BE`（native 默认，`packNativeWords`） | `unpackNativeWords(bigEndian=true)` | `DsdUnpackTest.native_big_endian_round_trips` |
| `DSD_U32_LE`（DAP 专用） | `unpackNativeWords(bigEndian=false)` | 同上 LE 用例 |
| DoP 载体（`DopPacker`，`[lo,hi,marker]`） | `unpackDopFrames`（丢标记、还原时序） | `DsdUnpackTest.dop_round_trips_and_drops_markers` |

往返测试直接用我们自己的 `NativeDsdPacker`/`DopPacker` 生成、再用 `DsdUnpack` 还原，断言与原始数组逐字节相同——**这保证逆变换与生产打包器严格互逆**，不是照着文档猜的。

传输选择：`_openUsbdacDirect` 现在按 `_dsdTransport` 构造 `StreamRequest.dsdNative(bitRate)` / `.dop(bitRate)`，并把打包形态传给 `UsbdacPort`；库开流失败会回 `Failed`，由老路径接手（老路径要的正是打包形态，两边互不干扰）。音量：`DacVolume.range`（dB）→ `HardwareVolumeCaps`（1/256 dB）→ `ExclusiveVolume`，滑块与音量键走同一条线。

## 5.2 探针

临时诊断（`UsbdacNotes.dump/record/sink`、端口首块指纹、解码器取样点、`configure` 链路 trace、`usbdac.txt` 落盘）**已全部移除**。保留的只有 `lastOpenNote` / `lastFailure` 两条，给诊断导出用。

## 6. 这台机器的构建注意事项

仓库里 `gradle.properties` 的 `-Xmx4G` 在本机会把 Gradle/Kotlin 守护进程撑死（页文件不足，`os::commit_memory` errno 1455）。改用仓库外的包装脚本传小内存即可，**不要把机器参数提交进仓库**：

```bat
:: D:\_ref\g.bat
@echo off
cd /d D:\AnnieMusic\android-native
call gradlew.bat %* "-Dorg.gradle.jvmargs=-Xmx1200m -XX:MaxMetaspaceSize=384m -XX:ReservedCodeCacheSize=96m -XX:+UseSerialGC" "-Pkotlin.compiler.execution.strategy=in-process"
```

用 `cmd /c "D:\_ref\g.bat :app:testDebugUnitTest --console=plain"` 调用。PowerShell 直接传 `-Dorg.gradle...` 会在第一个点处被拆开，不要用。
