# QEMU 虚拟 UAC 设备测试台

在没有真机、或者要复现某个"设备侧行为"的时候，用它。QEMU 的 `usb-audio` 是一台
**固定率 UAC1 全速设备**（`bmAttributes` bit0 声称可写率，实际任何设率请求都 STALL），
和 vivo UAC1 小尾巴同一类，正好能压出"设备沉默"这条分支。

## 组成

| 文件 | 作用 |
|---|---|
| `uac-probe.cpp` | 直接走 `/dev/bus/usb` 的 usbfs ioctl（不依赖 libusb），打印每一次控制传输的原始返回值和 errno；末尾用 `app/src/main/cpp/uac-policy.h` 的纯函数算一遍决策，跟设备实际反应对照 |
| `build-initramfs.sh` | 用宿主机 `linux-image-virtual` 的内核 + busybox 拼一个最小 initramfs（不需要 KVM） |
| `run.sh` | 起 QEMU（`qemu-xhci` + `usb-audio`），串口输出全量日志，同时用 `pcap=` 抓 USB 包 |

## 跑

```bash
sudo apt-get install -y --no-install-recommends linux-image-virtual g++
cd /path/to/android-native/tools/qemu-uac
g++ -static -O2 -Wall -Wextra -o /tmp/uac-probe uac-probe.cpp
bash build-initramfs.sh
bash run.sh off          # 参数是 usb-audio 的 multi=
# 日志 /tmp/uac-qemu/uac-off.log   抓包 /tmp/uac-qemu/uac-off.pcap
```

无 KVM 也能跑（TCG），冷启动到出结果约 2 秒。

> 探针里的 `PPU=24` 与 `inFlightDepthMs=60` 是**手抄** `native-uac.cpp` 的
> `kPacketsPerUrb` / `inFlightDepthMs()`，不是从 App 代码读出来的。改了那边要同步这边，
> 否则 `[ISO]` 段测的就不是真实几何。

## 这台"设备"的事实（实测）

```
vid:pid=46f4:0002  bcdUSB=0100  full-speed  mfps=1000
if0 = AudioControl (class 01 sub 01)  numEndpoints=0
if1 alt0 = AudioStreaming  numEndpoints=0
if1 alt1 = AudioStreaming  ep=0x01 attr=0x0D maxpkt=192 interval=1
AS_GENERAL: bTerminalLink=1 bDelay=0 wFormatTag=0x0001 (PCM)
FORMAT_TYPE_I: ch=2 subframe=2 bitres=16  bSamFreqType=1  48000
```

`wMaxPacketSize=192` = 48 帧 × 4 字节 × 1 ms，**正好等于 48 kHz 立体声 16 bit 的上限**，
没有余量：这台设备数学上做不了 96 kHz（96 帧 > 48），和 vivo 小尾巴一致。

`run.sh on`（即 `usb-audio,multi=true`）会给出**四个 alt 设置**的多声道版本，
形状和 KA13 一样（区别是 KA13 是高速、包长 248/372/496）：

```
if1 alt0  eps=0
if1 alt1  ep=0x01 maxpkt=192  FORMAT_TYPE_I ch=2 subframe=2 bitres=16 48000
if1 alt2  ep=0x01 maxpkt=576  FORMAT_TYPE_I ch=6 subframe=2 bitres=16 48000
if1 alt3  ep=0x01 maxpkt=768  FORMAT_TYPE_I ch=8 subframe=2 bitres=16 48000
```

用它来压"按声道数选 alt"这条逻辑；但**选 alt 的实现不在 `uac-policy.h` 里**（在
`native-uac.cpp` 的描述符遍历里），所以现在只能看选项、不能断言选择结果。

## 五条结论（每条都对应日志里的行）

1. **内核 `check_ctrlrecip` 只看 `wIndex` 低字节**，与 Android 上的结论一致。
   同一个高字节、只改低字节，裁决就变：

   ```
   [GATE-raw30]       wIndex=0x001E -> rc=-2   usbfs: did not claim interface 30 before use
   [GATE-clock30-if7] wIndex=0x1E07 -> rc=-2   usbfs: did not claim interface 7 before use
   [GATE-clock30-if1] wIndex=0x1E01 -> rc=-32  过闸（接口 1 已 claim），请求到设备后 STALL
   ```

   → `(clock << 8) | acIf` 这个编码不是"某台设备的怪癖"，是内核机制要求的；
   `wIndex = clock` 只有在时钟号恰好等于某个已 claim 的接口号时才会碰巧通过
   （KA13：clock=1、acIf=1，两种写法都是 `0x0101`，所以测不出来；ECHO A：clock=30，立刻死）。

2. **`bmAttributes` bit0 是必要不充分条件**：这台设备 bit0=1（声称可写率），
   而 `reqType ∈ {0x21, 0x22} × wIndex ∈ {AC 接口, AS 接口, 端点} × wValue ∈ {0x0100, 0x0200, 0x0001}`
   共 18 种组合**全部 STALL(-32)**。
   → 设率失败必须能靠"该 alt 声明了这个率"兜住（`native-uac.cpp` 1693 行那条 `declared` 分支）；
   光有 bit0 就认定"能写"会把这类设备判死。

3. **我们的 URB 几何在这台设备上跑得很干净**：24 包/URB × 2 条 URB（全速 = 48 ms 在飞），
   40 次完成 / 0 个 URB 出错 / 0 个包短读，累计 184320 字节 = 960 包 × 192 字节。

4. **错的采样率不会报错**：按 44.1k 的包长（176 字节）送进去，20 次完成、`status=0`、
   但 `actual_length=0`、总字节 0 —— 没有 STALL、没有错误码。
   → USB 层不会替我们发现"率选错了"，唯一的防线是应用层自己的决策。

5. **`SET_INTERFACE` 不会因为还有在飞 URB 而被拒**：这台设备的 xhci 返回 0，
   随后那些 URB 以 `ENOENT` 死掉。→ 拆流必须先 discard + reap 再切 alt，
   不能指望拿到 `EBUSY` 来兜住顺序错误。

## 它测不了什么

- **UAC2**：QEMU 6.2 没有 UAC2 设备，时钟源 / Clock Selector / `wIndex=clockId` 那条路完全测不到。
- **反馈端点**（异步 IN 反馈）与 K 系数：`usb-audio` 不实现。
- **DSD / DoP 的 alt 切换**：设备只有 S16 一个格式。
- **内核版本差异**：这里是 5.15 x86；Android 上是 arm64 的 GKI 内核。机制相同，errno 可能不同
  （libusb 把 ENOENT 折成 `LIBUSB_ERROR_IO`，所以在 App 侧只看到 -1）。

## 想测真设备怎么办

QEMU 的 `usb-host` 只在 POSIX 宿主机上可用，Windows 上不能把本机 USB 透传进 Linux 客户机。
真设备仍然只能靠在 Android 上跑；这个测试台的定位是"把设备侧的沉默行为变成可复现的日志"。
