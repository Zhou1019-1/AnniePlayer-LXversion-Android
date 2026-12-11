package com.annieplayer.annie_music.kt.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class A11ySemanticsTest {

    @Test
    fun spokenDurationKeepsOnlyNonZeroUnits() {
        assertEquals("3 分 45 秒", spokenDuration(225))
        assertEquals("1 分", spokenDuration(60))
        assertEquals("7 秒", spokenDuration(7))
        assertEquals("1 小时 1 分 1 秒", spokenDuration(3661))
        assertEquals("", spokenDuration(0))
        assertEquals("", spokenDuration(-5))
    }

    @Test
    fun spokenProgressAlwaysSpeaksBothEnds() {
        assertEquals("1 分 23 秒，共 3 分 45 秒", spokenProgress(83, 225))
        assertEquals("0 秒，共 3 分 45 秒", spokenProgress(0, 225))
        assertEquals("3 分 45 秒，共 3 分 45 秒", spokenProgress(225, 225))
        assertEquals("0 秒，共 0 秒", spokenProgress(0, 0))
    }

    @Test
    fun speakDurationsRewritesEveryMmSsInText() {
        assertEquals("4 分 29 秒", speakDurations("4:29"))
        // 整分钟只报「4 分」——`spokenDuration` 有意省略 0 秒，不是 bug
        assertEquals("3 分 5 秒 / 4 分", speakDurations("3:05 / 4:00"))
        assertEquals("没有时间", speakDurations("没有时间"))
    }

    /**
     * 歌曲行的播报顺序是硬契约：**状态 → 序号 → 标题 → 歌手 → 专辑 → 附加信息**。
     *
     * 顺序错了用户听到的就是「第 3 首，正在播放，…」，判断当前在播还是当前选中要多等两秒。
     * 这条测试把顺序钉住，改 `songRowA11yLabel` 时若挪了位置会立刻红。
     */
    @Test
    fun songRowSpeaksStateThenIndexThenTitleArtistAlbumThenExtra() {
        val label = songRowA11yLabel(
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            index = 2,
            extra = "4:29",
            playing = false,
        )
        assertEquals("未在播放，第 3 首，歌曲标题 晴天，歌手 周杰伦，专辑 叶惠美，4 分 29 秒", label)
    }

    @Test
    fun playingRowSpeaksOnlyStateAndTitle() {
        assertEquals(
            "正在播放 青花瓷",
            songRowA11yLabel(
                title = "青花瓷",
                artist = "周杰伦",
                album = "我很忙",
                index = 2,
                extra = "3:59",
                playing = true,
            ),
        )
        assertEquals(
            "正在播放 未知",
            songRowA11yLabel(title = "  ", artist = "周杰伦", playing = true),
        )
    }

    @Test
    fun songRowSelectionStateWinsOverPlaybackState() {
        val label = songRowA11yLabel(
            title = "晴天",
            artist = "周杰伦",
            playing = true,
            selecting = true,
            selected = false,
        )
        assertEquals("当前未选中，歌曲标题 晴天，歌手 周杰伦", label)
    }

    @Test
    fun songRowOmitsMissingParts() {
        assertEquals(
            "未在播放，歌曲标题 未知",
            songRowA11yLabel(title = "   ", artist = ""),
        )
        assertEquals(
            "未在播放，歌曲标题 晴天，歌手 周杰伦，专辑 叶惠美",
            songRowA11yLabel(title = "晴天", artist = "周杰伦", album = "叶惠美"),
        )
    }

    @Test
    fun spokenGainDbSaysDirectionNotSign() {
        assertEquals("提升 3.5 分贝", spokenGainDb(3.5f))
        assertEquals("提升 12 分贝", spokenGainDb(12f))
        assertEquals("衰减 2 分贝", spokenGainDb(-2f))
        assertEquals("衰减 0.5 分贝", spokenGainDb(-0.5f))
        assertEquals("0 分贝", spokenGainDb(0f))
        assertEquals("0 分贝", spokenGainDb(0.04f))
    }

    @Test
    fun spokenFrequencySwitchesUnitAtOneKilohertz() {
        assertEquals("60 赫兹", spokenFrequency(60f))
        assertEquals("120 赫兹", spokenFrequency(120f))
        assertEquals("1 千赫兹", spokenFrequency(1000f))
        assertEquals("1.5 千赫兹", spokenFrequency(1500f))
        assertEquals("16 千赫兹", spokenFrequency(16000f))
        assertEquals("", spokenFrequency(0f))
    }

    @Test
    fun dropdownRowSaysLabelThenCurrentValue() {
        assertEquals("音质，当前 无损", dropdownRowLabel("音质", "无损"))
        assertEquals("输出设备，当前 USB DAC", dropdownRowLabel("输出设备", "USB DAC"))
    }

    @Test
    fun selectableStateAlwaysSaysCurrent() {
        assertEquals("当前已选中", SelectedStateOn)
        assertEquals("当前未选中", SelectedStateOff)
    }

    @Test
    fun selectableLabelPutsNameBeforeState() {        assertEquals("主页 当前已选中", selectableLabel("主页", true))
        assertEquals("本地 当前未选中", selectableLabel("本地", false))
        assertEquals("无损 当前已选中", selectableLabel("无损", true))
    }

    @Test
    fun playPauseNameIsStableSoTogglingDoesNotReAnnounce() {
        assertEquals("播放暂停按钮", PlayPauseLabel)
    }

    @Test
    fun pageEnteredLabelSaysKindThenTitle() {
        assertEquals("已进入专辑页面，叶惠美", pageEnteredLabel("专辑", "叶惠美"))
        assertEquals("已进入歌手页面，周杰伦", pageEnteredLabel("歌手", "周杰伦"))
        assertEquals("已进入歌单页面，通勤", pageEnteredLabel("歌单", "通勤"))
    }

    /** 名字还没到（网络慢）时说「正在打开」，不能说「未知」——那是在把加载中谎报成失败。 */
    @Test
    fun pageEnteredLabelSaysLoadingInsteadOfUnknown() {
        assertEquals("正在打开专辑页面", pageEnteredLabel("专辑", ""))
        assertEquals("正在打开歌手页面", pageEnteredLabel("歌手", "   "))
    }

    @Test
    fun loopModeLabelPutsNameFirstAndDropsTheGlyphDigit() {
        assertEquals("播放模式，顺序播放，点按切换为单曲循环", loopModeA11yLabel("顺序播放", "单曲循环"))
        assertEquals("播放模式，单曲循环，点按切换为随机播放", loopModeA11yLabel("单曲循环", "随机播放"))
        assertEquals("播放模式，随机播放，点按切换为顺序播放", loopModeA11yLabel("随机播放", "顺序播放"))
    }

    @Test
    fun latestReleaseLabelStartsWithTheSectionName() {
        assertEquals(
            "最新发行，叶惠美 - 专辑，2023-07-18，11 首歌曲",
            latestReleaseLabel("叶惠美 - 专辑", "2023-07-18", "11 首歌曲"),
        )
        assertEquals("最新发行，晴天", latestReleaseLabel("晴天", "", ""))
    }

    @Test
    fun rescanButtonKeepsOneNameAndOnlyGainsStateWhileBusy() {
        assertEquals("重新扫描", rescanButtonLabel(false))
        assertEquals("重新扫描 当前重扫中", rescanButtonLabel(true))
        assertEquals("已开始重新扫描", rescanProgressLabel(true))
        assertEquals(null, rescanProgressLabel(false))
    }

    @Test
    fun likeButtonKeepsOneNameAndPutsStateAfterIt() {
        assertEquals("喜欢按钮 当前已加入喜欢", likeButtonLabel(true))
        assertEquals("喜欢按钮 当前未加入喜欢", likeButtonLabel(false))
    }

    @Test
    fun pickerRowAlwaysSaysCurrentPlusItsOwnWord() {
        assertEquals(
            "通勤，12 首，当前已加入",
            pickerRowLabel("通勤", "12 首", selectedLabel = "已加入", unselectedLabel = "未加入"),
        )
        assertEquals(
            "通勤，12 首，当前未加入",
            pickerRowLabel("通勤", "12 首", selectedLabel = null, unselectedLabel = "未加入"),
        )
        assertEquals(
            "我喜欢，30 首 · 再点一下取消收藏，当前已收藏",
            pickerRowLabel(
                "我喜欢",
                "30 首 · 再点一下取消收藏",
                selectedLabel = "已收藏",
                unselectedLabel = "未收藏",
            ),
        )
        assertEquals(
            "通勤，当前未加入",
            pickerRowLabel("通勤", "  ", selectedLabel = null, unselectedLabel = "未加入"),
        )
    }

    @Test
    fun countryPickerAlwaysSpeaksCodeAndOmitsBlankName() {
        assertEquals("地区选择，当前地区：日本 JP", countryPickerLabel("日本", "jp"))
        assertEquals("地区选择，当前地区：US", countryPickerLabel("", "us"))
        assertEquals("地区选择，当前地区：GB", countryPickerLabel("  ", "gb"))
    }

    @Test
    fun switchRowNamePutsLabelFirstAndDropsBlankSubtitle() {
        assertEquals("使用本机服务", switchRowName("使用本机服务", null))
        assertEquals("使用本机服务", switchRowName("使用本机服务", ""))
        assertEquals("使用本机服务", switchRowName("使用本机服务", "   "))
        assertEquals("USB 独占，普通 PCM 直接走 AudioTrack", switchRowName("USB 独占", "普通 PCM 直接走 AudioTrack"))
    }

    @Test
    fun switchRowStateUsesTheSharedOnOffWords() {
        assertEquals("已开启", switchRowState(true))
        assertEquals("已关闭", switchRowState(false))
        assertEquals(SwitchStateOn, switchRowState(true))
        assertEquals(SwitchStateOff, switchRowState(false))
    }
}
