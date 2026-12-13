package com.annieplayer.annie_music.kt.core.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 设备侧硬件音量的**调节能力**（Feature Unit 的 Volume 范围，1/256 dB 衰减量）与它报回的当前值。
 *
 * 范围是能力，`db` 是**换算到本方刻度**之后的电平：`[MIN_DB]..[MAX_DB]` 摊在设备的
 * `[min, max]` 上。两层刻度必须分开，因为设备自己报的单位与档数完全不受我们控制
 * （实测一台 UAC1 小尾巴报 −127 dB 却照常出声 —— 那条 FU 根本不在输出通路上）。
 */
data class HardwareVolumeCaps(
    val min: Int,
    val max: Int,
    val value: Int,
) {
    val span: Int get() = (max - min).coerceAtLeast(1)

    val fraction: Float get() = ((value - min).toFloat() / span).coerceIn(0f, 1f)

    /** 设备侧当前值换算成本方电平。 */
    val db: Float get() = ExclusiveVolume.MIN_DB + fraction * (ExclusiveVolume.MAX_DB - ExclusiveVolume.MIN_DB)

    fun withValue(v: Int): HardwareVolumeCaps = copy(value = v.coerceIn(min, max))

    /** 本方电平换算成设备侧要写入的值。 */
    fun deviceOf(db: Float): Int =
        (min + (db - ExclusiveVolume.MIN_DB) / (ExclusiveVolume.MAX_DB - ExclusiveVolume.MIN_DB) * span)
            .roundToInt().coerceIn(min, max)
}

/**
 * 独占通路的**专属音量**（音量键 + 右侧音量条的唯一真相）。
 *
 * ## 为什么必须单独一层
 *
 * 独占流绕开 AudioFlinger，`AudioTrack` / mixer 的那条音量通路对它不存在 —— 系统音量键
 * 调的是一个和声音无关的旋钮。所以这条通路的音量只能由我方记、我方施加。
 *
 * ## 与输出胶囊无关
 *
 * 这里改增益**不动** pill 的层级 / 颜色 / 文案（bit perfect 标志不随音量变化）。
 * 音量是用户对响度的选择，不是"链路做了什么处理"的证据，两者不能混在一个标志里。
 *
 * ## 单位
 *
 * 存 dB，不存 0..1。人耳对数感知，线性百分比的手感是错的（0.5 线性 ≈ −6 dB，
 * 听起来只"小一点"，到 0.1 才明显）。而且 dB 能直接算出代价：每 −6 dB 约丢 1 bit，
 * 24 bit 源在 −24 dB 只剩 20 bit —— 音量条上要显示这个数，用户自己判断值不值。
 *
 * ## DSD 直出
 *
 * DoP / Native 送的不是 PCM 样本，乘任何增益都会连帧标记 / 1-bit 流一起毁掉。
 * 那时 [linear] 恒为 1（不衰减），按键仍被**消费**（[step] 返回 true），
 * 由界面说明"由设备控制"，而不是让按键看起来坏了。
 */
object ExclusiveVolume {

    /** 静音档就是 [MIN_DB]：−60 dB 已在绝大多数设备的噪声底之下。 */
    const val MIN_DB = -60f
    const val MAX_DB = 0f
    const val STEP_DB = 1f

    /**
     * 设备报回的电平低于 `MIN_DB + 这个值` 时不采信。
     *
     * 判据不是"它是不是最小值"：UAC 里 `0x8000` 是 −∞，但实测有设备回一个**范围之内**的
     * 极小值（−127 dB）而声音照常 —— 那条 Feature Unit 压根不在输出通路上。
     * 一个正在出声的通路不可能处在 −54 dB 以下，所以这时的报数描述的不是我们听到的东西，
     * 拿它当事实就会把音量条冻在底部并显示一个不存在的衰减。
     */
    private const val REPORTED_FLOOR_DB = 6f

    /** 持久化的最小接口。生产实现是 SharedPreferences，测试用内存表。 */
    interface Store {
        fun get(key: String): Float?
        fun put(key: String, db: Float)
    }

