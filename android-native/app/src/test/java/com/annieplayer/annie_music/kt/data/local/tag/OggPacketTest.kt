package com.annieplayer.annie_music.kt.data.local.tag

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ogg 的**跨页**行为（头部页群 + 大 comment）。
 *
 * 页的 lacing 表最多 255 项、单页最多 255×255 = 65025 字节，所以 comment packet
 * 一旦带上 `METADATA_BLOCK_PICTURE`（封面按 base64 存）就必然跨页。这一组盯的就是：
 *
 * - 读：跨页的 packet 必须原样拼回来（以前每一页都把累积缓冲丢掉，只留下最后一段，
 *   结果读出来的是一段残包 → 标签全丢、上层认为「这个文件没有标签」）；
 * - 写：包超过一页时必须拆成多页并带 `continued` 标志（以前只写一页，
 *   `segCount` 一个字节被截断 → 从下一页起整条页链全废）；
 * - 封面：Ogg / Opus 用 `METADATA_BLOCK_PICTURE` 存图，以前 encode 根本不写它。
 *
 * 写完把文件留到 `build/annietag-verify/ogg-*`，可用 PC 上的 ffprobe 反读：
 * ```
 * ffprobe -v error -show_entries stream_tags -of default=noprint_wrappers=1 build\annietag-verify\ogg-cover.ogg
 * ```
 */
class OggPacketTest {

    private fun fixture(name: String): File {
        val stream = javaClass.getResourceAsStream("/fixtures/$name")
        assertNotNull("缺少夹具 $name", stream)
        val dir = Files.createTempDirectory("oggpacket").toFile()
        val out = File(dir, name)
        stream!!.use { input -> out.outputStream().use { input.copyTo(it) } }
        out.deleteOnExit()
        return out
    }

    private fun publish(name: String, file: File) {
        val dir = File("build/annietag-verify").apply { mkdirs() }
        file.copyTo(File(dir, name), overwrite = true)
    }

    private fun jpeg(size: Int): CoverBytes {
        val bytes = ByteArray(size)
        bytes[0] = 0xFF.toByte()
        bytes[1] = 0xD8.toByte()
        bytes[2] = 0xFF.toByte()
        for (i in 3 until size) bytes[i] = ((i * 37) and 0xFF).toByte()
        return CoverBytes(bytes, "image/jpeg")
    }

    // ── 读：手搓一个跨页的 comment packet（不经生产代码的写路径） ──

    @Test
    fun header_packets_reassemble_packet_spanning_pages() {
        val body = ByteArrayOutputStream()
        val vendor = "handmade".toByteArray()
        body.write(vendor.size.toU32le())
        body.write(vendor)
        body.write(1.toU32le())
        val entry = ("LYRICS=" + "长歌词".repeat(20_000)).toByteArray()
        body.write(entry.size.toU32le())
        body.write(entry)
        val comment = byteArrayOf(3) + "vorbis".toByteArray() + body.toByteArray() + byteArrayOf(1)
        assertTrue("这条 comment 必须真的跨页", comment.size > 65_025)

        val ident = byteArrayOf(1) + "vorbis".toByteArray() + ByteArray(23)
        val setup = byteArrayOf(5) + "vorbis".toByteArray() + ByteArray(300)
        val stream = ByteArrayOutputStream()
        var seq = 0
        for (packet in listOf(ident to 0x02, comment to 0x00, setup to 0x00)) {
            val (bytes, next) = handWrittenPages(packet.first, serial = 99, startSeq = seq, headerType = packet.second)
            stream.write(bytes)
            seq = next
        }
        val file = stream.toByteArray()

        val head = OggCodec.headerPackets(file)
        assertNotNull("跨页 comment 的头部页群解析失败", head)
        assertEquals("包头个数", 3, head!!.packets.size)
        assertArrayEquals("第一段（ident）被改了", ident, head.packets[0])
        assertArrayEquals("comment 包没拼回来", comment, head.packets[1])
        assertArrayEquals("第三段（setup）被改了", setup, head.packets[2])
        assertEquals("头部页群结束偏移", file.size, head.end)
        assertEquals(99, head.serial)

        val props = File(Files.createTempDirectory("oggpacket-hand").toFile(), "hand.ogg")
        props.writeBytes(file)
        val bag = AnnieTag.read(props)
        assertNotNull("手搓的跨页 comment 读不出标签", bag)
        assertEquals("长歌词".repeat(20_000), bag!![TagKey.Lyric])
    }

    @Test
    fun opus_header_group_stops_after_two_packets() {
        val ident = "OpusHead".toByteArray() + ByteArray(11)
        val comment = "OpusTags".toByteArray() + byteArrayOf(0, 0, 0, 0, 1, 0, 0, 0) + "a=b".toByteArray()
        val audio = ByteArray(40) { 7 }
        val stream = ByteArrayOutputStream()
        var seq = 0
        for (packet in listOf(ident to 0x02, comment to 0x00, audio to 0x00)) {
            val (bytes, next) = handWrittenPages(packet.first, serial = 3, startSeq = seq, headerType = packet.second)
            stream.write(bytes)
            seq = next
        }
        val head = OggCodec.headerPackets(stream.toByteArray())
        assertNotNull(head)
        assertEquals("Opus 只有 2 个包头，不能把音频页当成 setup", 2, head!!.packets.size)
        assertArrayEquals(comment, head.packets[1])
    }

    // ── 写：带封面的 comment 必然跨页 ──

