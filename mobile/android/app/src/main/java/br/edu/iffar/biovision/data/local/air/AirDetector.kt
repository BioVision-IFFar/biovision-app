package br.edu.iffar.biovision.data.local.air

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.*
import br.edu.iffar.biovision.data.local.video.YoloDetections
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class AirDetector(context: Context) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(2)
        environment.createSession(context.assets.open("models/air/yolo11n.onnx").use { it.readBytes() }, options)
    }
    fun detect(source: Bitmap, category: AirCategory): List<AirBox> {
        val side = 640
        val scale = minOf(side.toFloat() / source.width, side.toFloat() / source.height)
        val padX = (side - source.width * scale) / 2f
        val padY = (side - source.height * scale) / 2f
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(side * side)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(114, 114, 114))
            canvas.drawBitmap(source, null, RectF(padX, padY, padX + source.width * scale,
                padY + source.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
            bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
        } finally { bitmap.recycle() }
        val input = ByteBuffer.allocateDirect(pixels.size * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (channel in 0..2) for (pixel in pixels) input.put(((pixel shr (16 - channel * 8)) and 255) / 255f)
        input.rewind()
        return OnnxTensor.createTensor(environment, input, longArrayOf(1, 3, 640, 640)).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val raw = result[0].value as Array<Array<FloatArray>>
                YoloDetections.decode(raw[0], 0.35f, setOf(category.classId), 300).mapNotNull { box ->
                    val left = ((box.left - padX) / scale / source.width).coerceIn(0f, 1f)
                    val top = ((box.top - padY) / scale / source.height).coerceIn(0f, 1f)
                    val right = ((box.right - padX) / scale / source.width).coerceIn(0f, 1f)
                    val bottom = ((box.bottom - padY) / scale / source.height).coerceIn(0f, 1f)
                    if (right > left && bottom > top) AirBox(left, top, right, bottom, box.score) else null
                }
            }
        }
    }
    override fun close() = session.close()
}
