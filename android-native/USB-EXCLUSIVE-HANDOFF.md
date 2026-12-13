# USB 独占交接（2026-12-02）

本文只写「压缩上下文后会丢、又不能从代码反推」的部分：当前状态、已验证/未验证的边界、以及下一步的入口。
代码本身是唯一事实来源；本文与代码冲突时以代码为准。

## 0. 一句话现状

独占链路的**编码、顺序、几何**三块今天全部重做过一遍，编译与单测通过、已装机，但**除 KA13 的"能播"之外，没有任何一处在真机上验证过**。
ECHO A 从未在正确编码下跑过一次。

## 1. 设备与链路事实（实测，不是推断）

| 设备 | VID:PID | 协议 | 关键事实 |
|---|---|---|---|
| FiiO KA13 | `0x2972:0x0062` | UAC2.0，高速 | clock **1**（恰好等于 AC 接口号 1）；有反馈端点，比值 1.000；`GET_CUR` 回 `6553600`（16.16 定点，不可用）；4 个 alt，`ep 0x03` |
| vivo 那台 UAC1 小尾巴 | `0x071b:0x320a` | UAC1.0，**全速** | alt 只有 1 个：`S16_LE 16bit 2ch 包长 192 ep 0x02`；**只声明 48000**；无 Clock Source（`clock 0`）；无反馈端点；`GET_RANGE` 不应答 |
| 水月雨 ECHO A | `0x3302:0x12c5` | UAC2.0 | alt 1/2/3（pkt 248/372/496），`ep 0x07`，**clock 30**；时钟源 27 与 30 都存在；`GET_INTERFACE` 回 35（固件乱回，仅告警） |

**内核门卫**（探针实测，PLQ110 与 vivo 都拦）：usbfs `check_ctrlrecip` 只看 `wIndex` 低字节是否为已 claim 的接口号。
KA13 能用，纯粹因为 `clock=1` 撞上接口 1；ECHO A `clock=30` 必被拦。

## 2. 今天改了什么（全部在 `app/src/main/cpp/native-uac.cpp`，除注明者）

按重要性：

1. **设率 `wIndex = (clock << 8) | acIf`**。这条曾被"改过一次"但**实际没留在文件里**（回退成了反向写法 `(acIf<<8)|clock`）。已重新改对，且现在走 `uacRateWIndexShifted()`，有宿主测试盯着。
   > KA13 上两种写法产生同一个字节 `0x0101`，所以它**永远测不出这个 bug**。
2. **Clock Selector 的值是 1-based 引脚号，不是时钟源 ID**。原实现写源 ID（如 30），越界。现走 `uacSelectorPin()`。依据：usbdac `alsa-parity.md`「verify each 1-based selector value through GET_CUR after SET_CUR」。
3. **设率顺序改为 `alt 0 → 写率 → alt N`**（原来是 `挂 alt N → 写率 → alt0 → altN`）。依据：libusbdac #122 + 内核 `snd-usb-audio`，「设备在流接口活跃时不认率变化」。用 `idleFirst = clockId>0 && clockFreqWritable(...)` 控制；`idleFirst` 时跳过 alt 回读校验。
4. **UAC1 端点的 `bmAttributes` bit0 门**：没声明采样率控制 → 一个字节都不发、直接判成功。这是"锁率设备"的通用处理（对应 libusbdac #128、海贝 `stream[38]&1`）。
5. **UAC1 端点设率路径可达**：`setRateV1(0, ...)` 原来整段塞在 `if (profile.clockId > 0)` 里，而 UAC1 的 `clockId` 恒为 0 → 那条路**从来没执行过**。已补 `else` 分支。
6. **UAC1 声明率守卫**：`clockId<=0 && !rates.empty() && 请求率不在声明里` → 拒开（`error=-17`），不再把 44.1k 硬送给 48k 设备。
7. **UAC1 连续率段**：`bSamFreqType==0` 时读 `minRate/maxRate`；摘要行现在会打印 `· 率 48000` 或 `· 率 44100..96000`。
8. **总线速度感知**：`mfps()` 读 `libusb_get_device_speed`（全速 1000 / 其余 8000）；`urbCount()` 由 `inFlightDepthMs()=60` 推；`fadePackets()` 同理。全速在飞深度从 **504 ms 降到 48 ms**。
9. **STALL 恢复**：`recoverIfStalled()` 在 `inFlight==0` 时 `clear_halt(epOut)`，最多 2 次，日志 `↺ 端点 STALL…`。
10. **版本判定改用 `bInterfaceProtocol`**（0x20→UAC2、0x30→UAC3），`bcdADC` 只兜底；日志同时打印两者。
11. **AC 接口 class-specific 描述符原始 dump**（`CS 24/xx len=N: …`），解析由此可离线核对。
12. **Feature Unit 按版式解析**（UAC1 `bControlSize`@5、位图@6；UAC2 固定 4 字节@5）。
13. **门卫探针 `hostBlocksEntityIndex()`**：向不存在实体 `0x00FE` 发 `GET_CUR`，`-1`=内核拦、`-9`=设备拒。错误文案据此分流。
14. **`kRequestTypeClassOutEp` 0x23 → 0x22**（recipient 从 Other 改为 Endpoint）。
15. **`releaseTransfers()` 从 `stopStream()` 拆出**（前者不动 alt，照海贝 `closeStream`）。
16. **`_deviceFixedRate` 接上 `UacOpenPolicy`**（Kotlin），后者是纯函数 + 9 条单测。
17. **日志**：`重建耗时 N ms（<来源>：…）`，来源为 `首次打开` / `换率重建` / `暂停恢复`。

