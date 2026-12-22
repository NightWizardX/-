package com.nwx.expensetracker.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/** Reads a slip with the real OCR library, which is native code: it only runs on Android. */
@RunWith(AndroidJUnit4::class)
class SlipReaderDeviceTest {
    private val context = targetContext
    private val dir = File(context.cacheDir, "test-slips").apply { mkdirs() }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun contentUri(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.testfiles", file)

    /** An English slip: every emulator image has the font for it. */
    private fun drawSlip(): Uri {
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 46f
        }
        SLIP.lines().forEachIndexed { i, line -> canvas.drawText(line, 90f, 130f + i * 92f, paint) }
        val qr = QRCodeWriter().encode(SLIP_QR, BarcodeFormat.QR_CODE, 420, 420)
        for (y in 0 until qr.height) for (x in 0 until qr.width) if (qr[x, y]) bitmap.setPixel(600 + x, 1430 + y, Color.BLACK)
        val file = File(dir, "slip.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return contentUri(file)
    }

    private fun assertRead(slip: SlipInfo) {
        assertEquals(3_500L, slip.amount)
        assertEquals(LocalDate.of(2026, 2, 14), slip.date)
        assertEquals(LocalTime.of(10, 56), slip.time)
        assertEquals(Bank.KBANK, slip.bank)
    }

    @Test
    fun readsTheAmountDateAndBank() = runBlocking { assertRead(SlipReader.read(context, drawSlip())) }

    /** "ยกเลิก" while the text is being recognized stops the native code; the next slip still works. */
    @Test
    fun canBeCancelledAndUsedAgain() = runBlocking {
        val slip = drawSlip()
        for (wait in listOf(150L, 600L)) {
            val reading = async(Dispatchers.Default) { SlipReader.read(context, slip) }
            delay(wait)
            reading.cancel()
            reading.join()
        }
        assertRead(SlipReader.read(context, slip))
    }

    @Test
    fun aFileThatIsNoImageIsRefused() {
        val file = File(dir, "note.png").apply { writeText("not an image") }
        val e = assertThrows(SlipReadException::class.java) { runBlocking { SlipReader.read(context, contentUri(file)) } }
        assertTrue(e.badImage)
    }

    /** A path could point at the app's own files, so only what another app hands over is read. */
    @Test
    fun aFilePathIsRefused() {
        drawSlip()
        val path = Uri.fromFile(File(dir, "slip.png"))
        val e = assertThrows(SlipReadException::class.java) { runBlocking { SlipReader.read(context, path) } }
        assertTrue(e.badImage)
    }

    private companion object {
        const val SLIP_QR = "0044000600000101030040223026045781907343BTF403635102TH9104EFAB"
        val SLIP = """
            Transfer Completed
            14 Feb 26 10:56
            MR. SOMCHAI J
            KASIKORNBANK
            XXX-X-X4808-x
            MS. ANNA LEE
            SCB
            XXX-XXX-2205
            Transaction ID:
            026045781907343BTF40363
            Amount:
            35.00 THB
            Fee:
            0.00 THB
        """.trimIndent()
    }
}
