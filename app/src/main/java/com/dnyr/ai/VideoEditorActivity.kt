package com.dnyr.ai

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.posthog.PostHog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.text.DecimalFormat

/** On-device MP4 cutter. Existing audio/video streams are copied without re-encoding. */
class VideoEditorActivity : ComponentActivity() {
    private var sourceUri: Uri? = null
    private var durationMs: Long = 0
    private lateinit var info: TextView
    private lateinit var startInput: EditText
    private lateinit var endInput: EditText
    private lateinit var exportButton: Button

    private val pickVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            sourceUri = uri
            try { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            readDuration(uri)
        }
    }
    private val createOutput = registerForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        val input = sourceUri
        if (uri != null && input != null) exportClip(input, uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 32, 28, 24)
            setBackgroundColor(android.graphics.Color.rgb(9, 13, 18))
        }
        fun label(text: String, size: Float = 15f) = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(android.graphics.Color.rgb(232, 242, 247))
            setPadding(0, 12, 0, 12)
        }
        val title = label("DNYR • محرر الفيديو", 23f).apply {
            setTextColor(android.graphics.Color.rgb(99, 230, 190))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        info = label("اختار فيديو من جهازك لبدء القص.")
        val choose = Button(this).apply {
            text = "اختيار فيديو"
            setOnClickListener { pickVideo.launch(arrayOf("video/*")) }
        }
        startInput = EditText(this).apply {
            hint = "بداية المقطع بالثواني (مثال: 5)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine()
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
        }
        endInput = EditText(this).apply {
            hint = "نهاية المقطع بالثواني (مثال: 25)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSingleLine()
            setTextColor(android.graphics.Color.WHITE)
            setHintTextColor(android.graphics.Color.GRAY)
        }
        exportButton = Button(this).apply {
            text = "قص وتصدير MP4"
            isEnabled = false
            setOnClickListener { createOutput.launch("DNYR-Edited-Clip.mp4") }
        }
        root.addView(title)
        root.addView(label("قص مقطع مع الحفاظ على جودة الفيديو والصوت"))
        root.addView(choose, matchWrap())
        root.addView(info)
        root.addView(label("وقت البداية"))
        root.addView(startInput, matchWrap())
        root.addView(label("وقت النهاية"))
        root.addView(endInput, matchWrap())
        root.addView(exportButton, matchWrap())
        root.addView(label("ملاحظة: القص سريع وبدون إعادة ضغط. حدود القص قد تتحرك لأقرب إطار رئيسي متاح. هذا محرر قص وتصدير أساسي، وليس محرر مؤثرات أو طبقات متعدد المسارات.", 13f))
        setContentView(root)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }

    private fun readDuration(uri: Uri) {
        try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(this, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val name = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: "الفيديو المحدد"
            retriever.release()
            if (durationMs <= 0) error("تعذر قراءة مدة الفيديو")
            startInput.setText("0")
            endInput.setText(DecimalFormat("0.##").format(durationMs / 1000.0))
            info.text = "$name • المدة ${DecimalFormat("0.##").format(durationMs / 1000.0)} ثانية"
            exportButton.isEnabled = true
            PostHog.capture("video_selected", properties = mapOf("success" to true, "duration_seconds" to durationMs / 1000.0))
        } catch (e: Exception) {
            PostHog.capture("video_selected", properties = mapOf("success" to false, "error_type" to e.javaClass.simpleName))
            info.text = "تعذر فتح الفيديو: ${e.localizedMessage ?: "صيغة غير مدعومة"}"
            exportButton.isEnabled = false
        }
    }

    private fun exportClip(input: Uri, output: Uri) {
        val startMs = startInput.text.toString().toDoubleOrNull()?.let { (it * 1000).toLong() }
        val endMs = endInput.text.toString().toDoubleOrNull()?.let { (it * 1000).toLong() }
        if (startMs == null || endMs == null || startMs < 0 || endMs <= startMs || endMs > durationMs) {
            info.text = "راجع وقت البداية والنهاية. النهاية لازم تكون أكبر من البداية وأقل من مدة الفيديو."
            return
        }
        exportButton.isEnabled = false
        info.text = "جاري تجهيز الفيديو..."
        lifecycleScope.launch {
            var errorType: String? = null
            val result = withContext(Dispatchers.IO) {
                try {
                    val pfdIn = contentResolver.openFileDescriptor(input, "r") ?: error("تعذر قراءة الملف")
                    val pfdOut = contentResolver.openFileDescriptor(output, "w") ?: error("تعذر إنشاء الملف الناتج")
                    pfdIn.use { source ->
                        pfdOut.use { destination ->
                            val extractor = MediaExtractor()
                            extractor.setDataSource(source.fileDescriptor)
                            val muxer = MediaMuxer(destination.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            try {
                                val trackMap = HashMap<Int, Int>()
                                for (i in 0 until extractor.trackCount) {
                                    val format = extractor.getTrackFormat(i)
                                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                                        extractor.selectTrack(i)
                                        trackMap[i] = muxer.addTrack(format)
                                    }
                                }
                                if (trackMap.isEmpty()) error("لم يتم العثور على مسارات صوت أو فيديو مدعومة")
                                extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                                var baseTime = Long.MAX_VALUE
                                while (true) {
                                    val track = extractor.sampleTrackIndex
                                    if (track < 0) break
                                    val time = extractor.sampleTime
                                    if (time < 0 || time > endMs * 1000) break
                                    if (trackMap.containsKey(track) && time < baseTime) baseTime = time
                                    if (!extractor.advance()) break
                                }
                                if (baseTime == Long.MAX_VALUE) error("لا توجد بيانات داخل المقطع المحدد")
                                extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                                muxer.start()
                                val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
                                val sampleInfo = android.media.MediaCodec.BufferInfo()
                                while (true) {
                                    val track = extractor.sampleTrackIndex
                                    if (track < 0) break
                                    val time = extractor.sampleTime
                                    if (time < 0 || time > endMs * 1000) break
                                    val outputTrack = trackMap[track]
                                    if (outputTrack != null) {
                                        buffer.clear()
                                        val size = extractor.readSampleData(buffer, 0)
                                        if (size > 0) {
                                            sampleInfo.set(0, size, (time - baseTime).coerceAtLeast(0L), extractor.sampleFlags)
                                            muxer.writeSampleData(outputTrack, buffer, sampleInfo)
                                        }
                                    }
                                    if (!extractor.advance()) break
                                }
                                muxer.stop()
                                "تم تصدير المقطع بنجاح."
                            } finally {
                                try { muxer.release() } catch (_: Exception) {}
                                extractor.release()
                            }
                        }
                    }
                } catch (e: Exception) {
                    errorType = e.javaClass.simpleName
                    "فشل التصدير: ${e.localizedMessage ?: e.javaClass.simpleName}"
                }
            }
            PostHog.capture(
                "video_export_completed",
                properties = mapOf(
                    "success" to (errorType == null),
                    "clip_duration_seconds" to (endMs - startMs) / 1000.0,
                    "error_type" to (errorType ?: "none")
                )
            )
            errorType?.let { PostHog.logger.error("video export failed", mapOf("error_type" to it)) }
            info.text = result
            exportButton.isEnabled = true
        }
    }
}