新增文件：

- `app/src/main/cpp/uac-policy.h` —— 纯函数（编码、pin、URB 条数、淡变、包长、率声明判定）
- `tools/uac-policy-test.cpp` —— 17 条断言，**在 WSL 里用 g++ 跑，不需要 Android 也不需要设备**
- `app/src/main/java/.../core/audio/dsp/UacOpenPolicy.kt` + `UacOpenPolicyTest.kt`（9 条）

## 3. 已验证 / 未验证

已验证：

- `:app:assembleDebug` BUILD SUCCESSFUL
- `:app:testDebugUnitTest` **tests=1135 failures=0**
- 宿主机测试 17 条 **ALL PASS**（WSL）
- 已装 PLQ110，`lastUpdateTime=2026-12-02 16:34:20`，启动无 crash
- 用户确认 KA13 在"回退暂停拆流"那版**能正常播放**

未验证（这是最重要的边界）：

- **16:34 之后的所有改动没有任何真机数据**；
- **ECHO A 从未在正确编码 `(30<<8)|acIf` 下跑过一次**；
- UAC1 小尾巴没验过新的 alt 顺序与 `bmAttributes` 门；
- 暂停/恢复、STALL 恢复、全速几何，全部未验。

## 4. 已知问题（按证据强度）

| 问题 | 证据 | 状态 |
|---|---|---|
| 切歌后噪音（vivo + UAC1） | `率 48000` vs `rate=44100`、`under=543` | 已修（率守卫 + 策略），**待验** |
| 暂停后爆音（**只在 UAC1 设备**，KA13 不爆） | 差分证据：同一动作，高速不爆、全速爆 | 首怀疑"全速 504 ms 在飞队列"，已随几何改动消除；**待验** |
| 换率重建单边暂时无声 | 重建仅 24 ms，量级解释不了"暂时" | 未解释，**不要在此猜测下改代码** |
| ECHO A 开不出独占 | 机制已坐实（内核拦 + 编码），编码改动未验证 | 待验 |

**已回退的一件事**：把 `stopStream()` 塞进 `nativePause` 会让 KA13 **完全不能播放**。原因是 Media3 在 `playWhenReady=false` 的 configure 之后也会调 `pause()`，那次拆流没有对应的 resume。
→ 结论：**pause 回调里不得做任何破坏性动作**。要照海贝那样 standby，必须由独立生命周期线程按"意图 + 静默时长"执行。

## 5. 死代码（下次动手时清掉）

- `standby` 成员、`resumeFromStandby()`、`nativeResume` 里的 standby 分支——pause 回退后永不触发。

## 6. 与海贝的差距（逆出来的清单）

已搬：设率/读率编码、选择器编码+回读、UAC1 端点形式、先读后写、`bmControls` 可写门、版本来源、时钟源解析（`bCSourceID`/选择器/乘法器）、按总线速度的包几何、逐包小数累加、反馈归一化窗口、`closeStream` 的"不动 alt"。

未搬：`uac_package_adjust`（包长微调）、`uac_bus_speed`（速度人工覆盖）、按 vid/pid 的 quirk（设率前退 alt）、`uac_dsd_max_sample_rate`、4 槽流水反馈、`die` 后 `libusb_reset_device`、UAC3/BADD、FORMAT_TYPE_II、IAD 遍历。

## 7. 两个可参考的开源实现（结论：暂不集成）

