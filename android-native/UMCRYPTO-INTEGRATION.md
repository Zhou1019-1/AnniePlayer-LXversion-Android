# um_crypto 集成方案（QQ mflac 等加密音频）

> 目标：落雪插件（`tx` / `wy` / `kg` / `kw` 各源）返回的地址如果指向**加密音频**（mflac / mgg / qmc* / 以后的 ncm・kgm・kwm…），
> 播放与下载都拿到**明文**；命名统一用上游项目名 `um_crypto`，并为未来格式留出扩展位。
>
> 上游：`D:\lib_um_crypto_rust`（Apache-2.0 + MIT），Rust workspace，已含 QMC / NCM / KGM / KWM / JOOX / XIAMI / XMLY / QTFM / QRC / MG3D。

---

## 0.0 落地状态（本轮已实现并验证）

| 项 | 位置 | 证据 |
|---|---|---|
| Rust 侧 | `native/umcrypto/`（vendor 上游 + `umcrypto-jni`） | `cargo test -p umcrypto-jni --release` → **7 passed**；真值：64 KiB 密文用接口 ekey 解出与 `sample.flac` 同段逐字节相同 |
| 解密吞吐 | `umcrypto-jni/tests/throughput.rs` | `64 MiB in 6.320 ms → 10127 MiB/s`（解密永远不是瓶颈） |
| 产物 | `jniLibs/arm64-v8a/libumcrypto.so`（840.5 KB，SHA256 `19e26f95…`） | SONAME `libumcrypto.so`、LOAD 对齐 `0x4000` 均核过 |
| 构建接线 | `app/build.gradle.kts` 的 `buildUmcrypto` | `:app:assembleDebug` 出的 APK 内含 `lib/arm64-v8a/libumcrypto.so` |
| Kotlin 层 | `core/audio/umcrypto/`（Format / Probe / Keys / Sniffer / DataSource / Streams） | `gradlew :app:testDebugUnitTest` → 新增 **17 tests** 全绿 |
| 播放链路 | `MediaPlayerBackend` 4 处（含预热同源）+ cache key `:u1` | 见 §3.3 表格 |
| 下载链路 | `DownloadService._tryStreaming` / `_streamToFile` | 解密在嗅探之前，`StreamTag` 看到的就是明文 FLAC |
| ekey 契约 | `LxPluginHost.resolveMusicUrl` + `LxMediaUrlParser` | `#ekey=` 被拆出、不进播放地址；`LxMediaUrlParserTest` 9 条 |
| 落雪插件 | 仓库外：桌面 `坤音网关音源.js`（普通插件，无 `#@` 标识块；不进项目目录、不参与构建） | 端到端：插件返回 `…mflac?vkey=…#ekey=…`，ekey 与 `samples/sample.ekey` 逐字节相同，取回的前 64 KiB 与 Rust 夹具逐字节相同 |

**加密音频不落盘的落地方式**：解密发生在 `DataSource.read` / `DownloadService` 的 InputStream 上，
写盘（Media3 判断缓存、下载落点、打标）看到的**永远是明文**；密文只存在于网络缓冲里。

### 0.0.1 插件请求头 = 坤音 App 的 OkHttp 头集合

`kunyin_am.py:56-64`（反编译依据 `wa.java:585-608` / `uk1.java:11`：应用 `uk1.j = emptyMap()`，
**没有自定义头**）说明真机的头就是 OkHttp 默认 + 应用显式设的 `Content-Type`。插件里只补
**能由插件决定的两条**，其余交给宿主 OkHttp：

| 头 | 谁加 | 取值 |
|---|---|---|
| `Content-Type` | 插件 | `application/json; charset=utf-8` |
| `User-Agent` | 插件 | `okhttp/5.5.1`（宿主 OkHttp 默认不带 UA，不写就真缺） |
| `Host` / `Content-Length` / `Connection: Keep-Alive` / `Accept-Encoding: gzip` | 宿主 OkHttp（BridgeInterceptor） | 与真机同源 |
| ~~`Accept: application/json`~~ | **不写** | 真机没有这条（`uk1.j` 为空） |

