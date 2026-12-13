package com.annieplayer.annie_music.kt.data.local.tag

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 各格式写入路径上的**具体错误**回归（每条都对应一次真实踩坑）。
 *
 * 与 `AnnieTagTest`（往返 + 音频不动）不同，这里盯的是「写入会不会破坏文件里别的东西」：
 * 同样的错在往返测试里看不出来，因为往返测试只读它自己写的那几个字段。
 */
class TagWriteAuditTest {

    private fun fixture(name: String): File {
        val stream = javaClass.getResourceAsStream("/fixtures/$name")
        assertNotNull("缺少夹具 $name", stream)
        val dir = Files.createTempDirectory("tagaudit").toFile()
        val out = File(dir, name)
        stream!!.use { input -> out.outputStream().use { input.copyTo(it) } }
        out.deleteOnExit()
        return out
    }

    // ── mp3：ID3v1 不许盖掉 ID3v2 ──

    /**
     * 一条 128 字节的 ID3v1 尾巴（字段定长、ISO-8859-1、30 字节截断）。
     *
     * 这是「同一首歌里 v1 与 v2 内容不一致」的现场：老 mp3 几乎都长这样，
     * 而 v1 的字段只有 30 字节，写回去等于把正确的值换成截断值。
     */
    private fun id3v1(title: String, artist: String): ByteArray {
        val out = ByteArray(128)
        "TAG".toByteArray(Charsets.ISO_8859_1).copyInto(out, 0)
        title.toByteArray(Charsets.ISO_8859_1).copyOf(30).copyInto(out, 3)
        artist.toByteArray(Charsets.ISO_8859_1).copyOf(30).copyInto(out, 33)
        "v1 album".toByteArray(Charsets.ISO_8859_1).copyOf(30).copyInto(out, 63)
        return out
    }

    @Test
    fun id3v1_never_overrides_id3v2() {
        val file = fixture("fix.mp3")
        file.appendBytes(id3v1("v1 title", "v1 artist"))

        val bag = AnnieTag.read(file)
        assertNotNull("带 ID3v1 尾巴的 mp3 读不出来", bag)
        assertEquals("ID3v1 盖掉了 ID3v2 的标题", "Fixture Title", bag!![TagKey.Title])
        assertEquals("ID3v1 盖掉了 ID3v2 的艺术家", "Fixture Artist", bag[TagKey.Artist])
        assertEquals("ID3v1 盖掉了 ID3v2 的专辑", "Fixture Album", bag[TagKey.Album])
    }

    @Test
    fun writing_one_field_does_not_push_id3v1_values_into_v2() {
        val file = fixture("fix.mp3")
        file.appendBytes(id3v1("v1 title", "v1 artist"))

        assertTrue(AnnieTag.write(file, TagBag.of(TagKey.Genre to "Rock")).ok)

        val after = AnnieTag.read(file)
        assertNotNull(after)
        assertEquals("写流派把标题换成了 ID3v1 的值", "Fixture Title", after!![TagKey.Title])
        assertEquals("写流派把艺术家换成了 ID3v1 的值", "Fixture Artist", after[TagKey.Artist])
        assertEquals("新写入的字段没生效", "Rock", after[TagKey.Genre])
    }

    // ── mp3：全量重写必须把音频一起搬过去 ──

    /** 去掉文件头的 ID3v2（和文件尾的 ID3v1）之后的那一段。 */
    private fun audioRegion(bytes: ByteArray): ByteArray {
        val total = if (bytes.size >= 10 && bytes.ascii(0, 3) == "ID3") {
            10 + unsynchsafe(bytes.u32be(6))
        } else {
            0
        }
        var end = bytes.size
        if (end - 128 > total && bytes.ascii(end - 128, 3) == "TAG") end -= 128
        return bytes.copyOfRange(total, end)
    }

    @Test
    fun mp3_full_rewrite_keeps_the_audio() {
        val file = fixture("fix.mp3")
        val before = file.readBytes()
        val cover = CoverBytes(ByteArray(120_000) { (it % 251).toByte() }, "image/jpeg")

        val result = AnnieTag.write(file, TagBag(cover = cover))
        assertTrue("写失败: ${result.message}", result.ok)
        assertFalse("这条用例必须走全量重写（原地写测不到丢音频那个 bug）", result.inPlace)

        val after = file.readBytes()
        assertArrayEquals("全量重写把音频弄丢了", audioRegion(before), audioRegion(after))
        assertArrayEquals("封面没写进去", cover.bytes, AnnieTag.read(file)!!.cover!!.bytes)
    }

    // ── mp4：udta 里除 meta 之外的子盒必须留下 ──

    // ── APEv2：封面是二进制项，以前根本没写 ──

    @Test
    fun apev2_formats_carry_a_cover() {
        val cover = CoverBytes(ByteArray(20_000) { (it % 251).toByte() }, "image/jpeg")
        for (name in listOf("fix.wv", "fix.tta")) {
            val file = fixture(name)
            val result = AnnieTag.write(file, TagBag(cover = cover))
            assertTrue("$name 写封面失败: ${result.message}", result.ok)

            val bag = AnnieTag.read(file)
            assertNotNull("$name 写后读不出标签", bag)
            assertArrayEquals("$name 封面字节", cover.bytes, bag!!.cover!!.bytes)
            assertEquals("$name 原有标题被吃掉了", "Fixture Title", bag[TagKey.Title])
        }
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write((payload.size + 8).toU32be())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(payload)
        return out.toByteArray()
    }

    private fun count(haystack: ByteArray, needle: String): Int {
        val target = needle.toByteArray(Charsets.ISO_8859_1)
        var found = 0
        outer@ for (i in 0..haystack.size - target.size) {
            for (j in target.indices) if (haystack[i + j] != target[j]) continue@outer
            found++
        }
        return found
    }

    @Test
    fun mp4_keeps_udta_children_other_than_meta() {
        val chapter = box("chpl", ByteArray(12))
        val moov = box("moov", box("udta", chapter + box("meta", ByteArray(8))) + box("mvhd", ByteArray(16)))

        val built = Mp4Codec.buildMoov(moov, TagBag.of(TagKey.Title to "新标题"))
        assertNotNull("重建 moov 失败", built)
        assertEquals("udta 里的章节盒（chpl）被丢掉了", 1, count(built!!, "chpl"))
        assertEquals("标题没写进 ilst", 1, count(built, "©nam"))
        assertEquals("udta 被写了两份", 1, count(built, "udta"))
    }

    @Test
    fun mp4_replaces_the_old_ilst_instead_of_duplicating_it() {
        val oldIlst = box("ilst", box("©alb", box("data", ByteArray(4) + "旧专辑".toByteArray(Charsets.UTF_8))))
        val moov = box("moov", box("udta", box("meta", ByteArray(4) + oldIlst)) + box("mvhd", ByteArray(16)))

        val built = Mp4Codec.buildMoov(moov, TagBag.of(TagKey.Title to "新标题"))
        assertNotNull(built)
        assertEquals("旧 ilst 没被替换（会出现两个同名项）", 0, count(built!!, "©alb"))
        assertEquals(1, count(built, "©nam"))
        assertEquals("mvhd 丢了", 1, count(built, "mvhd"))
    }
}