- **ostrichbat2k/libusbdac**（GPL-3.0，从 Auxio 抽出）：UAC1/2/3 解析 + 等时传输 + Media3 `AudioOutputProvider`。**不播 DSD**。实测设备含一台 UAC1 全速、只支持 8000/48000 的 dongle——和我们那台同类。7 个 quirk flag 沿用内核 `QUIRK_FLAG_*` 命名。
- **johnneerdael/usbdac**（GPLv3，Rust core + Kotlin/Media3 AAR）：隐式反馈、UAC3 BADD、222 条 ALSA quirk 表、自带 DAC Validator App、8 台 DAC / 166 用例。

不集成的理由：会丢掉自研 DSD 通路（DoP/Native/Temari 已与 Apple 链路咬合），且全量回归 + 现有 `detail` 调试资产作废。
**但把它们的文档当规范读收益极高**——今天 20 分钟就从 `alsa-parity.md` 抓出选择器 pin 那个 bug。

## 8. 环境

- 仓库：`D:\AnnieMusic`，Android 工程 `D:\AnnieMusic\android-native`（只做 Kotlin/C++ 版，不碰 Flutter）。
- 开发机平板：OnePlus PLQ110 / Android 16，adb over Wi-Fi `192.168.3.10:5555`。**经常掉线**，掉了就 `adb connect 192.168.3.10:5555`。
- 构建（内存受限，必须带这些参数）：
  ```
  gradlew :app:assembleDebug -Dorg.gradle.jvmargs="-Xmx1200m -XX:MaxMetaspaceSize=448m -XX:ReservedCodeCacheSize=96m -XX:+UseSerialGC" -Pkotlin.compiler.execution.strategy=in-process
  ```
- 装机用流式安装（**不要** `--no-streaming`）。
- WSL：Ubuntu-22.04，gcc/g++/make/cmake 齐；**QEMU 6.2 已装**（`qemu-system-x86_64`，含 `qemu-xhci` 与 `usb-audio`，后者支持 `pcap=` 抓包）。
  - 已装 `linux-image-virtual`（5.15.0-204-generic，给 QEMU 当客户机内核）、`busybox-static`、`g++`。
  - `/dev/kvm` 不存在 → 只能 TCG（实测冷启动 2 秒出结果，够用）；
    `/sys/kernel/config` 不存在、`dummy_hcd`/`raw_gadget` 都不在 WSL 内核里 →
    **没法在 WSL 内核内部造一个真 USB 设备**，只能走 QEMU（见 §11）。
  - apt 源已从 aliyun（索引与 pool 不同步，会 404）换成清华，原文件备份在 `/etc/apt/sources.list.bak`。
  - 装包务必加 `--no-install-recommends`，否则会去拉 gstreamer/ceph/ovmf 那些 404 的可选包。

## 9. 下一步（按性价比排序，任选其一）

1. **先验这版**：插 ECHO A 与 UAC1 小尾巴各跑一首，导出诊断。看这几行：
   - `内核拦掉了 wIndex 不是接口号的类请求（EINVAL）`
   - `总线 全速（1 ms/包） · 在飞 48 包 / 2 条 URB（48 ms）`
   - `先把流接口停到 alt 0，再设率…` / `设率完成，重新选中 alt N`
   - `设率 wIndex=0x1E02: SET=? GET=?`（ECHO A，`acIf=2` 时应为 `0x1E02`）
2. **扩宿主测试**（不需要设备）：把 `AltProfile` 挑选逻辑、`packetFitsRate`、描述符解析也搬进 `uac-policy.h`，让 `tools/uac-policy-test.cpp` 覆盖"选哪个 alt / 装不装得下这个率"。
3. ~~**QEMU 虚拟 DAC**~~ **已完成**，见 §11：不需要 Alpine，也不需要把 native 剥成 Linux 可编译
   （探针直接走 usbfs ioctl，只复用 `uac-policy.h` 的纯函数）。
4. **做 usbdac 那两条"优先级更高的规则"**：优先保持设备当前时钟路由（不按率硬改）、换路失败要回滚。

## 10. 规则（照 AGENTS.md，别忘）

- 禁止写注释；注释与代码冲突时删注释。
- 改代码只走「读文件 → 定点替换」编辑工具，禁止脚本批量改源码。
- 一次只改一处，改完立刻 `assembleDebug` + `testDebugUnitTest`，装机确认能播再动下一处。
  （今天就因为一次推五处，把 KA13 弄哑过一次。）
- 只有用户说「提交」才 commit；从不 push。

## 11. QEMU 虚拟设备测试台（已建成，可用）

代码与用法在 `tools/qemu-uac/`（`README.md` 有全量说明）。不需要 KVM，2 秒出结果。