`Accept-Encoding` 也不写进插件：`LxPluginHost.httpRequest` 会主动丢弃插件声明的该头，
由 OkHttp 自己加并透明解压（`LxPluginHost.kt:374` 那段注释就是踩过这个坑）。

实测（本轮）：`SENT_HEADERS {"Content-Type":"application/json; charset=utf-8","User-Agent":"okhttp/5.5.1","Accept-Encoding":"gzip","Content-Length":106}`
→ `code:200`、`ekey` 704 字符、返回 `ws6.stream.qqmusic.qq.com/F0M0003Qui1q2u1Zho.mflac?vkey=…`、
首 64 KiB 与 Rust 夹具逐字节相同。

---

## 0. 结论先行

| 结论 | 依据 |
|---|---|
| 现在**播放必失败、下载必失败**，且两者失败方式不同 | 播放：加密字节直接进 ExoPlayer；下载：`StreamTag` 认不出魔数 → 落盘路径 → 判失败 |
| 解密**可以做成流式、零落盘** | `QMC2Map::decrypt(data, offset)` 按**明文偏移**解，随机访问安全（`um_crypto/qmc/src/v2_map/mod.rs:18`） |
| 必须改**三处**，少一处就出隐性坏账 | 播放 DataSource、**整曲预热**的独立 DataSource、下载流；外加缓存 key 版本位 |
| 唯一的前置风险：**ekey 从哪来** | `samples/sample.mflac` 全文件无 footer、无 `QTag/STag/MusicEx/EKey` 标记，key 由 `samples/sample.ekey` 旁路给 |
| Rust 接入照抄现成两条范式即可 | `native/temari`（跨编脚本）+ `native/usbdac/crates/usbdac-jni`（纯 Rust JNI，单 `.so`，不动 CMake） |

---

## 1. 现状证据（代码级）

### 1.1 插件只吐一个裸 URL，没有任何字节级校验

- `app/src/main/java/com/annieplayer/annie_music/kt/data/source/LxPluginHost.kt:239-247`
  `resolveMusicUrl` 只做 `startsWith("http")` 与长度 ≤ 2048 的检查，**不看内容**。
- `.../data/source/MusicSourceProvider.kt:37-59` → `.../data/MusicRepository.kt:204-213`
  播放与下载拿的是**同一个字符串**，所以两端的加密判定必须各做一次（或集中在解析层，见 §3.4）。

### 1.2 播放链路：加密字节直接喂 ExoPlayer

- `.../core/audio/MediaPlayerBackend.kt:1973-1977` `_buildMediaItem(url)` 只 `setUri(url)`。
- DataSource 链在 `:471-483`：
  `OkHttpDataSource(globalOkHttp)` → `DefaultDataSource` → `CacheDataSource`（key 见 `:1766-1768`，`平台:id:音质`）。
- 解不出容器 → `onPlayerError` → `_handlePlaybackFailure`（`:1987`）重试一次后自动跳下一首。
  **用户看到的现象：QQ 无损点了没声、直接跳歌**。

### 1.3 整曲预热是**第二条独立链路**（最容易漏）

- `.../core/audio/MediaPlayerBackend.kt:1835-1885` `_startFullCacheWarm` 自己 `new` 一套
  `CacheDataSource(DefaultDataSource(OkHttp))` + `CacheWriter`，缓存 key 与播放**同一个**。
- 只改播放那条 → 预热把**密文**写进同一份缓存 → 下次播放命中"已缓存"的密文。
  表现是「第一次能放，第二次放不出」这类间歇性故障。**两处必须用同一个 factory。**

### 1.4 下载链路：靠魔数判格式，加密头必被拒 ——**而且代码里已经点名了这件事**

- `.../data/DownloadService.kt:407-424`：读 `head`（≤ `StreamTag.PEEK` 256 KB）→
  `StreamTag.extensionOf(head)`（`.../data/local/stream/StreamTag.kt:60`）。
- 认不出 → `_downloadLegacy`（`:471`），那里 `:503-511` 直接抛
  「下载内容不是可识别音频…（加密包或错误页）」。
