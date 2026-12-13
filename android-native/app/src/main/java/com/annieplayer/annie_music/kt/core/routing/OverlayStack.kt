package com.annieplayer.annie_music.kt.core.routing

/**
 * 浮层的「谁盖谁」与「谁先吃返回」在本文件写一次，别处不再重复。
 *
 * 两条规则互为**逆序**，这是 Compose 的硬约束而不是约定：
 * 绘制顺序 = 组合顺序（后声明者画在上面）；返回派发 = 注册逆序（后声明者先收到）。
 * 所以只要把声明顺序排对，两个问题会同时正确 —— 反过来也成立：
 * 一旦某处「返回关错页」，先查它在 `AppShell` 里的声明位置，而不是去改优先级表。
 *
 * 本文件只描述顺序与裁决，不依赖 ViewModel / Composable：
 * - [BACK_RULES] / [BACK_PRIORITY]：返回优先级，从高到低。
 * - [RENDER_ORDER]：绘制顺序，从底到顶，就是前者的逆序（由它派生，不手工维护）。
 * - [handleBack]：纯函数裁决。
 */
enum class BackTarget(
    /** 稳定标识，保留英文以对齐 Flutter 语义。 */
    val key: String,
) {
    /** 单曲操作菜单。 */
    SONG_ACTIONS("songActions"),

    /** 本地歌曲删除确认弹窗（模态，优先级高于 ⋮ 面板：它弹出时 ⋮ 已经关掉了）。 */
    LOCAL_DELETE("localDelete"),

    /** 音质选择器（下载 / 批量共用）。 */
    QUALITY_PICKER("qualityPicker"),

    /**
     * 多选操作抽屉。
     *
     * 排在 [QUALITY_PICKER] **之后**（= 优先级更低）：抽屉里的「下载」会先关抽屉、
     * 再弹音质面板，两者不会同时可见；万一将来同时可见，也该先关面板。
     */
    MULTI_SELECT("multiSelect"),

    /** 「添加到」面板（选歌单）。 */
    PLAYLIST_PICKER("playlistPicker"),

    /** 播放队列抽屉。 */
    QUEUE("queue"),

    /** 全屏播放器覆盖层。 */
    PLAYER_OVERLAY("playerOverlay"),

    // ── 页面级 / 全局面板 ─────────────────────────────────────────────────────────────
    //
    // 这一组全部排在 [PAGE] **之上**：它们出现时，详情页不许再吃返回（否则页面会在面板
    // 背后把自己的子标签 / 多选状态悄悄改掉，表现为「返回键没反应」）。
    //
    // 它们在 `AppShell` 里的声明位置都在 `pageStack` 之后，所以实际互斥顺序本来就由
    // **注册顺序**决定（见 7.5）；这里登记只是为了 `handleBack` 能裁决 PAGE / SEARCH
    // 两个处理器该不该启用。组内顺序按声明顺序的逆序排，仅作阅读用。
    LAN_REMOTE("lanRemote"),
    TRANSLATE_PICKER("translatePicker"),
    CACHE_CLEAR("cacheClear"),
    UPDATE_DIALOG("updateDialog"),
    CONTACT("contact"),
    SOURCE_PICKER("sourcePicker"),
    LX_PLUGIN_MANAGER("lxPluginManager"),

    /**
     * 「DSD 输出」页。
     *
     * 它是**更多设置的子页**，所以排在 [MORE_SETTINGS] 之上：返回时先关 DSD 页，
     * 再关更多设置 —— 顺序反了会表现为「返回键把两层一起关掉」。
     */
    DSD_OUTPUT("dsdOutput"),

    DIAGNOSTICS("diagnostics"),
    OUTPUT_CAPABILITIES("outputCapabilities"),
    TUNING("tuning"),

    MORE_SETTINGS("moreSettings"),
    KKBOX_ACCOUNT("kkboxAccount"),
    QOBUZ_TOKEN("qobuzToken"),
    APPLE_SERVICE("appleService"),
    LOCAL_SCAN("localScan"),

    /** 页面栈（`UiState.pageStack`）非空：至少有一个子页面压在根页之上。 */
    PAGE("page"),

    /**
     * 搜索页的多选态（`selectedSongs` 非空）。
     *
     * 搜索结果的一种**形态**，不是浮层；但返回必须能退它 —— 否则勾了几首歌再按返回，
     * 会直接把搜索态收掉（甚至弹退出确认），选中列表纹丝不动。
     * 排在 [SEARCH] 之上：先退多选，再收搜索态。
     */
    SEARCH_SELECTION("searchSelection"),

    /**
     * 主页的搜索态展开（`UiState.homeSearchExpanded`）。
     *
     * 搜索不是独立页面，但它**压在主页之上**，所以顺序排在 [PAGE] 之后：
     * 详情页开着时返回先关详情，详情关了才收搜索态。
     */
    SEARCH("search"),

    /** 下载队列页 / 面板。 */
    DOWNLOAD_QUEUE("downloadQueue"),

    /** 侧边菜单抽屉。 */
    MENU_DRAWER("menuDrawer"),

    /** 横屏播放页的「先回到竖屏」这一级返回。 */
    PLAYER_PORTRAIT("playerPortrait"),

    /** 没有任何覆盖层消费该次返回，交还系统或上层处理。 */
    NONE("none"),
}