`qemu-system-x86_64 -kernel linux-image-virtual + busybox initramfs`，
加 `-device qemu-xhci -device usb-audio`。这台虚拟设备是
**固定率 UAC1 全速**（`46f4:0002`，全速，`ep=0x01 attr=0x0D maxpkt=192`，
`FORMAT_TYPE_I: ch=2 subframe=2 bitres=16，只声明 48000`），
`wMaxPacketSize=192` 正好等于 48 kHz 立体声 16 bit 的上限、没有余量 —— 和 vivo 小尾巴同一类。

探针不走 libusb，直接 ioctl `/dev/bus/usb`，所以能看到内核的**原始 errno**。

`run.sh on`（`usb-audio,multi=true`）给的是 4 个 alt 的多声道版本
（`alt1 192B/2ch、alt2 576B/6ch、alt3 768B/8ch`，全速），形状与 KA13 一样，
可以压"按声道数选 alt"那条逻辑——但选 alt 的实现不在 `uac-policy.h` 里，
所以现在只能看选项、断言不了选择结果（见 §12.2）。

### 五条实测结论

1. **内核 `check_ctrlrecip` 只看 `wIndex` 低字节**，与 Android 上的结论一致。
   同一个高字节、只改低字节，裁决就变：
   `wIndex=0x001E` → `rc=-2`（`did not claim interface 30`）；
   `wIndex=0x1E07` → `rc=-2`（`did not claim interface 7`）；
   `wIndex=0x1E01`（低字节 1 已 claim）→ **过闸**，`rc=-32` 是设备回 STALL。
   → `(clock << 8) | acIf` 是内核机制要求，不是某台设备的怪癖；
   `wIndex = clock` 只在时钟号恰好等于某个已 claim 接口号时碰巧通过
   （KA13 测不出来：clock=1、acIf=1 → 两种写法都是 `0x0101`）。
2. **`bmAttributes` bit0 是必要不充分**：这台 bit0=1 声称可写率，而
   `reqType∈{0x21,0x22} × wIndex∈{AC 接口,AS 接口,端点} × wValue∈{0x0100,0x0200,0x0001}`
   共 18 种组合**全部 STALL(-32)**。
   → `native-uac.cpp:1693` 那条 `declared` 兜底分支是这类设备的唯一活路，不能删。
3. **我们的 URB 几何干净**：24 包/URB × 2 条 URB（全速 48 ms 在飞），
   40 次完成、0 URB 出错、0 短包，累计 184320 字节 = 960 包 × 192 字节。
4. **错的采样率不报错**：按 44.1k 包长（176 字节）送，20 次完成、`status=0`、
   但 `actual_length=0`、总字节 0 —— 无 STALL 无错误码。
   → USB 层不会替我们发现率选错，防线只有应用层决策。
5. **`SET_INTERFACE` 不会因为在飞 URB 而被拒**（这台 xhci 返回 0，随后 URB 以 `ENOENT` 死）。
   → 拆流必须先 discard + reap 再切 alt，别指望用 `EBUSY` 兜住顺序错误。

### 它测不了什么（必须知道）

- **UAC2 整条路**：QEMU 6.2 没有 UAC2 设备 → 时钟源、Clock Selector、
  `wIndex = clockId` 的移位编码、四字节设率全部测不到。那部分仍只能靠真机（KA13 / ECHO A）。
- 反馈端点 / K 系数、DSD 与 DoP 的 alt 切换、UAC3（BADD）。
- 内核版本差异：这里是 5.15 x86，Android 是 arm64 GKI；机制相同，errno 可能不同。

### 一条"看起来像 bug、其实不是"的现象

`setRateV1` 在这台设备上必然返回 -1（两个候选 `0x21/iface`、`0x22/ep` 都 STALL），
而且每次 STALL 都会 `libusb_clear_halt(dev, 0)`。这是设计内的：随后由
`declared` 分支把 `rateState` 归零。真机上 vivo 小尾巴走的就是这条路。

## 12. 下一步（更新版）

1. **先验这版真机**（同 §9.1）。QEMU 已经排除了"内核闸门"和"URB 几何"两块，
   剩下没证的就是 UAC2 那条（ECHO A `wIndex=0x1E02`）。
2. **把 QEMU 的结论固化进宿主单测**：`uac-policy.h` 里补
   `alt 挑选`、`packetFitsRate`、UAC1/FORMAT_TYPE_I 描述符解析，
   在 `tools/qemu-uac/uac-probe.cpp` 的 `[DECISION]` 段已有可直接断言的真值
   （192 字节 / 48000 声明 / 48 帧上限 / 96000 装不下）。
3. 死代码清理（§5）。
4. usbdac 那两条优先级更高的规则（§9.4）。