- 关键：`:498-502` 的注释**原文就把 `mgg`/`mflac` 列为已知原因**——
  说明这条链路以前真的踩过"文件名 .flac、内容是密文"的坏账，于是改成宁可判失败。
  **也就是说：现在的行为是"故意拒绝加密包"，不是"碰巧失败"。集成解密是把这条规则的条件反过来
  （先解，再嗅探），而不是绕过它。**

### 1.5 Rust 接入的两条现成范式

| 范式 | 位置 | 要点 |
|---|---|---|
| 独立 Rust crate + 跨编脚本 | `native/temari/`（`build-android.ps1`、`README-ANDROID.md`） | `-Wl,-soname` + `-Wl,-z,max-page-size=16384`；没 cargo 时用入库 `.so` 降级 |
| 纯 Rust JNI（单 `.so`，无 C++ 包装） | `native/usbdac/crates/usbdac-jni`（`jni = "0.22"`） | 不需要 `src/main/cpp` 里再包一层 |
| Gradle 接线 | `app/build.gradle.kts:143-198`（`buildTemari` / `buildUsbdac`，`preBuild` 依赖） | `inputs.*` + `outputs.file(...)`，UP-TO-DATE 生效 |
| 溯源文档 | `BINARY-PROVENANCE.md` 第二节 | 每个自编 `.so` 给来源/版本/SHA256/构建脚本 |

**选型：走 usbdac 那条（纯 Rust JNI）**，因为 `um_crypto` 是纯 Rust API（无 C FFI），
自己写 JNI 比再套一层 C++ 干净，也不用动 `CMakeLists.txt`。

### 1.6 「接口会不会给 ekey」—— 分两种接口，结论相反

#### A. 坤音 App 网关（`D:\zhiyin\py\kunyin_am.py`）—— **给，而且就在同一个响应里**

`POST https://c.wwwweb.top/app/getUrl`，body `{platform, musicId, quality, authst}`。
`platform=qq` 实测（`0039MnYb0qxYhV` = 晴天）：

```text
128k        ext=mgg    ekey 704 字符   前缀 bGo4Tk12…
320k        ext=mgg    ekey 704 字符   前缀 ZWc4cHM3…
flac        ext=mflac  ekey 704 字符   前缀 TDZEZ3JJ…
atmos       ext=mflac  ekey 704 字符   前缀 YzY1dDJK…
flac24bit   ext=flac   ekey 0        ← 服务端直接给明文
hires       ext=flac   ekey 0        ← 同上
kg / kw / wy            ekey 0        ← 只有 QQ 的 mflac/mgg 才带 key
```

响应字段：`{code:200, message, quality, url, ekey, _cacheTTL}`。

三条硬证据：

1. 这个 `ekey` 与 `D:\lib_um_crypto_rust\samples\sample.ekey` **逐字节相同**（704 字符，程序比对 `True`）。
2. 接口给的 `url`（`http://aqqmusic.tc.qq.com/F0M0003Qui1q2u1Zho.mflac?vkey=…`）是
   **55,397,039 字节**，与 `samples/sample.mflac` 完全一致；头 16 字节也一致
   （`31 1b 36 71 7a 37 6a 12 25 61 62 72 35 70 d0 6e`）。
3. `samples/sample.flac` 与密文**同长**（55,397,039）→ **没有 footer**；
   尾部 512 字节搜不到 `fLaC/ID3/QTag/STag/MusicEx/EKey` → 解密是 1:1 等长替换。

即：`um_crypto` 自带的那份样本就是这个接口吐出来的，而它的 key 从来不在文件里。

ekey 形态：base64 704 字符 → 528 字节，**不以 `UVFNdXNpYyBFbmNWMixLZXk6`（v2 前缀）开头**
→ 走 `ekey.rs:46-63` 的 **v1** 分支（前 8 字节 header + TEA 正文）。

#### B. 三个落雪插件 —— 都只回 URL，拿不到 ekey