/**
 * 各覆盖层当前是否可见的简单快照。UI 层可从任意来源（ViewModel、Composable
 * 状态或直接传字面量）填充，本文件不依赖它们是否存在。
 */
data class OverlayVisibilityFlags(
    /** 单曲操作菜单是否可见。 */
    val songActions: Boolean = false,
    /** 多选操作抽屉是否可见。 */
    val multiSelect: Boolean = false,
    /** 「添加到」面板（选歌单）是否可见。 */
    val playlistPicker: Boolean = false,
    /** 音质选择器是否可见（下载与批量任一即可）。 */
    val qualityPicker: Boolean = false,
    /** 播放队列抽屉是否可见。 */
    val queue: Boolean = false,
    /** 全屏播放器覆盖层是否可见。 */
    val playerOverlay: Boolean = false,
    /** 横屏播放页是否处于「按一次返回先回竖屏」的态。 */
    val playerPortrait: Boolean = false,
    /** 翻译语言选择器是否可见（`TranslatePicker.visible`，不在 UiState 里）。 */
    val translatePicker: Boolean = false,
    /** 清缓存确认弹窗是否可见。 */
    val cacheClear: Boolean = false,
    /** 本地歌曲删除确认弹窗是否可见。 */
    val localDelete: Boolean = false,
    /** 检查更新弹窗是否可见。 */
    val update: Boolean = false,
    /** 联系方式弹窗是否可见。 */
    val contact: Boolean = false,
    /** 音源选择器是否可见（`SearchScreenState.sourcePickerVisible`，不在 UiState 里）。 */
    val sourcePicker: Boolean = false,
    /** 落雪插件管理页是否可见。 */
    val lxPluginManager: Boolean = false,
    /** 「DSD 输出」页是否可见。 */
    val dsdOutput: Boolean = false,
    /** 更多设置页是否可见。 */
    val moreSettings: Boolean = false,
    /** KKBOX 账号面板是否可见。 */
    val kkboxAccount: Boolean = false,
    /** Qobuz Token 面板是否可见。 */
    val qobuzToken: Boolean = false,
    /** Apple 服务面板是否可见。 */
    val appleService: Boolean = false,
    /** 本地扫描面板是否可见。 */
    val localScan: Boolean = false,
    /** 「遥控 PC 端安妮播放器」整页浮层是否可见。 */
    val lanRemote: Boolean = false,
    /** 「调音」面板是否可见（更多设置的子面板）。 */
    val tuning: Boolean = false,
    /** 「输出能力（实测）」面板是否可见。 */
    val outputCapabilities: Boolean = false,
    /** 「诊断日志」面板是否可见。 */
    val diagnostics: Boolean = false,
    /** 页面栈是否非空（有子页面压在根页之上）。 */
    val page: Boolean = false,
    /** 搜索页是否处于多选态（有勾选的歌）。 */
    val searchSelection: Boolean = false,
    /** 主页的搜索态是否展开。 */
    val searchExpanded: Boolean = false,
    /** 下载队列是否可见。 */
    val downloadQueue: Boolean = false,
    /** 侧边菜单抽屉是否可见。 */
    val menuDrawer: Boolean = false,
) {
    val anyModal: Boolean
        get() = playerOverlay || menuDrawer || downloadQueue || qobuzToken || kkboxAccount ||
            appleService || localScan || moreSettings || dsdOutput || lxPluginManager || lanRemote

    val anySheet: Boolean
        get() = songActions || multiSelect || playlistPicker || qualityPicker ||
            queue || translatePicker || sourcePicker || cacheClear || update || contact ||
            localDelete
}

