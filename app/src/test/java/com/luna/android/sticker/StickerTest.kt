package com.luna.android.sticker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class StickerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun packDataRoundTripsAndOnlyServesListedFiles() {
        val data = StickerPackData(
            7,
            listOf(
                StickerEntry("s_1.webp", "😀", "s_1.opus", isAnimated = true),
                StickerEntry("s_2.webp", "🔥", null, isAnimated = false),
            ),
        )
        assertEquals(data, StickerPackData.decode(data.encode()))
        // Backward compatibility with legacy 3-column pack.txt lines.
        val legacy = StickerPackData.decode("v=3\ns_old.webp\t👍\t\n")
        assertEquals(listOf(StickerEntry("s_old.webp", "👍", null, isAnimated = false)), legacy.stickers)
        assertTrue(data.servesFile("s_1.opus"))
        assertTrue(data.servesFile(StickerPackStore.TRAY_FILE))
        assertFalse(data.servesFile("../pack.txt"))
        assertFalse(data.servesFile("pack.txt"))
        assertEquals(StickerPackData.EMPTY, StickerPackData.decode("garbage"))
    }

    @Test
    fun storeAddsBumpsVersionAndClears() {
        val store = StickerPackStore(tmp.newFolder("pack"))
        val sound = tmp.newFile("in.opus").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val first = store.add(byteArrayOf(9), byteArrayOf(8), "😀", sound)
        val second = store.add(byteArrayOf(7), byteArrayOf(6), "😂", null)
        assertEquals(2, second.stickers.size)
        assertTrue(second.version > first.version)
        val entry = first.stickers.single()
        assertArrayEquals(byteArrayOf(1, 2, 3), store.file(requireNotNull(entry.sound)).readBytes())
        // Tray follows the first sticker only.
        assertArrayEquals(byteArrayOf(8), store.file(StickerPackStore.TRAY_FILE).readBytes())
        assertEquals(second, store.read())

        val cleared = store.clear()
        assertTrue(cleared.stickers.isEmpty())
        assertTrue(cleared.version > second.version)
        assertFalse(store.file(entry.image).exists())
    }

    @Test
    fun storeRemovesSingleStickerAndDeletesFiles() {
        val store = StickerPackStore(tmp.newFolder("pack_remove"))
        val sound = tmp.newFile("s.opus").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val first = store.add(byteArrayOf(1), byteArrayOf(10), "😀", sound)
        // Ensure distinct timestamp filename for the second sticker.
        Thread.sleep(2)
        val second = store.add(byteArrayOf(2), byteArrayOf(20), "🔥", null)
        val firstEntry = first.stickers.single()
        val secondEntry = second.stickers.last()

        val afterRemoveFirst = store.remove(firstEntry.image, replacementTray = byteArrayOf(20))
        assertEquals(1, afterRemoveFirst.stickers.size)
        assertEquals(secondEntry, afterRemoveFirst.stickers.single())
        assertTrue(afterRemoveFirst.version > second.version)
        assertFalse(store.file(firstEntry.image).exists())
        assertFalse(store.file(requireNotNull(firstEntry.sound)).exists())
        assertFalse(afterRemoveFirst.servesFile(firstEntry.image))
        assertArrayEquals(byteArrayOf(20), store.file(StickerPackStore.TRAY_FILE).readBytes())

        val afterRemoveLast = store.remove(secondEntry.image)
        assertTrue(afterRemoveLast.stickers.isEmpty())
        assertFalse(store.file(StickerPackStore.TRAY_FILE).exists())
    }

    @Test
    fun oggCrcMatchesReference() {
        // CRC-32 with polynomial 0x04C11DB7, init 0, no reflection, no final xor.
        assertEquals(0x89A1897F.toInt(), OggOpusWriter.oggCrc("123456789".toByteArray()))
    }

    @Test
    fun opusTocGivesSamplesPerPacket() {
        assertEquals(960, OggOpusWriter.opusPacketSamples(byteArrayOf((31 shl 3).toByte()))) // CELT 20 ms
        assertEquals(1920, OggOpusWriter.opusPacketSamples(byteArrayOf(((31 shl 3) or 1).toByte(), 0))) // 2 frames
        assertEquals(2880, OggOpusWriter.opusPacketSamples(byteArrayOf((3 shl 3).toByte()))) // SILK 60 ms
        assertEquals(2880, OggOpusWriter.opusPacketSamples(byteArrayOf(((31 shl 3) or 3).toByte(), 3))) // 3 x 20 ms
    }

    @Test
    fun writerProducesValidPagesWithGaplessGranulesAndEos() {
        val out = ByteArrayOutputStream()
        val writer = OggOpusWriter(out, preSkip = 312)
        repeat(3) { writer.writePacket(ByteArray(300) { (31 shl 3).toByte() }) }
        writer.finish()
        val bytes = out.toByteArray()

        val pages = mutableListOf<ByteArray>()
        var at = 0
        while (at < bytes.size) {
            assertEquals("OggS", String(bytes, at, 4, Charsets.US_ASCII))
            val segments = bytes[at + 26].toInt() and 0xFF
            val body = (0 until segments).sumOf { bytes[at + 27 + it].toInt() and 0xFF }
            pages += bytes.copyOfRange(at, at + 27 + segments + body)
            at += 27 + segments + body
        }
        assertEquals(5, pages.size) // head, tags, 3 audio
        assertEquals("OpusHead", String(pages[0], 28, 8, Charsets.US_ASCII))
        assertEquals(0x02, pages[0][5].toInt())
        assertEquals(0x04, pages.last()[5].toInt())
        assertEquals(listOf(960L, 1920L, 2880L), pages.drop(2).map { granule(it) })
        pages.forEach { page ->
            val stored = readLe(page, 22, 4).toInt()
            val zeroed = page.copyOf().also { for (i in 22..25) it[i] = 0 }
            assertEquals(stored, OggOpusWriter.oggCrc(zeroed))
        }
    }

    @Test
    fun soundHelpers() {
        assertEquals(480, StickerSound.resample(ShortArray(441), 44_100, 48_000).size)
        val pcm = shortArrayOf(1000, -2000)
        StickerSound.normalize(pcm)
        assertEquals(listOf(4000.toShort(), (-8000).toShort()), pcm.toList()) // capped at 4x
        val csd = "AOPUSHDR".toByteArray() + ByteArray(8) + "OpusHead".toByteArray() + byteArrayOf(1, 1, 0x38, 0x01) + ByteArray(7)
        assertEquals(312, StickerSound.findPreSkip(csd))
    }

    @Test
    fun animatedWebpWriterProducesValidRiffWithVp8xAnimAndAnmf() {
        val opaqueFrame = syntheticSingleWebp(vp8Payload = byteArrayOf(1, 2, 3, 4, 5), alphaPayload = null)
        val alphaFrame = syntheticSingleWebp(vp8Payload = byteArrayOf(9, 8, 7), alphaPayload = byteArrayOf(0x00, 0x42, 0x11))

        val animated = AnimatedWebpWriter.mux(
            width = 512,
            height = 512,
            frames = listOf(
                AnimatedWebpWriter.Frame(opaqueFrame, durationMs = 100),
                AnimatedWebpWriter.Frame(alphaFrame, durationMs = 125),
            ),
        )

        assertEquals("RIFF", String(animated, 0, 4, Charsets.US_ASCII))
        assertEquals("WEBP", String(animated, 8, 4, Charsets.US_ASCII))
        assertEquals(animated.size - 8, readLe(animated, 4, 4).toInt())

        // Chunk 1: VP8X (animation 0x02 | alpha 0x10 = 0x12, canvas 511x511)
        assertEquals("VP8X", String(animated, 12, 4, Charsets.US_ASCII))
        assertEquals(10, readLe(animated, 16, 4).toInt())
        assertEquals(0x12, animated[20].toInt() and 0xFF)
        assertEquals(511, readLe(animated, 24, 3).toInt())
        assertEquals(511, readLe(animated, 27, 3).toInt())

        // Chunk 2: ANIM (6 bytes: bg=0, loop=0)
        assertEquals("ANIM", String(animated, 30, 4, Charsets.US_ASCII))
        assertEquals(6, readLe(animated, 34, 4).toInt())
        assertEquals(0, readLe(animated, 42, 2).toInt())

        // Chunk 3 & 4: two ANMF chunks with exact durations and no-dispose + no-blend flags (0x02)
        var pos = 44
        val durations = mutableListOf<Int>()
        while (pos + 8 <= animated.size) {
            val tag = String(animated, pos, 4, Charsets.US_ASCII)
            val size = readLe(animated, pos + 4, 4).toInt()
            assertEquals("ANMF", tag)
            assertEquals(511, readLe(animated, pos + 14, 3).toInt())
            assertEquals(511, readLe(animated, pos + 17, 3).toInt())
            durations += readLe(animated, pos + 20, 3).toInt()
            assertEquals(0x02, animated[pos + 23].toInt() and 0xFF)
            pos += 8 + size + (size and 1)
        }
        assertEquals(listOf(100, 125), durations)
        assertEquals(animated.size, pos)
    }

    @Test
    fun wrapStaticFrameProducesValidTwoFrameAnimatedWebpAndIsIdempotent() {
        val staticWebp = syntheticSingleWebp(vp8Payload = byteArrayOf(11, 22, 33, 44), alphaPayload = null)
        assertFalse(AnimatedWebpWriter.isAnimatedWebp(staticWebp))

        val wrapped = AnimatedWebpWriter.wrapStaticFrame(staticWebp, width = 512, height = 512, frameDurationMs = 500)
        assertTrue(AnimatedWebpWriter.isAnimatedWebp(wrapped))
        assertEquals("RIFF", String(wrapped, 0, 4, Charsets.US_ASCII))
        assertEquals("VP8X", String(wrapped, 12, 4, Charsets.US_ASCII))
        // Wrapping an already animated WebP returns it unchanged.
        assertArrayEquals(wrapped, AnimatedWebpWriter.wrapStaticFrame(wrapped))
    }

    @Test
    fun migrateLegacyDirsMergesStaticAndAnimatedIntoUnifiedPack() {
        val legacyStaticDir = tmp.newFolder("legacy_static")
        val legacyAnimDir = tmp.newFolder("legacy_anim")
        val unifiedDir = tmp.newFolder("unified_pack")

        val staticWebp = syntheticSingleWebp(vp8Payload = byteArrayOf(1, 2, 3, 4), alphaPayload = null)
        val animWebp = AnimatedWebpWriter.wrapStaticFrame(staticWebp, frameDurationMs = 100)

        StickerPackStore(legacyStaticDir).add(staticWebp, byteArrayOf(10, 11), "😀", null, isAnimated = false)
        StickerPackStore(legacyAnimDir).add(animWebp, byteArrayOf(20, 21), "🔥", null, isAnimated = true)

        val unified = StickerPackStore(unifiedDir)
        val merged = unified.migrateLegacyDirs(listOf(legacyAnimDir to true, legacyStaticDir to false))
        assertEquals(2, merged.stickers.size)
        assertTrue(merged.stickers[0].isAnimated)
        assertFalse(merged.stickers[1].isAnimated)
        // Both stored WebPs must be valid animated WebPs so WhatsApp accepts them in one pack.
        merged.stickers.forEach { entry ->
            assertTrue(AnimatedWebpWriter.isAnimatedWebp(unified.file(entry.image).readBytes()))
        }
        assertFalse(legacyStaticDir.exists())
        assertFalse(legacyAnimDir.exists())
    }

    @Test
    fun animatedDurationAndFpsCapsEnforceSmoothLimits() {
        assertEquals(StickerAnimated.MIN_DURATION_MS, StickerAnimated.clampDurationMs(100L))
        assertEquals(9_900L, StickerAnimated.MAX_DURATION_MS)
        assertEquals(StickerAnimated.MAX_DURATION_MS, StickerAnimated.clampDurationMs(30_000L))
        assertEquals(20, StickerAnimated.targetFpsFor(3_000L))
        assertEquals(15, StickerAnimated.targetFpsFor(6_000L))
        assertEquals(15, StickerAnimated.targetFpsFor(9_900L))
        assertEquals(9_900L, StickerSound.MAX_MS)
    }

    @Test
    fun frameStepsAreWholeSourceIntervalsAndStayUnderFrameCap() {
        // 30 fps source at max length: 15 fps first, then 10, 7.5 and 6 fps, never straight to 5.
        assertEquals(listOf(66_666L, 99_999L, 133_332L, 166_665L), StickerAnimated.frameStepsUs(9_900L, 30f))
        // 24 fps source: 15 and 10 fps both map to every 2nd frame (12 fps), so they share one tier.
        assertEquals(listOf(83_334L, 125_001L, 166_668L), StickerAnimated.frameStepsUs(9_900L, 24f))
        // 30 fps source, short clip: 20 fps is not a whole stride, so 15 fps.
        assertEquals(listOf(66_666L, 99_999L), StickerAnimated.frameStepsUs(3_000L, 30f))
        // Unknown source rate: plain targets.
        assertEquals(listOf(66_666L, 100_000L, 142_857L, 166_666L), StickerAnimated.frameStepsUs(9_900L, null))
        for (fps in listOf(null, 23.976f, 25f, 30f, 60f, 120f)) {
            StickerAnimated.frameStepsUs(9_900L, fps).forEach { assertTrue(9_900_000L / it <= 150) }
        }
    }

    @Test
    fun frameDurationsKeepRealTimeSpeedWithoutDrift() {
        // 15 fps picked from a 30 fps source: 66.667 ms steps.
        val pts = List(148) { it * 66_667L }
        val d = StickerAnimated.frameDurationsMs(pts)
        // Truncation would give 66 ms each (1% fast); cumulative rounding keeps real time.
        assertEquals(((147 * 66_667L + 500) / 1_000L).toInt(), d.take(147).sum())
        assertTrue(d.all { it == 66 || it == 67 })
        // Last frame gets the typical step instead of a long tail before the loop restarts.
        assertTrue(d.last() == 66 || d.last() == 67)
    }

    @Test
    fun dirtyRectFindsChangedAreaAlignedToEvenOffsets() {
        val size = 16
        val shown = IntArray(size * size) { 0xFF102030.toInt() }
        assertEquals(null, StickerAnimated.dirtyRect(shown, shown.copyOf(), size, threshold = 8))

        val small = shown.copyOf().also { it[7 * size + 5] = 0xFF162030.toInt() } // red +6: below threshold
        assertEquals(null, StickerAnimated.dirtyRect(shown, small, size, threshold = 8))

        val changed = shown.copyOf().also { it[7 * size + 5] = 0xFF242030.toInt() } // red +20
        assertArrayEquals(intArrayOf(4, 6, 2, 2), StickerAnimated.dirtyRect(shown, changed, size, threshold = 8))

        val corner = shown.copyOf().also { it[15 * size + 15] = 0x00000000 }
        assertArrayEquals(intArrayOf(10, 10, 6, 6), StickerAnimated.dirtyRect(shown, corner, size, threshold = 8, pad = 4))
    }

    @Test
    fun animatedWebpWriterPlacesSubFrames() {
        val frame = syntheticSingleWebp(vp8Payload = byteArrayOf(1, 2, 3, 4), alphaPayload = null)
        val animated = AnimatedWebpWriter.mux(
            width = 512,
            height = 512,
            frames = listOf(
                AnimatedWebpWriter.Frame(frame, durationMs = 66),
                AnimatedWebpWriter.Frame(frame, durationMs = 133, x = 10, y = 4, width = 20, height = 30),
            ),
        )
        val first = 44
        assertEquals(0, readLe(animated, first + 8, 3).toInt())
        val firstSize = readLe(animated, first + 4, 4).toInt()
        val pos = first + 8 + firstSize + (firstSize and 1)
        assertEquals("ANMF", String(animated, pos, 4, Charsets.US_ASCII))
        assertEquals(5, readLe(animated, pos + 8, 3).toInt()) // x / 2
        assertEquals(2, readLe(animated, pos + 11, 3).toInt()) // y / 2
        assertEquals(19, readLe(animated, pos + 14, 3).toInt())
        assertEquals(29, readLe(animated, pos + 17, 3).toInt())
        assertEquals(133, readLe(animated, pos + 20, 3).toInt())

        val odd = runCatching {
            AnimatedWebpWriter.mux(
                512,
                512,
                listOf(AnimatedWebpWriter.Frame(frame, 66), AnimatedWebpWriter.Frame(frame, 66, x = 3, width = 8, height = 8)),
            )
        }
        assertTrue(odd.isFailure)
    }

    @Test
    fun storeSupportsInPlaceEditReplaceReorderAndExportTracking() {
        val store = StickerPackStore(tmp.newFolder("pack_edit"))
        val sound1 = tmp.newFile("s1.opus").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val sound2 = tmp.newFile("s2.opus").apply { writeBytes(byteArrayOf(4, 5, 6, 7)) }

        val first = store.add(byteArrayOf(10), byteArrayOf(100), "😀", sound1, isAnimated = true)
        val second = store.add(byteArrayOf(20), byteArrayOf(101), "🔥", null, isAnimated = false)
        val firstEntry = first.stickers.single()
        val secondEntry = second.stickers.last()

        // Mark exported without bumping version.
        val exported = store.markExported(second.version)
        assertEquals(second.version, exported.exportedVersion)
        assertEquals(second.version, exported.version)

        // Update emoji in place -> bumps version above exportedVersion.
        val emojiUpdated = store.updateEmoji(secondEntry.image, "😭")
        assertTrue(emojiUpdated.version > emojiUpdated.exportedVersion)
        assertEquals("😭", emojiUpdated.stickers[1].emoji)

        // Update sound in place -> adds sound then removes it.
        val soundAdded = store.updateSound(secondEntry.image, sound2)
        val addedSoundName = requireNotNull(soundAdded.stickers[1].sound)
        assertArrayEquals(byteArrayOf(4, 5, 6, 7), store.file(addedSoundName).readBytes())
        val soundRemoved = store.updateSound(secondEntry.image, null)
        assertEquals(null, soundRemoved.stickers[1].sound)
        assertFalse(store.file(addedSoundName).exists())

        // Replace sticker in place at index 0 -> updates tray & deletes old image/sound.
        val replaced = store.replace(
            imageName = firstEntry.image,
            webp = byteArrayOf(99, 98),
            tray = byteArrayOf(120),
            emoji = "😍",
            sound = null,
            isAnimated = false,
        )
        assertEquals(2, replaced.stickers.size)
        assertEquals("😍", replaced.stickers[0].emoji)
        assertFalse(replaced.stickers[0].isAnimated)
        assertFalse(store.file(firstEntry.image).exists())
        assertFalse(store.file(requireNotNull(firstEntry.sound)).exists())
        assertArrayEquals(byteArrayOf(120), store.file(StickerPackStore.TRAY_FILE).readBytes())

        // Move slot #2 to front -> becomes #1 and updates tray.
        val reordered = store.moveToFront(secondEntry.image, byteArrayOf(125))
        assertEquals(secondEntry.image, reordered.stickers[0].image)
        assertArrayEquals(byteArrayOf(125), store.file(StickerPackStore.TRAY_FILE).readBytes())
        assertEquals(reordered, StickerPackData.decode(reordered.encode()))
    }

    @Test
    fun storeSupportsRenameAndMultiPackCreationAndDeletion() {
        val root = tmp.newFolder("stickers_root")
        assertEquals(listOf(StickerPackStore.IDENTIFIER), StickerPackStore.listPackIdsInRoot(root))

        val pack1 = StickerPackStore(java.io.File(root, StickerPackStore.IDENTIFIER))
        val renamed = pack1.rename("Meme Harian\t\n")
        assertEquals("Meme Harian", renamed.name)
        assertTrue(renamed.version > 1)
        assertEquals(renamed, StickerPackData.decode(renamed.encode()))

        val (id2, pack2) = StickerPackStore.createNewPackInRoot(root)
        assertEquals("${StickerPackStore.IDENTIFIER}_2", id2)
        assertEquals("Luna 2", pack2.read().name)
        assertEquals(listOf(StickerPackStore.IDENTIFIER, id2), StickerPackStore.listPackIdsInRoot(root))

        val (id3, pack3) = StickerPackStore.createNewPackInRoot(root, customName = "Kerja")
        assertEquals("${StickerPackStore.IDENTIFIER}_3", id3)
        assertEquals("Kerja", pack3.read().name)

        // Default pack cannot be deleted, secondary pack can.
        assertEquals(3, StickerPackStore.deletePackInRoot(root, StickerPackStore.IDENTIFIER).size)
        val afterDelete = StickerPackStore.deletePackInRoot(root, id2)
        assertEquals(listOf(StickerPackStore.IDENTIFIER, id3), afterDelete)
        assertFalse(java.io.File(root, id2).exists())
    }

    @Test
    fun stickerTransformComputesDestRectClampsAndPreservesZoomPivot() {
        // Landscape 1600x800 on 512x512 canvas
        val fitRect = StickerTransform.IDENTITY.destRect(1600, 800, 512f, cropSquare = false)
        assertEquals(0f, fitRect.left, 0.01f)
        assertEquals(512f, fitRect.right, 0.01f)
        assertEquals(128f, fitRect.top, 0.01f)
        assertEquals(384f, fitRect.bottom, 0.01f)

        val fillRect = StickerTransform.IDENTITY.destRect(1600, 800, 512f, cropSquare = true)
        assertEquals(-256f, fillRect.left, 0.01f)
        assertEquals(768f, fillRect.right, 0.01f)
        assertEquals(0f, fillRect.top, 0.01f)
        assertEquals(512f, fillRect.bottom, 0.01f)

        // Shrinking to 0.5x and panning right by 0.25 shifts center to 384 px
        val shrunk = StickerTransform(scale = 0.5f, offsetX = 0.25f, offsetY = -0.1f)
        val shrunkRect = shrunk.destRect(1000, 1000, 512f, cropSquare = false)
        assertEquals(256f, shrunkRect.width, 0.01f)
        assertEquals(384f, shrunkRect.centerX, 0.01f)
        assertEquals(256f - 51.2f, shrunkRect.centerY, 0.01f)
        assertFalse(shrunk.isIdentity)

        // Clamping enforces scale bounds and keeps a visible slice inside [0..512]
        val extreme = StickerTransform(scale = 10f, offsetX = 50f, offsetY = -50f)
            .clamped(sourceWidth = 1000, sourceHeight = 1000, cropSquare = false)
        assertEquals(StickerTransform.MAX_SCALE, extreme.scale, 0.001f)
        val extremeRect = extreme.destRect(1000, 1000, 512f, cropSquare = false)
        assertTrue(extremeRect.left <= 512f * 0.86f)
        assertTrue(extremeRect.bottom >= 512f * 0.14f)

        val tiny = StickerTransform(scale = 0.01f, offsetX = 10f, offsetY = 10f)
            .clamped(sourceWidth = 1000, sourceHeight = 1000, cropSquare = false)
        assertEquals(StickerTransform.MIN_SCALE, tiny.scale, 0.001f)

        // Zooming around an off-center pivot keeps that canvas point mapped to the same source pixel
        val initial = StickerTransform(scale = 1.5f, offsetX = 0.12f, offsetY = -0.08f)
        val pivotX = 0.3f
        val pivotY = 0.7f
        val beforeRect = initial.destRect(1000, 1000, 1f, cropSquare = false)
        val srcNormXBefore = (pivotX - beforeRect.left) / beforeRect.width
        val srcNormYBefore = (pivotY - beforeRect.top) / beforeRect.height

        val zoomed = initial.zoomAround(
            zoomFactor = 1.6f,
            pivotX = pivotX,
            pivotY = pivotY,
            sourceWidth = 1000,
            sourceHeight = 1000,
            cropSquare = false,
        )
        val afterRect = zoomed.destRect(1000, 1000, 1f, cropSquare = false)
        val srcNormXAfter = (pivotX - afterRect.left) / afterRect.width
        val srcNormYAfter = (pivotY - afterRect.top) / afterRect.height
        assertEquals(srcNormXBefore, srcNormXAfter, 0.001f)
        assertEquals(srcNormYBefore, srcNormYAfter, 0.001f)
    }

    @Test
    fun zoomButtonsStepToTheNextQuarterAndStopAtTheLimits() {
        fun next(scale: Float, zoomIn: Boolean) = StickerTransform(scale = scale).nextScaleStep(zoomIn)
        assertEquals(1.25f, next(1f, zoomIn = true), 0.001f)
        assertEquals(0.75f, next(1f, zoomIn = false), 0.001f)
        assertEquals(1.5f, next(1.37f, zoomIn = true), 0.001f)
        assertEquals(1.25f, next(1.37f, zoomIn = false), 0.001f)
        assertEquals(StickerTransform.MAX_SCALE, next(StickerTransform.MAX_SCALE, zoomIn = true), 0.001f)
        assertEquals(StickerTransform.MIN_SCALE, next(StickerTransform.MIN_SCALE, zoomIn = false), 0.001f)
    }

    @Test
    fun stickerSupportedUrlExtractsSocialAndDirectMedia() {
        assertEquals(
            "https://vt.tiktok.com/ZSGdd1gWu/",
            com.luna.android.ui.screens.extractStickerSupportedUrl("check this https://vt.tiktok.com/ZSGdd1gWu/ wow"),
        )
        assertEquals(
            "https://cdn.example.com/clip.mp4",
            com.luna.android.ui.screens.extractStickerSupportedUrl("https://cdn.example.com/clip.mp4"),
        )
        assertEquals(
            null,
            com.luna.android.ui.screens.extractStickerSupportedUrl("https://example.com/about"),
        )
    }

    private fun syntheticSingleWebp(vp8Payload: ByteArray, alphaPayload: ByteArray?): ByteArray {
        val body = ByteArrayOutputStream()
        fun writeChunk(tag: String, payload: ByteArray) {
            body.write(tag.toByteArray(Charsets.US_ASCII))
            val n = payload.size
            body.write(byteArrayOf((n and 0xFF).toByte(), ((n ushr 8) and 0xFF).toByte(), ((n ushr 16) and 0xFF).toByte(), ((n ushr 24) and 0xFF).toByte()))
            body.write(payload)
            if (n and 1 != 0) body.write(0)
        }
        if (alphaPayload != null) writeChunk("ALPH", alphaPayload)
        writeChunk("VP8 ", vp8Payload)
        val bodyBytes = body.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        val total = 4 + bodyBytes.size
        out.write(byteArrayOf((total and 0xFF).toByte(), ((total ushr 8) and 0xFF).toByte(), ((total ushr 16) and 0xFF).toByte(), ((total ushr 24) and 0xFF).toByte()))
        out.write("WEBP".toByteArray(Charsets.US_ASCII))
        out.write(bodyBytes)
        return out.toByteArray()
    }

    private fun granule(page: ByteArray) = readLe(page, 6, 8)

    private fun readLe(buf: ByteArray, at: Int, n: Int): Long =
        (0 until n).fold(0L) { acc, i -> acc or ((buf[at + i].toLong() and 0xFF) shl (8 * i)) }
}