用 `落雪独家v5\reimplement\run_plugin.js`（真实 `lx-music-mobile` 的 `user-api-preload.js` + 同款原生桩，
即本项目宿主同源的运行环境）跑的结果：

| 插件 | 响应形状 | ekey |
|---|---|---|
| 独家音源 v9（`独家音源v9明文.js:93-99`） | `{"code":0,"msg":"success","data":"<直链>","extra":{quality,expire}}` | 没有 |
| ikun v4（`ikun_接手文档.md` §3.4） | 解密后 `{"code":200,"message","url"}` | 没有 |
| 苏澜 v11（`:420`） | `body.data.url` | 没有 |

```text
kw => {"code":0,…,data":"http://car-er.kuwo.cn/…/….flac"}
kg => {"code":0,…,data":"http://fsdg360.hw.kugou.com/…_quflac_….flac"}
wy => {"code":0,…,data":"http://m801.music.126.net/…/….flac"}
tx => {"code":2,"msg":"Object trans failure: 140017.","data":null}   ← 4 个 mid × 2 档位全挂
```

顺带两条事实：ikun 现在**全量返回演示 mp3**（连文档里"已验证真链"的 `wy/29771432/flac`、
以及独立 `ikun_client.py` 都回同一条 gitcode mp3 → 服务端/key 侧状态，与宿主无关）；
整个 `落雪独家v5` 资产里也搜不到 `mflac` / `.mgg` / `qqmusic.qq.com` 字样。

#### 结论（决定整个集成形态）

**ekey 由接口给，但落雪 `musicUrl` 的契约只能返回一个字符串 —— 所以必须约定 ekey 怎么随 URL 回到宿主。**
这是本方案唯一需要动宿主契约的地方，见 §3.6。文件 footer 只剩兜底价值
（非坤音来源的 QTag / PC1legacy 包仍可自解）。

### 1.7 上游能力与一个必须知道的边界

- QMC v2 密码器选择：`um_crypto/qmc/src/lib.rs:26-38` —— key 长度 1..=300 走 `MapL`，更长走 `RC4`。
- footer 四种：`um_crypto/qmc/src/footer/mod.rs:100-115`（STag / QTag / MusicEx / PCv1），
  其中 **QTag 与 PCv1(=EKey) 带 ekey，STag 与 MusicEx 不带**。
- ekey 两种形态（v1 / v2 前缀 `UVFNdXNpYyBFbmNWMixLZXk6`）：`um_crypto/qmc/src/ekey.rs:74-80`。
  坤音接口给的是 **v1**（§1.6 A）。
- `um_crypto/samples/sample.mflac`（55,397,039 字节）：**无 footer**（§1.6 A 已证），
  key 由坤音接口给 → 方案必须支持"外部 key 注入"，不能只靠嗅 footer。

---

## 2. 目录与命名（取项目名 `um_crypto`，留扩展位）

### 2.1 native

```text
native/umcrypto/                       ← vendor 自 D:\lib_um_crypto_rust（保留 LICENSE_APACHE / LICENSE_MIT / Changelog.md）
├─ Cargo.toml                          workspace = ["um_crypto/*", "umcrypto-jni"]
├─ rust-toolchain.toml                 照 temari：锁工具链，别人克隆不用猜版本
├─ build-android.ps1                   照 temari 的脚本：SONAME + 16KB 对齐 + 拷进 jniLibs
├─ README-ANDROID.md                   照 temari/README-ANDROID.md：来源·版本·SHA256·怎么重编
├─ um_crypto/                          上游 11 个子 crate 原样（qmc ncm kgm kuwo joox xiami xmly qtfm qrc mg3d utils）
└─ umcrypto-jni/                       本项目新增（唯一自己写的 crate）
   ├─ Cargo.toml                       [lib] name = "umcrypto", crate-type = ["cdylib"] → libumcrypto.so
   └─ src/
      ├─ lib.rs                        JNI 导出（5 个函数，见 §3.1）
      ├─ registry.rs                   format → 处理器的**唯一**分发表（加格式只动这里）
      ├─ probe.rs                      footer/魔数 → Descriptor(JSON)
      └─ qmc.rs                        qmc 适配（后续 ncm.rs / kgm.rs … 各一个文件）
```