/** 单条返回规则：目标 + 判定其是否处于激活状态的谓词。 */
private class BackRule(
    /** 命中后应被消费的目标。 */
    val target: BackTarget,
    /** 该目标是否可见。 */
    val isActive: (OverlayVisibilityFlags) -> Boolean,
)

/**
 * 返回手势优先级（从高到低）的纯数据表。
 *
 * 顺序来源（Flutter 原顺序）：
 * songActions -> qualityPicker -> queue -> playerOverlay ->
 * album / singer / playlist detail -> downloadQueue -> menuDrawer。
 */
private val BACK_RULES: List<BackRule> = listOf(
    BackRule(BackTarget.LOCAL_DELETE) { it.localDelete },
    BackRule(BackTarget.SONG_ACTIONS) { it.songActions },
    BackRule(BackTarget.QUALITY_PICKER) { it.qualityPicker },
    BackRule(BackTarget.PLAYLIST_PICKER) { it.playlistPicker },
    BackRule(BackTarget.MULTI_SELECT) { it.multiSelect },
    BackRule(BackTarget.QUEUE) { it.queue },
    BackRule(BackTarget.PLAYER_PORTRAIT) { it.playerPortrait },
    BackRule(BackTarget.PLAYER_OVERLAY) { it.playerOverlay },
    BackRule(BackTarget.LAN_REMOTE) { it.lanRemote },
    BackRule(BackTarget.TRANSLATE_PICKER) { it.translatePicker },
    BackRule(BackTarget.CACHE_CLEAR) { it.cacheClear },
    BackRule(BackTarget.UPDATE_DIALOG) { it.update },
    BackRule(BackTarget.CONTACT) { it.contact },
    BackRule(BackTarget.SOURCE_PICKER) { it.sourcePicker },
    BackRule(BackTarget.DSD_OUTPUT) { it.dsdOutput },
    BackRule(BackTarget.LX_PLUGIN_MANAGER) { it.lxPluginManager },
    BackRule(BackTarget.DIAGNOSTICS) { it.diagnostics },
    BackRule(BackTarget.OUTPUT_CAPABILITIES) { it.outputCapabilities },
    BackRule(BackTarget.TUNING) { it.tuning },
    BackRule(BackTarget.MORE_SETTINGS) { it.moreSettings },
    BackRule(BackTarget.LOCAL_SCAN) { it.localScan },
    BackRule(BackTarget.KKBOX_ACCOUNT) { it.kkboxAccount },
    BackRule(BackTarget.QOBUZ_TOKEN) { it.qobuzToken },
    BackRule(BackTarget.APPLE_SERVICE) { it.appleService },
    BackRule(BackTarget.DOWNLOAD_QUEUE) { it.downloadQueue },
    BackRule(BackTarget.MENU_DRAWER) { it.menuDrawer },
    BackRule(BackTarget.PAGE) { it.page },
    BackRule(BackTarget.SEARCH_SELECTION) { it.searchSelection },
    BackRule(BackTarget.SEARCH) { it.searchExpanded },
)

/** 仅暴露目标次序的只读列表，供 UI 层展示或断言。 */
val BACK_PRIORITY: List<BackTarget> = BACK_RULES.map { it.target }