    data class State(
        val routeKey: String = "",
        /** 现在是否有独占流可调（USB 独占 / AAudio 独占且已生效） */
        val available: Boolean = false,
        /** 这一首是 DSD 直出（DoP / Native）：可以按，但不能改我方增益 */
        val raw: Boolean = false,
        /**
         * 设备侧硬件音量的**范围**（Feature Unit 的 Volume 控制）。非 null 时衰减在 DAC 内部完成，
         * 送出去的 PCM 一个字节都不动；`db` 仍是唯一可读的电平。
         */
        val hardware: HardwareVolumeCaps? = null,
        val db: Float = MAX_DB,
        /** 每次按键自增。界面靠它重置"自动消失"计时（不用另带时间戳）。 */
        val tick: Long = 0L,
    ) {
        /** 按键被消费、但增益不可改 —— 界面据此说明原因。 */
        val locked: Boolean get() = available && raw && hardware == null

        /** 当前实际生效的衰减。硬件音量只是**实现这一档衰减的机构**，刻度仍以本方的 dB 为准。 */
        val effectiveDb: Float get() = db
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** 持久化后端；未注入时退化为纯内存（语义不变，只是重启不保留）。 */
    @Volatile
    private var store: Store? = null

    /**
     * 硬件音量的下发口（收到 1/256 dB 衰减量）。null = 这条流没有 Hardware Volume。
     *
     * 它只做一次 atomic store，真正的控制传输在 native 事件线程上排队执行
     * （见 `applyPendingHardwareVolume`）—— 在播放线程上做同步控制传输会直接欠载。
     */
    @Volatile
    private var hwWriter: ((Int) -> Unit)? = null

    fun init(store: Store) {
        this.store = store
    }

    /** 施加到 PCM 上的线性增益。raw / 非独占 / **硬件音量可用** 时一律 1f。 */
    val linear: Float
        get() {
            val s = _state.value
            if (!s.available || s.raw) return 1f
            if (s.hardware != null) return 1f
            return linearOf(s.db)
        }

    /** 当前按键是否归我们管（调用方据此决定吞事件还是交回系统）。 */
    val handles: Boolean get() = _state.value.available

    /**
     * 报告设备侧硬件音量能力（每次 `configure` 建立流之后调一次）。
     *
     * [writer] 收到的是 1/256 dB 衰减量，由 native 侧排队下发（不得在播放线程做控制传输）。
     * 传 null 表示这条流没有硬件音量，退回软件衰减。
     */
    fun attachHardware(caps: HardwareVolumeCaps?, writer: ((Int) -> Unit)?) {
        hwWriter = writer
        val cur = _state.value
        if (caps == null || caps.max <= caps.min) {
            if (cur.hardware != null) _state.value = cur.copy(hardware = null)
            return
        }
        val reported = caps.db
        val adopt = reported > MIN_DB + REPORTED_FLOOR_DB
        _state.value = cur.copy(
            hardware = if (adopt) caps else null,
            db = if (adopt) reported else cur.db,
        )
    }

    fun setRoute(routeKey: String, available: Boolean, raw: Boolean) {
        val cur = _state.value
        if (cur.routeKey == routeKey && cur.available == available && cur.raw == raw) return
        val stored = store?.get(keyOf(routeKey))?.coerceIn(MIN_DB, MAX_DB)
        val db = when {
            !available || routeKey == cur.routeKey -> cur.db
            stored != null -> stored
            cur.hardware != null -> cur.db
            else -> MAX_DB
        }
        _state.value = cur.copy(routeKey = routeKey, available = available, raw = raw, db = db)
    }

    /**
     * 一次按键。
     *
     * @return true = 已消费（调用方必须吞掉 key event，系统音量条才不会弹）；
     *         false = 这条通路不归我们管，交回系统。
     */
    fun step(up: Boolean): Boolean {
        val s = _state.value
        if (!s.available) return false
        if (s.raw && s.hardware == null) {
            _state.value = s.copy(tick = s.tick + 1)
            return true
        }
        val next = if (up) {
            (s.db + STEP_DB).coerceAtMost(MAX_DB)
        } else {
            (s.db - STEP_DB).coerceAtLeast(MIN_DB)
        }
        if (next == s.db) {
            _state.value = s.copy(tick = s.tick + 1)
            return true
        }
        val hw = s.hardware
        val device = hw?.deviceOf(next)
        _state.value = s.copy(
            db = next,
            hardware = if (hw != null && device != null) hw.withValue(device) else hw,
            tick = s.tick + 1,
        )
        if (device != null) hwWriter?.invoke(device)
        store?.put(keyOf(s.routeKey), next)
        return true
    }

    /** 供界面滑块直接设定（0..1 线性）。越界静默夹住。 */
    fun setLinear(linear: Float) {
        val s = _state.value
        if (!s.available) return
        if (s.raw && s.hardware == null) return
        val l = linear.coerceIn(0f, 1f)
        val db = dbOf(l).coerceIn(MIN_DB, MAX_DB)
        if (db == s.db) return
        val hw = s.hardware
        val device = hw?.deviceOf(db)
        _state.value = s.copy(
            db = db,
            hardware = if (hw != null && device != null) hw.withValue(device) else hw,
            tick = s.tick + 1,
        )
        if (device != null) hwWriter?.invoke(device)
        store?.put(keyOf(s.routeKey), db)
    }

    /** 测试用：清回初始态（不走真实 store）。 */
    internal fun resetForTest() {
        _state.value = State()
        store = null
        hwWriter = null
    }

    private fun keyOf(routeKey: String): String = "exclusive-vol:$routeKey"
}

/** dB → 线性。−60 dB → 0.001。 */
internal fun linearOf(db: Float): Float = 10f.pow(db / 20f)

/** 线性 → dB。0 及以下按静音档处理。 */
internal fun dbOf(linear: Float): Float =
    if (linear <= 0.0001f) ExclusiveVolume.MIN_DB else 20f * kotlin.math.log10(linear)

/**
 * 当前增益等效损失了多少位深（用于音量条上的代价提示）。
 *
 * 每 6.02 dB 掉 1 bit 是量化噪声的常识：位深提供的动态范围 ≈ `6.02 * bits`。
 * `sourceBits` 为 0（未知）时返回 0，宁可不写也不猜。
 */
internal fun effectiveBits(sourceBits: Int, db: Float): Int {
    if (sourceBits <= 0) return 0
    val lost = (-db / 6.0206f)
    return (sourceBits - lost).toInt().coerceIn(1, sourceBits)
}