为什么不是 `native/um-crypto`：上游 crate 名本身是 `um_crypto` / `umc_*`，目录保持一致，
以后 `cargo build -p umc_qmc` 之类的心智负担为零。

### 2.2 Kotlin

放在 `core/audio/umcrypto/`，与 Apple 的 `TemariDecryptor.kt`（`core/audio/apple/`）同级同风格 ——
它属于**音频管线**，不是"某个平台怎么说话"，所以不进 `data/sources/<platform>/`。

```text
core/audio/umcrypto/
├─ UmCryptoFormat.kt    格式枚举 + 明文扩展名 + 能力位（embeddedKey / needsExternalKey）
├─ UmCrypto.kt          JNI façade：loadLibrary("umcrypto")、Handle(Closeable)、接口化给单测注入假实现
├─ UmCryptoProbe.kt     纯逻辑：head/tail 字节 + contentLength → UmCryptoDescriptor（**可在 JVM 单测**）
├─ UmCryptoKeys.kt      播放地址 → ekey 的进程级登记表（见 §3.6），有界 + TTL
├─ UmCryptoDataSource.kt Media3 DataSource：open 时探一次（先查登记表，再查 footer），read 时按 offset 解
└─ UmCryptoStreams.kt   下载链路：把响应 InputStream 包成"解密且截掉 footer"的流
```

命名一律 `Um*` 前缀 + 用项目名，不从 `Qmc*` 起名 —— 因为马上要接 ncm/kgm。

---

## 3. 设计

### 3.1 JNI 契约（**格式无关**，这就是"空隙"）

```text
nativeProbe(headB64: String?, tailB64: String?, contentLength: Long): String?
        → JSON 或 null
nativeOpen(probeJson: String, ekeyOverride: String?): Long     // 0 = 失败
nativeDecryptRange(handle: Long, buffer: ByteArray, offset: Long)   // 原地解密
nativeDestroy(handle: Long)
nativeFormats(): String                                        // 能力表，日志/设置页用
```

`nativeProbe` 的 JSON（示例）：

```json
{"format":"qmc2","footerSize":283,"ekey":"QQMusic EncV2,Key:...","plainExt":"flac","embeddedKey":true}
```

规范：

- `format` 是**新增格式的唯一开关**：`qmc1`/`qmc2`/`ncm`/`kgm`/`kwm`/`joox`/`xiami`/`xmly`/`qtfm`/`unknown`。
- `footerSize` = 要**从尾部丢掉**的字节数（PCv1 是 0x2C4，MusicEx 0xC0，QTag 0x23…）。
- `embeddedKey=false` 时，`ekeyOverride` 是唯一出路；没有就返回"需要外部密钥"的明确错误，**不许静默出噪声**。
- `offset` 是**明文流内偏移**（与 `QMC2Map::decrypt` 语义一致），seek 后重新 `open` 也成立。

以后加格式：`registry.rs` 加一个模块 + 一行 `match`，`UmCryptoFormat` 加一个枚举值；
**播放/下载两条链路一行不改**。

### 3.2 探测（Probe）——什么时候花这一趟

顺序（每一步都便宜，命中即止）：

1. **头部魔数**：`fLaC` / `ID3` / `0xFFFx` / `OggS` / `RIFF` / `FORM` / `DSD ` / `ftyp` → **明文，直接放过**（0 次额外请求）。
2. **URL 后缀**：`.mflac` / `.mgg` / `.qmc*` / `.ncm` / `.kgm` → 标记"疑似加密"（**只是提示，不做判定**，
   QQ 的直链经常挂 `.mp3` 后缀；ikun 那版就回 `cdn-img.gitcode.com/...mp3`）。
3. 仍不确定 → 发一次 **Range 取尾 1024 字节**（`um_crypto` 的 `INITIAL_DETECTION_LEN` 就是 1024，
   `footer/mod.rs:14`）→ `nativeProbe`。footer 认得出来就是加密，认不出就当明文。

