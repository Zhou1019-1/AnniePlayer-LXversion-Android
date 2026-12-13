package com.annieplayer.annie_music.kt.widgets

import com.annieplayer.annie_music.kt.data.model.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadRowLabelTest {

    @Test
    fun everyStatusHasItsOwnSpokenWord() {
        assertEquals("等待中", downloadStatusSpoken(DownloadStatus.pending))
        assertEquals("下载中", downloadStatusSpoken(DownloadStatus.downloading))
        assertEquals("已下载", downloadStatusSpoken(DownloadStatus.completed))
        assertEquals("已暂停", downloadStatusSpoken(DownloadStatus.paused))
        assertEquals("下载失败", downloadStatusSpoken(DownloadStatus.error))
        assertEquals("已取消", downloadStatusSpoken(DownloadStatus.cancelled))
    }

    @Test
    fun rowSpeaksStatusThenTitleThenArtistQualityAndProgress() {
        assertEquals(
            "下载中，歌曲标题 晴天，歌手 周杰伦，无损，已下载 45%",
            downloadRowLabel(
                title = "晴天",
                artist = "周杰伦",
                quality = "无损",
                status = DownloadStatus.downloading,
                progressPercent = 45,
            ),
        )
    }

    @Test
    fun finishedRowDropsTheProgressTail() {
        assertEquals(
            "已下载，歌曲标题 晴天，歌手 周杰伦，无损",
            downloadRowLabel(
                title = "晴天",
                artist = "周杰伦",
                quality = "无损",
                status = DownloadStatus.completed,
                progressPercent = 100,
            ),
        )
    }

    @Test
    fun pausedRowStillSpeaksHowFarItGot() {
        assertEquals(
            "已暂停，歌曲标题 晴天，歌手 周杰伦，无损，已下载 30%",
            downloadRowLabel(
                title = "晴天",
                artist = "周杰伦",
                quality = "无损",
                status = DownloadStatus.paused,
                progressPercent = 30,
            ),
        )
    }

    @Test
    fun missingPartsAreOmittedInsteadOfLeftBlank() {
        assertEquals(
            "下载失败，歌曲标题 未知",
            downloadRowLabel(
                title = "  ",
                artist = "",
                quality = "",
                status = DownloadStatus.error,
                progressPercent = 0,
            ),
        )
    }

    @Test
    fun progressIsClampedToTheLegalRange() {
        assertEquals(
            "下载中，歌曲标题 晴天，已下载 100%",
            downloadRowLabel("晴天", "", "", DownloadStatus.downloading, 140),
        )
        assertEquals(
            "下载中，歌曲标题 晴天，已下载 0%",
            downloadRowLabel("晴天", "", "", DownloadStatus.downloading, -20),
        )
    }
}
