package com.verticalcut.app

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

class MainActivity : Activity() {
    private val mint = Color.rgb(83, 238, 190)
    private val dark = Color.rgb(12, 17, 24)
    private var input: File? = null
    private var mode = "AI FOLLOW"
    private var resolution = 1080
    private var manualX = 0.5f
    private lateinit var preview: VideoView
    private lateinit var info: TextView
    private lateinit var export: Button
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 28, 20, 24)
            setBackgroundColor(dark)
        }
        fun text(value: String, size: Float, color: Int) = TextView(this).apply {
            text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        }
        fun button(value: String, action: () -> Unit) = Button(this).apply {
            text = value; isAllCaps = false; setTextColor(Color.BLACK)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(mint))
            setOnClickListener { action() }
        }
        layout.addView(text("VERTICALCUT AI", 24f, Color.WHITE), LinearLayout.LayoutParams(-1, 54))
        layout.addView(text("Landscape to full-screen 9:16", 13f, Color.LTGRAY), LinearLayout.LayoutParams(-1, 32))
        preview = VideoView(this).apply { setBackgroundColor(Color.BLACK) }
        layout.addView(preview, LinearLayout.LayoutParams(-1, 330).apply { topMargin = 18; bottomMargin = 14 })
        layout.addView(button("SELECT VIDEO  +") { pickVideo() }, LinearLayout.LayoutParams(-1, 54))
        layout.addView(text("REFRAMING MODE", 12f, mint), LinearLayout.LayoutParams(-1, 46))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("AI FOLLOW", "CENTER", "MANUAL").forEach { item ->
            row.addView(Button(this).apply {
                text = item; textSize = 11f; isAllCaps = false
                setOnClickListener { mode = item; info.text = "Mode: $mode" }
            }, LinearLayout.LayoutParams(0, 48, 1f))
        }
        layout.addView(row)
        layout.addView(text("MANUAL CROP POSITION", 12f, mint), LinearLayout.LayoutParams(-1, 42))
        layout.addView(SeekBar(this).apply {
            max = 100; progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { manualX = p / 100f }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
        layout.addView(text("EXPORT QUALITY", 12f, mint), LinearLayout.LayoutParams(-1, 42))
        val qualityRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(1080, 720).forEach { value ->
            qualityRow.addView(Button(this).apply {
                text = if (value == 1080) "1080 × 1920" else "720 × 1280"
                setOnClickListener { resolution = value; info.text = "Resolution: $resolution × ${if (resolution == 1080) 1920 else 1280}" }
            }, LinearLayout.LayoutParams(0, 48, 1f))
        }
        layout.addView(qualityRow)
        info = text("Select a video to begin.", 13f, mint)
        layout.addView(info, LinearLayout.LayoutParams(-1, 64))
        export = button("EXPORT VERTICAL VIDEO") { beginExport() }.apply { isEnabled = false }
        layout.addView(export, LinearLayout.LayoutParams(-1, 56))
        layout.addView(text("Original audio is preserved. Saved to Movies/VerticalCut AI.", 11f, Color.LTGRAY), LinearLayout.LayoutParams(-1, 50))
        scroll.addView(layout)
        setContentView(scroll)
    }

    private fun pickVideo() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "video/*"
        }
        startActivityForResult(intent, 7)
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 7 || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return
        try {
            val file = File(cacheDir, "source_video.mp4")
            contentResolver.openInputStream(uri)?.use { source ->
                FileOutputStream(file).use { dest -> source.copyTo(dest) }
            } ?: throw IllegalStateException("Cannot read selected video")
            input = file
            preview.setVideoURI(uri)
            preview.setOnPreparedListener { it.isLooping = true; preview.start() }
            export.isEnabled = true
            info.text = "Video ready. Choose a mode and export."
        } catch (e: Exception) { info.text = "Video error: ${e.localizedMessage}" }
    }

    private fun beginExport() {
        val file = input ?: return
        export.isEnabled = false
        info.text = "Preparing your vertical video…"
        worker.execute {
            try {
                val center = when (mode) {
                    "AI FOLLOW" -> scanFaceCenter(file)
                    "MANUAL" -> manualX
                    else -> 0.5f
                }
                val meta = MediaMetadataRetriever()
                meta.setDataSource(file.absolutePath)
                val sw = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1920
                val sh = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 1080
                meta.release()
                val aspect = 9.0 / 16.0
                val cw = min(sw.toDouble(), sh * aspect).toInt().coerceAtLeast(2)
                val ch = min(sh.toDouble(), sw / aspect).toInt().coerceAtLeast(2)
                val x = ((sw - cw) * center).toInt().coerceIn(0, max(0, sw - cw))
                val y = max(0, (sh - ch) / 2)
                val height = if (resolution == 1080) 1920 else 1280
                val out = File(cacheDir, "verticalcut_result.mp4")
                out.delete()
                val filter = "crop=$cw:$ch:$x:$y,scale=$resolution:$height"
                val cmd = "-y -i \"${file.absolutePath}\" -vf \"$filter\" -c:v mpeg4 -q:v 3 -c:a copy -movflags +faststart \"${out.absolutePath}\""
                FFmpegKit.executeAsync(cmd) { session ->
                    runOnUiThread {
                        if (ReturnCode.isSuccess(session.returnCode) && out.exists() && out.length() > 0) saveVideo(out)
                        else { info.text = "Export failed. Try a different video."; export.isEnabled = true }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Export error: ${e.localizedMessage}"; export.isEnabled = true }
            }
        }
    }

    private fun scanFaceCenter(file: File): Float {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(file.absolutePath)
        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        if (duration <= 0L) { retriever.release(); return 0.5f }
        val detector = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
        val centers = mutableListOf<Float>()
        try {
            val samples = min(10, max(1, (duration / 1000).toInt()))
            for (i in 0 until samples) {
                val bitmap = retriever.getFrameAtTime((duration * i / samples) * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                try {
                    val faces = Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)))
                    val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                    if (face != null) centers.add(face.boundingBox.centerX().toFloat() / bitmap.width)
                } finally { bitmap.recycle() }
            }
        } finally { detector.close(); retriever.release() }
        return centers.average().toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.5f
    }

    private fun saveVideo(file: File) {
        try {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "VerticalCutAI_${System.currentTimeMillis()}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/VerticalCut AI")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gallery could not create file")
            contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            info.text = "Saved! Open Gallery → Movies → VerticalCut AI"
        } catch (e: Exception) { info.text = "Save failed: ${e.localizedMessage}" }
        export.isEnabled = true
    }

    override fun onDestroy() { super.onDestroy(); worker.shutdown() }
}