结果按 `url` 缓存（`ConcurrentHashMap<url, Descriptor>`），**每次 `open()` 不重复发请求**；
`contentLength` 变了（换链）就重探。

### 3.3 播放：`UmCryptoDataSource`

```text
CacheDataSource(upstream = UmCryptoDataSource(OkHttpDataSource(globalOkHttp)))
```

- `open(spec)`：定位到 `spec.position` → probe → 无加密就**纯转发**（零成本）；
  有加密就 `nativeOpen`，并把上游要读的**密文偏移**按明文偏移对齐（QMC 是 1:1，不加密长度 = 长度 - footerSize）。
- `read(buf, off, len)`：先 `inner.read` 拿密文，再 `nativeDecryptRange(handle, buf, plainOffset)` 原地解。
- 上报长度时用 `contentLength - footerSize`（能拿到就用真值，拿不到给 `LENGTH_UNSET`）。
- **缓存里落的是解密后的字节** —— 这是有意的（播放器读什么就缓存什么），
  与"缓存密文"的上游语义不同，必须在文档里写明。

必须改的四处（新 factory 只建一次，全部复用）：

| 位置 | 现状 | 改成 |
|---|---|---|
| `MediaPlayerBackend.kt:472-483` | `upstream = DefaultDataSource(OkHttp)` | `upstream = DefaultDataSource(UmCryptoFactory(OkHttp))` |
| `MediaPlayerBackend.kt:966-977` | 接管已有引擎时若 factory 缺失会**重建一套**（`adoptEngine` 降级路径） | 同样包上 UmCrypto，且写回 `AnnieAudioHolder` |
| `MediaPlayerBackend.kt:1841-1852` | 预热自己 new 一套 | 复用 `_upstream` 字段 |
| `MediaPlayerBackend.kt:1772-1774` | key = `平台:id:音质` | 加版本位 `平台:id:音质:u1`（防历史密文缓存命中；Apple 的 `v2` 是同一个教训） |

### 3.4 下载：包一层流，不动 `StreamTag`

`DownloadService.kt:407-424` 里，在 `_readUpTo` **之前**包：

```text
input  = UmCryptoStreams.wrap(sourceStream, descriptor)   // 解密 + 到 footer 前截断
total  = contentLength - descriptor.footerSize
```

于是 `head` 已经是明文 → `StreamTag.extensionOf(head)` 得到 `fLaC` → 扩展名 `.flac`，
标签写入、进度、`sink.patch` 全部沿用。`_downloadLegacy`（`:488-496`）同样两行。

**下载路径的好处**：不需要"先解到临时文件再打标"，也不产生中间文件，符合现有「一趟写盘」。

### 3.5 探测放在哪一层：选「Data Source 内」

三个候选：

| 方案 | 代价 | 结论 |
|---|---|---|
| `MusicRepository` 解析后就地探测并解密成临时文件 | 每首歌多一次整轨 IO + 磁盘 | ✗ 破坏即点即播 |
| `LxPluginSourceProvider` 里探测，把结果塞进 URL 的伪协议 | 要把 descriptor 传给 Media3，得造 URL 语法 | ✗ 破坏 `_cacheKeyOfSpec` |
| **DataSource / Stream 层探测** | 每个打开点各探一次（有缓存） | ✓ 两条链路各自独立生效，插件/内置、换链都不受影响 |

### 3.6 ekey 怎么从接口走到解密器（**唯一要动宿主契约的地方**）

接口把 `url` 和 `ekey` 一起给（§1.6 A），但落雪 `musicUrl` 只能返回一个字符串，
而 `LxPluginHost.resolveMusicUrl`（`:242-247`）现在还会 **拒绝长度 > 2048** 的返回值——
`url`(约 170) + `ekey`(704) + 分隔符 ≈ 900，仍在限内，但这条规则要一起复核。

三个方案：