/**
 * 自底向上的绘制顺序 = [BACK_PRIORITY] 的逆序。
 *
 * 由 [BACK_PRIORITY] 派生而不是手工再列一份：手工维护的那份曾经漏掉
 * `PLAYLIST_PICKER_SHEET`、也从来没覆盖后来加的十几个面板，却仍被注释当成权威，
 * 结果「文档说的」和「代码做的」长期对不上。派生之后两者不可能再漂。
 */
val RENDER_ORDER: List<BackTarget> = BACK_PRIORITY.asReversed()

/**
 * 解析「本次返回手势应由哪个覆盖层先处理」。
 *
 * 返回 [BACK_RULES] 中第一个处于可见状态的规则目标；若全部不可见，
 * 返回 [BackTarget.NONE]，表示交还系统 / 上层处理。查找按优先级进行，
 * 是纯函数，无副作用。
 */
fun handleBack(flags: OverlayVisibilityFlags): BackTarget =
    BACK_RULES.firstOrNull { it.isActive(flags) }?.target ?: BackTarget.NONE

fun activeTargets(flags: OverlayVisibilityFlags): List<BackTarget> =
    BACK_RULES.filter { it.isActive(flags) }.map { it.target }

/**
 * 底部胶囊该怎么让位。
 *
 * 以前这是一份手写布尔列表（`AppShell` 的 `hideBottomBar`），和 [BACK_RULES] 各写一遍，
 * 于是漏了 `PLAYER_OVERLAY`：播放页全屏盖住底栏，但底栏仍留在无障碍树里，
 * TalkBack 能划到底下的四个 tab。把「谁该挡住底栏」挪到目标自己身上，漏一个就编译不过。
 */
enum class BarPolicy {
    /** 底栏照常显示、照常可读（底部 sheet / 搜索态 / 页内小面板）。 */
    Keep,

    /** 底栏整段不组合：全屏菜单子页，打开时不需要播放条 morph 动画。 */
    Hide,

    /** 底栏保留组合（要播 morph / 封面飞行动画）但不进无障碍树：播放页、详情页。 */
    HideSemantics,
}

val BackTarget.barPolicy: BarPolicy
    get() = when (this) {
        BackTarget.SONG_ACTIONS,
        BackTarget.QUALITY_PICKER,
        BackTarget.MULTI_SELECT,
        BackTarget.PLAYLIST_PICKER,
        BackTarget.QUEUE,
        BackTarget.LOCAL_DELETE,
        BackTarget.SOURCE_PICKER,
        BackTarget.TRANSLATE_PICKER,
        BackTarget.PLAYER_PORTRAIT,
        BackTarget.SEARCH_SELECTION,
        BackTarget.SEARCH,
        BackTarget.PAGE,
        BackTarget.NONE,
        -> BarPolicy.Keep

        BackTarget.PLAYER_OVERLAY,
        -> BarPolicy.HideSemantics

        BackTarget.LAN_REMOTE,
        BackTarget.CACHE_CLEAR,
        BackTarget.UPDATE_DIALOG,
        BackTarget.CONTACT,
        BackTarget.LX_PLUGIN_MANAGER,
        BackTarget.DSD_OUTPUT,
        BackTarget.DIAGNOSTICS,
        BackTarget.OUTPUT_CAPABILITIES,
        BackTarget.TUNING,
        BackTarget.MORE_SETTINGS,
        BackTarget.KKBOX_ACCOUNT,
        BackTarget.QOBUZ_TOKEN,
        BackTarget.APPLE_SERVICE,
        BackTarget.LOCAL_SCAN,
        BackTarget.DOWNLOAD_QUEUE,
        BackTarget.MENU_DRAWER,
        -> BarPolicy.Hide
    }

fun barPolicyOf(flags: OverlayVisibilityFlags): BarPolicy {
    val active = activeTargets(flags).map { it.barPolicy }
    return when {
        BarPolicy.Hide in active -> BarPolicy.Hide
        BarPolicy.HideSemantics in active -> BarPolicy.HideSemantics
        else -> BarPolicy.Keep
    }
}