    @Test
    fun ogg_write_keeps_existing_tags_and_carries_cover() {
        val file = fixture("fix.ogg")
        val before = file.readBytes()
        val cover = jpeg(300 * 1024)

        val result = AnnieTag.write(file, TagBag(cover = cover))
        assertTrue("写封面失败: ${result.message}", result.ok)

        val bag = AnnieTag.read(file)
        assertNotNull("写完读不出标签", bag)
        assertArrayEquals("封面字节被改了", cover.bytes, bag!!.cover!!.bytes)
        assertEquals("image/jpeg", bag.cover!!.mime)
        assertEquals("原有标题被吃掉了", "Fixture Title", bag[TagKey.Title])
        assertEquals("原有艺术家被吃掉了", "Fixture Artist", bag[TagKey.Artist])
        assertEquals("原有专辑被吃掉了", "Fixture Album", bag[TagKey.Album])
        assertEquals("原有音轨被吃掉了", "3/12", bag[TagKey.Track])

        assertAudioPagesUntouched(before, file.readBytes(), "带封面写入后的 ogg")
        publish("ogg-cover.ogg", file)
    }

    @Test
    fun opus_write_carries_cover_and_long_lyric() {
        val file = fixture("fix.opus")
        val before = file.readBytes()
        val cover = jpeg(120 * 1024)
        val lyric = "行".repeat(40_000)

        val result = AnnieTag.write(file, TagBag.of(TagKey.Lyric to lyric))
        assertTrue("第一遍写歌词失败: ${result.message}", result.ok)
        val second = AnnieTag.write(file, TagBag(cover = cover))
        assertTrue("第二遍写封面失败: ${second.message}", second.ok)

        val bag = AnnieTag.read(file)
        assertNotNull(bag)
        assertEquals("长歌词没拼回来", lyric, bag!![TagKey.Lyric])
        assertArrayEquals("封面字节被改了", cover.bytes, bag.cover!!.bytes)
        assertEquals("原有标题被吃掉了", "Fixture Title", bag[TagKey.Title])

        assertAudioPagesUntouched(before, file.readBytes(), "带封面 + 长歌词的 opus")
        publish("ogg-cover.opus", file)
    }

    @Test
    fun removing_cover_drops_the_picture_entry() {
        val file = fixture("fix.ogg")
        assertTrue(AnnieTag.write(file, TagBag(cover = jpeg(80 * 1024))).ok)
        assertNotNull("前置条件：封面应已写入", AnnieTag.read(file)?.cover)

        assertTrue(AnnieTag.write(file, TagBag(removeCover = true)).ok)
        val after = AnnieTag.read(file)
        assertNull("删封面后还读得到图", after?.cover)
        assertEquals("删封面不该动文本字段", "Fixture Title", after!![TagKey.Title])
    }

    private fun assertAudioPagesUntouched(before: ByteArray, after: ByteArray, label: String) {
        val beforeHead = OggCodec.headerPackets(before)
            ?: throw AssertionError("$label: 源头部页群解析失败")
        val afterHead = OggCodec.headerPackets(after)
            ?: throw AssertionError("$label: 产出头部页群解析失败")
        assertTrue("$label: comment 没跨页，这条用例就没意义了", afterHead.packets[1].size > 65_025)

        val beforePages = audioPagePayloads(before, beforeHead.end)
        val afterPages = audioPagePayloads(after, afterHead.end)
        assertEquals("$label: 音频页数量变了", beforePages.size, afterPages.size)
        for (i in beforePages.indices) {
            assertArrayEquals("$label: 第 $i 页负载被改了", beforePages[i], afterPages[i])
        }
        val seqs = pageSequence(after)
        for (i in seqs.indices) assertEquals("$label: 第 $i 页 seq 不连续", i, seqs[i])
    }

    private fun audioPagePayloads(buf: ByteArray, from: Int): List<ByteArray> {
        val pages = ArrayList<ByteArray>()
        var off = from
        while (off + OggCodec.HEADER_SIZE <= buf.size) {
            val page = OggCodec.readPage(buf, off) ?: break
            pages.add(buf.copyOfRange(page.payloadOffset, page.payloadOffset + page.segments.sum()))
            off += page.totalSize
        }
        return pages
    }

    private fun pageSequence(buf: ByteArray): List<Int> {
        val seqs = ArrayList<Int>()
        var off = 0
        while (off + OggCodec.HEADER_SIZE <= buf.size) {
            val page = OggCodec.readPage(buf, off) ?: break
            seqs.add(page.seq)
            off += page.totalSize
        }
        return seqs
    }

    // ── 测试自己的页写入器（按规范独立写一遍，不复用生产代码） ──

    private fun handWrittenPages(
        packet: ByteArray,
        serial: Int,
        startSeq: Int,
        headerType: Int,
    ): Pair<ByteArray, Int> {
        val chunkMax = 255 * 255
        val out = ByteArrayOutputStream()
        var seq = startSeq
        var off = 0
        var first = true
        while (true) {
            val end = minOf(packet.size, off + chunkMax)
            val chunk = packet.copyOfRange(off, end)
            val continues = end < packet.size
            val lacing = ArrayList<Int>()
            var left = chunk.size
            while (left >= 255) {
                lacing.add(255)
                left -= 255
            }
            if (left > 0 || !continues) lacing.add(left)
            val type = (if (first) headerType else 0) or (if (first) 0 else 0x01)
            out.write(rawPage(type, serial, seq, lacing, chunk))
            seq++
            first = false
            off = end
            if (!continues) break
        }
        return out.toByteArray() to seq
    }

    private fun rawPage(
        headerType: Int,
        serial: Int,
        seq: Int,
        lacing: List<Int>,
        payload: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("OggS".toByteArray(Charsets.ISO_8859_1))
        out.write(0)
        out.write(headerType)
        out.write(ByteArray(8))
        out.write(serial.toU32le())
        out.write(seq.toU32le())
        out.write(ByteArray(4))
        out.write(lacing.size)
        for (v in lacing) out.write(v)
        out.write(payload)
        return out.toByteArray()
    }
}