| 方案 | 做法 | 评价 |
|---|---|---|
| **A. 插件侧把 ekey 塞进 fragment** | 返回 `http://…/x.mflac?vkey=…#ekey=<704>` | ✓ 推荐。fragment 不上网线、CDN 不受影响、`Uri` 天然解析；宿主 `resolveMusicUrl` 剥掉 fragment 再交下游 |
| B. 插件返回对象 | `{url, ekey}` | 需要改 `__lxInvoke` 的返回约定，兼容性风险大（其它插件仍返回字符串），只在自家插件可用 |
| C. 宿主自己调 `/app/getUrl` | 内置实现，绕过插件 | 等于把"国内四平台只走落雪插件"这条规则推翻，要单独决策 |

选 **A**，具体落点：

1. **插件侧**：`musicUrl` 返回 `url + "#ekey=" + ekey`（ekey 是 base64，`+/=` 需要 `encodeURIComponent`）。
2. **宿主侧**：`LxPluginHost.resolveMusicUrl` 拆出 fragment →
   主体 URL 返回给调用方；ekey 写进 `UmCryptoKeys`（`UmCryptoKeys.put(cleanUrl, ekey)`）。
   同时把长度校验改成"按主体 URL 计"（`:244`）。
3. **解密侧**：`UmCryptoDataSource.open()` / `UmCryptoStreams.wrap()` 先查 `UmCryptoKeys[url]`，
   命中就直接 `nativeOpen(probeJson, ekeyOverride)`；未命中才回落到 footer 嗅探。
4. **生命周期**：`targetDuration` 不适用，这里用接口给的 `_cacheTTL`（实测 5400 s）做 TTL，
   上限 32 条 LRU —— 与 `MediaPlayerBackend._cacheKeyByUrl` 同一个思路。
5. **下载/播放共用**：两条链路读同一张表，谁先解析谁登记，避免"播放登记了、下载又探一次"。

失败语义（不许静默）：命中不了 ekey 且 footer 也没有 → 抛
`"该地址是加密音频（mflac/mgg）但拿不到 ekey：插件需按约定把 ekey 放进 URL fragment"`。

---

## 4. 构建接线

`app/build.gradle.kts`（照 `:173-198` 的 `buildUsbdac` 抄一份）：

```kotlin
val umcryptoDir = rootProject.file("native/umcrypto")
val umcryptoSo  = file("src/main/jniLibs/arm64-v8a/libumcrypto.so")
val buildUmcrypto = tasks.register<Exec>("buildUmcrypto") { ... outputs.file(umcryptoSo) ... }
tasks.named("preBuild") { dependsOn(buildUmcrypto) }
```

- `inputs.dir(File(umcryptoDir, "um_crypto"))` + `umcrypto-jni/src` + 三个清单文件；
  改动任一 `.rs` 重编，未改 UP-TO-DATE。
- 非 Windows / 没 cargo → 脚本内降级用入库 `.so`（与 temari 一致）。
- **入库**：`libumcrypto.so` 随仓库提交（没装 Rust 的人也能出包）。
- `BINARY-PROVENANCE.md` 补一节：上游 `lib_um_crypto_rust`（版本取 `Cargo.lock`）+ 本项目 JNI 层，
  SHA256、构建脚本、入库 commit。

---

## 5. 验证

| # | 命令 | 期望 |
|---|---|---|
| 1 | `powershell -ExecutionPolicy Bypass -File native\umcrypto\build-android.ps1` | 出 `jniLibs/arm64-v8a/libumcrypto.so` |
| 2 | `llvm-readelf -d libumcrypto.so \| Select-String SONAME` | `libumcrypto.so` |
| 3 | `llvm-readelf -l libumcrypto.so \| Select-String LOAD` | 对齐 `0x4000` |
| 4 | `cargo test -p umcrypto-jni --release`（用 `samples/sample.mflac` + `sample.ekey`） | 解出的 flac SHA256 == `samples/sample.flac` |
| 5 | `gradlew :app:testDebugUnitTest` | Probe 判定表 / offset 算术 / 扩展名映射 |
| 6 | `gradlew :app:assembleDebug` + `adb install -r` | 出包 |
| 7 | `adb logcat -s LxPlugin UmCrypto` + 播一首 QQ 无损 | `probe format=qmc2 footerSize=… embeddedKey=true`，且**有声** |
| 8 | 下载同一首 → `ffprobe -v error -show_format 目标文件` | 容器 flac、时长正常、`format_tags` 有标题 |

