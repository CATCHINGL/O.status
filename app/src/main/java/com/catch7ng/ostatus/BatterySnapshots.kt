package com.catch7ng.ostatus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PathIterator
import android.os.Build
import android.util.AtomicFile
import androidx.annotation.RequiresApi
import androidx.core.util.writeBytes
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

internal class BatterySnapshot(
    val key: String, val density: Float, val bitmap: Bitmap,
    val stroke: Float, val digits: Array<BatteryCutouts.Digit?>
)

/** A disposable checkpoint, never a source of battery state. All file operations are serial. */
internal class BatterySnapshots(private val context: Context) {
    private val file by lazy { AtomicFile(File(context.cacheDir, "battery-layer")) }
    private var ready = AtomicReference<BatterySnapshot?>()

    init {
        val destination = ready
        worker.execute {
            try {
                if (file.baseFile.exists()) destination.set(read())
            } catch (_: Exception) {
                file.delete()
            }
        }
    }

    fun take(): BatterySnapshot? = ready.getAndSet(null)

    fun clear() {
        // Detach even an in-flight prefetch. A queued delete follows any older writes.
        ready = AtomicReference()
        worker.execute { file.delete() }
    }

    private fun signature(): ByteArray {
        val config = context.resources.configuration
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE).all
            .filterKeys { it != "duo_enabled" }.toSortedMap()
        val weight = if (Build.VERSION.SDK_INT >= 31) config.fontWeightAdjustment else 0
        val key = "1|${context.applicationInfo.sourceDir}|${Build.FINGERPRINT}|${config.locales}|$weight|$prefs"
        return MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    }

    fun save(snapshot: BatterySnapshot) {
        val signature = signature()
        worker.execute {
            try {
                val buffer = ByteArrayOutputStream()
                DataOutputStream(DeflaterOutputStream(buffer).buffered()).use { out ->
                    out.write(signature)
                    out.writeUTF(snapshot.key)
                    out.writeFloat(snapshot.density)
                    out.writeFloat(snapshot.stroke)
                    val image = snapshot.bitmap
                    out.writeInt(image.width)
                    out.writeInt(image.height)
                    val pixels = ByteBuffer.allocate(image.byteCount)
                    image.copyPixelsToBuffer(pixels)
                    out.write(pixels.array())
                    if (Build.VERSION.SDK_INT >= 34) DigitPaths.write(out, snapshot)
                }
                file.writeBytes(buffer.toByteArray())
            } catch (_: Exception) {
                // A full or evicted cache must never stop the overlay.
            }
        }
    }

    private fun read(): BatterySnapshot =
        DataInputStream(InflaterInputStream(file.openRead()).buffered()).use { input ->
            val expected = signature()
            require(expected.contentEquals(ByteArray(expected.size).also(input::readFully)))
            val key = input.readUTF()
            val density = input.readFloat()
            val stroke = input.readFloat()
            val w = input.readInt()
            val h = input.readInt()
            require(w in 1..1024 && h in 1..1024)
            val pixels = ByteArray(w * h * 4).also(input::readFully)
            val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            image.density = Bitmap.DENSITY_NONE
            image.copyPixelsFromBuffer(ByteBuffer.wrap(pixels))
            val digits = arrayOfNulls<BatteryCutouts.Digit>(BatteryCutouts.SLOT_COUNT)
            if (Build.VERSION.SDK_INT >= 34) DigitPaths.read(input, digits, stroke)
            require(input.read() == -1)
            BatterySnapshot(key, density, image, stroke, digits)
        }

    private companion object {
        val worker = ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue())
    }
}

/** Preserve Bézier curves, conic weights and fill rules. Older releases keep the pixels only. */
@RequiresApi(34)
private object DigitPaths {
    fun write(out: DataOutputStream, snapshot: BatterySnapshot) {
        val points = FloatArray(8)
        fun path(value: Path) {
            out.writeByte(value.fillType.ordinal)
            val iterator = value.pathIterator
            while (true) {
                val verb = iterator.next(points, 0)
                out.writeByte(verb)
                if (verb == PathIterator.VERB_DONE) break
                val range = when (verb) {
                    PathIterator.VERB_MOVE -> 0..1
                    PathIterator.VERB_LINE -> 2..3
                    PathIterator.VERB_QUAD -> 2..5
                    PathIterator.VERB_CONIC -> 2..6
                    PathIterator.VERB_CUBIC -> 2..7
                    PathIterator.VERB_CLOSE -> continue
                    else -> error("Unknown path verb")
                }
                for (i in range) out.writeFloat(points[i])
            }
        }
        for (digit in snapshot.digits) {
            out.writeBoolean(digit != null)
            if (digit == null) continue
            out.writeFloat(digit.x)
            path(digit.paths.outline)
            if (snapshot.stroke > 0f) path(digit.paths.fill)
        }
    }

    fun read(input: DataInputStream, digits: Array<BatteryCutouts.Digit?>, stroke: Float) {
        fun f() = input.readFloat().also { require(it.isFinite()) }
        fun path() = Path().apply {
            fillType = Path.FillType.values()[input.readUnsignedByte()]
            repeat(4096) {
                when (input.readUnsignedByte()) {
                    PathIterator.VERB_MOVE -> moveTo(f(), f())
                    PathIterator.VERB_LINE -> lineTo(f(), f())
                    PathIterator.VERB_QUAD -> quadTo(f(), f(), f(), f())
                    PathIterator.VERB_CONIC -> conicTo(f(), f(), f(), f(), f())
                    PathIterator.VERB_CUBIC -> cubicTo(f(), f(), f(), f(), f(), f())
                    PathIterator.VERB_CLOSE -> close()
                    PathIterator.VERB_DONE -> return@apply
                    else -> error("Unknown path verb")
                }
            }
            error("Oversized path")
        }
        for (i in digits.indices) {
            if (!input.readBoolean()) continue
            val x = f()
            val outline = path()
            val fill = if (stroke > 0f) path() else outline
            digits[i] = BatteryCutouts.Digit(x, CutoutPaths(outline, fill))
        }
    }
}
