package com.ssmin.fgokrmacro

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.ssmin.fgokrmacro.databinding.ActivityCalibrationBinding
import com.ssmin.fgokrmacro.macro.FgoCoords

/**
 * 게임 스크린샷 위에서 각 좌표를 한 번씩 탭해 저장합니다.
 * 같은 기기에서 찍은 스크린샷을 쓰면 화면 비율이 같아서 정확히 맞습니다.
 */
class CalibrationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCalibrationBinding
    private lateinit var settings: SettingsStore

    private var index = 0
    private var sourceBitmap: Bitmap? = null
    private val solved = LinkedHashMap<String, PointF>()
    private val imageRect = RectF()

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                loadImage(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCalibrationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        settings = SettingsStore(this)

        for (spec in FgoCoords.POINTS) {
            settings.coordinate(spec.id)?.let { solved[spec.id] = it }
        }
        index = FgoCoords.POINTS.indexOfFirst { !solved.containsKey(it.id) }
        if (index < 0) index = 0

        binding.preview.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                handleTap(event.x, event.y)
            }
            true
        }

        binding.btnLoad.setOnClickListener { pickImage.launch("image/*") }
        binding.btnPrev.setOnClickListener { move(-1) }
        binding.btnSkip.setOnClickListener { move(1) }
        binding.btnReset.setOnClickListener {
            settings.clearCoordinates()
            solved.clear()
            index = 0
            Toast.makeText(this, "좌표를 초기화했습니다", Toast.LENGTH_SHORT).show()
            updateLabels()
        }
        binding.btnDone.setOnClickListener { finish() }

        binding.preview.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateImageRect() }
        updateLabels()
    }

    override fun onDestroy() {
        super.onDestroy()
        sourceBitmap?.recycle()
        sourceBitmap = null
    }

    // --- 이미지 ------------------------------------------------------------

    private fun loadImage(uri: Uri) {
        val bitmap = decode(uri)
        if (bitmap == null) {
            Toast.makeText(this, "이미지를 불러오지 못했습니다", Toast.LENGTH_SHORT).show()
            return
        }
        sourceBitmap?.recycle()
        sourceBitmap = bitmap
        binding.preview.setImageBitmap(bitmap)
        binding.preview.post { updateImageRect() }
        updateLabels()
    }

    private fun decode(uri: Uri): Bitmap? {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun updateImageRect() {
        val drawable = binding.preview.drawable ?: return
        val imageWidth = drawable.intrinsicWidth.toFloat()
        val imageHeight = drawable.intrinsicHeight.toFloat()
        val viewWidth = binding.preview.width.toFloat()
        val viewHeight = binding.preview.height.toFloat()
        if (imageWidth <= 0f || imageHeight <= 0f || viewWidth <= 0f || viewHeight <= 0f) return

        val scale = minOf(viewWidth / imageWidth, viewHeight / imageHeight)
        val drawnWidth = imageWidth * scale
        val drawnHeight = imageHeight * scale
        val left = (viewWidth - drawnWidth) / 2f
        val top = (viewHeight - drawnHeight) / 2f
        imageRect.set(left, top, left + drawnWidth, top + drawnHeight)

        binding.markerView.imageRect = RectF(imageRect)
        binding.markerView.invalidate()
    }

    // --- 좌표 지정 --------------------------------------------------------

    private fun handleTap(x: Float, y: Float) {
        if (sourceBitmap == null) {
            Toast.makeText(this, "먼저 게임 스크린샷을 불러와 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return
        val normalizedX = (x - imageRect.left) / imageRect.width()
        val normalizedY = (y - imageRect.top) / imageRect.height()
        if (normalizedX < 0f || normalizedX > 1f || normalizedY < 0f || normalizedY > 1f) return

        val spec = FgoCoords.POINTS.getOrNull(index) ?: return
        settings.saveCoordinate(spec.id, normalizedX, normalizedY)
        solved[spec.id] = PointF(normalizedX, normalizedY)

        if (spec.id == FgoCoords.SUPPORT_TEMPLATE) {
            saveSupportTemplate(normalizedX, normalizedY)
        }

        if (index < FgoCoords.POINTS.size - 1) {
            index++
        }
        updateLabels()
    }

    private fun saveSupportTemplate(normalizedX: Float, normalizedY: Float) {
        val bitmap = sourceBitmap ?: return
        val centerX = normalizedX * bitmap.width
        val centerY = normalizedY * bitmap.height
        val halfWidth = bitmap.width * 0.17f
        val halfHeight = bitmap.height * 0.075f
        val left = (centerX - halfWidth).toInt().coerceAtLeast(0)
        val top = (centerY - halfHeight).toInt().coerceAtLeast(0)
        val right = (centerX + halfWidth).toInt().coerceAtMost(bitmap.width)
        val bottom = (centerY + halfHeight).toInt().coerceAtMost(bitmap.height)
        if (right - left < 8 || bottom - top < 4) {
            Toast.makeText(this, "템플릿 영역이 너무 작습니다", Toast.LENGTH_SHORT).show()
            return
        }
        val crop = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
        val saved = settings.saveSupportTemplate(crop)
        crop.recycle()
        Toast.makeText(
            this,
            if (saved) "서포트 템플릿을 저장했습니다" else "템플릿 저장에 실패했습니다",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun move(delta: Int) {
        val next = index + delta
        index = next.coerceIn(0, FgoCoords.POINTS.size - 1)
        updateLabels()
    }

    private fun updateLabels() {
        val spec = FgoCoords.POINTS.getOrNull(index)
        binding.titleText.text = if (spec == null) {
            "완료"
        } else {
            "${index + 1} / ${FgoCoords.POINTS.size}   ${spec.label}"
        }
        binding.hintText.text = spec?.hint ?: "모든 지점을 지정했습니다. '완료'를 눌러 나가세요."
        binding.markerView.points = FgoCoords.POINTS.mapNotNull { solved[it.id] }
        binding.markerView.highlight = spec?.let { solved[it.id] }
        binding.markerView.invalidate()
        binding.preview.invalidate()
    }
}