第 8 步是**最有说服力的验收**：文件能过 ffprobe 就说明"字节是对的"，而不是"没报错"。

---

## 6. 风险与待确认

| 风险 | 影响 | 处置 |
|---|---|---|
| **ekey 传递**（接口给，但插件只能回字符串） | 没约定 → 拿到可播地址也解不了 | §3.6 方案 A（URL fragment）+ `UmCryptoKeys` 登记表；失败明确报错，不静默 |
| ekey 有效期 | 接口 `_cacheTTL=5400s`，过期后地址和 key 一起失效 | 登记表按 TTL 过期；播放失败重解析时连 ekey 一起换 |
| 每次 `open()` 探测 | 多 1 个 1 KB Range 请求 | 头部魔数优先 + URL 级缓存；明文文件 0 额外请求 |
| 缓存语义变化（密文 → 明文落盘） | 占用不变、可读性变强 | 写进 `docs/playback-strategy.md` 与本节；key 加版本位 |
| 预热与播放不同源 | 间歇性放不出 | §3.3 表格里第三行，**同源复用 factory** |
| `MapL` vs `RC4` 选择依赖 key 长度 | 长 key（>300B）走 RC4，seek 需要分段表 | 上游已实现（`v2_rc4/segment_key.rs`），JNI 层不要自己判断，交给 `QMCv2Cipher::new` |
| 上游许可证 | Apache-2.0 + MIT，双许可 | vendor 时保留 `LICENSE_APACHE` / `LICENSE_MIT` / `Changelog.md`，README-ANDROID 注明版本 |
| 只改下载不改播放（或反之） | 一半可用，最难查的一类 | P2 / P3 分开验收，各自有独立命令（§5 的 7、8） |

---

## 7. 分期

| 期 | 内容 | 完成判据 |
|---|---|---|
| **P0 契约** | 定下"插件把 ekey 放 URL fragment"（§3.6 方案 A），并让 `LxPluginHost.resolveMusicUrl` 拆 fragment + 登记 ekey；长度校验改按主体 URL 计 | 用坤音 `/app/getUrl` 的真实 `{url, ekey}` 造一条 `…#ekey=…`，宿主拆完主体 URL 与 `samples/sample.mflac` 完全一致 |
| P1 native | vendor 上游 + `umcrypto-jni` + 构建脚本 + Rust 测试（直接拿 `samples/sample.mflac` + 真 ekey 解，比对 `sample.flac`） | §5 的 1-4 全绿 |
| P2 下载 | `UmCryptoStreams` + `DownloadService` 两处 | §5 的 8 通过（下载文件过 ffprobe） |
| P3 播放 | `UmCryptoDataSource` + 四处接线 + cache key 版本 | §5 的 7 通过（有声、可 seek、二次播放命中缓存） |
| P4 扩展位 | `registry.rs` 接口化自检（拿 ncm/kgm 的真实样本各跑一次 `nativeProbe`，不一定接入 UI） | `nativeProbe` 能正确识别格式名 |
| P5 文档 | `native/umcrypto/README-ANDROID.md`、`BINARY-PROVENANCE.md`、`docs/playback-strategy.md` | 文档与实现一致 |

---

## 8. 明确不做

- 不按扩展名/平台/音质档位"猜"加密 —— 一律以字节为准（与 `StreamTag` 既有原则一致）。
- 不落"解密整轨临时文件"当主路径（只在没法流式的格式上作为备用分支）。
- 不在 Kotlin 里实现任何密码学（dex 是明码），全部在 `.so`。
- 不在宿主里硬编码任何一家的签名 / authst（宿主只认「URL + fragment 里的 ekey」这个通用约定）。
- 不把 ekey 写进缓存 key（它会轮换）；缓存 key 用 `平台:id:音质:u1`。
