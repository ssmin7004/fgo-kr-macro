package com.ssmin.fgokrmacro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ssmin.fgokrmacro.capture.ScreenCaptureManager
import com.ssmin.fgokrmacro.databinding.ActivityMainBinding
import com.ssmin.fgokrmacro.macro.FgoCoords
import com.ssmin.fgokrmacro.service.FgoAccessibilityService
import com.ssmin.fgokrmacro.service.ScreenCaptureService
import com.ssmin.fgokrmacro.vision.FgoScreenAnalyzer
import com.ssmin.fgokrmacro.vision.PointResolver
import com.ssmin.fgokrmacro.vision.TemplateMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var settings: SettingsStore

    private val captureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                ScreenCaptureService.start(this, result.resultCode, data)
                Toast.makeText(this, "화면 캡처를 시작했습니다", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "화면 캡처가 취소되었습니다", Toast.LENGTH_SHORT).show()
            }
            binding.root.postDelayed({ refreshUi() }, 800L)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = SettingsStore(this)
        setupSpinners()
        setupSwitches()
        setupButtons()
        observeState()
        updateLoopField()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    // --- 설정 화면 구성 ---------------------------------------------------

    private fun setupSpinners() {
        val frontline = arrayOf("1", "2", "3")
        val backline = arrayOf("4", "5", "6")
        bindSpinner(binding.spinnerCiel, frontline, settings.cielSlot - 1) {
            settings.cielSlot = it + 1
        }
        bindSpinner(binding.spinnerSupport, frontline, settings.supportSlot - 1) {
            settings.supportSlot = it + 1
        }
        bindSpinner(binding.spinnerReserved, frontline, settings.reservedSkill1Slot - 1) {
            settings.reservedSkill1Slot = it + 1
        }
        bindSpinner(binding.spinnerOrderMaster, frontline, settings.orderChangeMasterSkill - 1) {
            settings.orderChangeMasterSkill = it + 1
        }
        bindSpinner(binding.spinnerOrderFrom, frontline, settings.orderChangeFromSlot - 1) {
            settings.orderChangeFromSlot = it + 1
        }
        bindSpinner(binding.spinnerOrderTo, backline, settings.orderChangeToSlot - 4) {
            settings.orderChangeToSlot = it + 4
        }
        bindSpinner(binding.spinnerMasterHp, frontline, settings.masterHpSkillIndex - 1) {
            settings.masterHpSkillIndex = it + 1
        }
    }

    private fun bindSpinner(
        spinner: Spinner,
        items: Array<String>,
        selection: Int,
        onChange: (Int) -> Unit
    ) {
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, items)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        spinner.setSelection(selection.coerceIn(0, items.size - 1), false)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                onChange(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                // 무시
            }
        }
    }

    private fun setupSwitches() {
        binding.switchOrderChange.isChecked = settings.useOrderChange
        binding.switchAllySkills.isChecked = settings.useAllySkills
        binding.switchCommandSeal.isChecked = settings.useCommandSealFirst
        binding.switchStopOnEmpty.isChecked = settings.stopWhenNoAp

        binding.switchOrderChange.setOnCheckedChangeListener { _, checked ->
            settings.useOrderChange = checked
        }
        binding.switchAllySkills.setOnCheckedChangeListener { _, checked ->
            settings.useAllySkills = checked
        }
        binding.switchCommandSeal.setOnCheckedChangeListener { _, checked ->
            settings.useCommandSealFirst = checked
        }
        binding.switchStopOnEmpty.setOnCheckedChangeListener { _, checked ->
            settings.stopWhenNoAp = checked
        }
    }

    private fun setupButtons() {
        binding.btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        binding.btnCapture.setOnClickListener { requestCapture() }
        binding.btnCalibrate.setOnClickListener {
            startActivity(Intent(this, CalibrationActivity::class.java))
        }
        binding.btnDiagnose.setOnClickListener { runDiagnostics() }
        binding.btnResetCoords.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("좌표 초기화")
                .setMessage("직접 맞춘 좌표와 서포트 템플릿을 지우고 기본값으로 돌아갑니다.")
                .setPositiveButton("초기화") { _, _ ->
                    settings.clearCoordinates()
                    settings.deleteSupportTemplate()
                    Toast.makeText(this, "초기화했습니다", Toast.LENGTH_SHORT).show()
                    refreshUi()
                }
                .setNegativeButton("취소", null)
                .show()
        }
        binding.btnStart.setOnClickListener { startMacro() }
        binding.btnStop.setOnClickListener { MacroController.stop() }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    MacroController.status.collect { message ->
                        binding.statusText.text = message
                    }
                }
                launch {
                    MacroController.running.collect { running ->
                        binding.btnStart.isEnabled = !running
                        binding.btnStop.isEnabled = running
                    }
                }
            }
        }
    }

    // --- 동작 -------------------------------------------------------------

    private fun requestCapture() {
        val manager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun startMacro() {
        saveLoopCount()
        val gesture = FgoAccessibilityService.instance
        if (gesture == null) {
            Toast.makeText(this, "접근성 서비스를 먼저 켜 주세요", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val capture = ScreenCaptureService.current
        if (capture == null || !capture.isReady) {
            Toast.makeText(this, "화면 캡처를 먼저 허용해 주세요", Toast.LENGTH_LONG).show()
            requestCapture()
            return
        }
        val missing = FgoCoords.POINTS.size - settings.calibratedCount()
        if (missing > 0) {
            AlertDialog.Builder(this)
                .setTitle("좌표 확인")
                .setMessage(
                    "아직 맞추지 않은 좌표가 ${missing}개 있습니다.\n" +
                        "기본값은 대략값이라 탭이 빗나갈 수 있으니 '좌표 맞추기'를 먼저 하는 것을 권장합니다."
                )
                .setPositiveButton("좌표 맞추기") { _, _ ->
                    startActivity(Intent(this, CalibrationActivity::class.java))
                }
                .setNegativeButton("그래도 시작") { _, _ -> doStart(gesture) }
                .setNeutralButton("취소", null)
                .show()
            return
        }
        doStart(gesture)
    }

    private fun doStart(gesture: FgoAccessibilityService) {
        val error = MacroController.start(this, gesture)
        if (error != null) {
            Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        }
        refreshUi()
    }

    private fun saveLoopCount() {
        val typed = binding.editLoop.text?.toString()?.trim()?.toIntOrNull()
        if (typed != null) {
            settings.loopCount = typed
        }
    }

    private fun updateLoopField() {
        if (binding.editLoop.text.isNullOrEmpty()) {
            binding.editLoop.setText(settings.loopCount.toString())
        }
    }

    private fun refreshUi() {
        val accessOn = FgoAccessibilityService.isConnected
        val capture: ScreenCaptureManager? = ScreenCaptureService.current
        val captureOn = capture != null && capture.isReady
        val calibrated = settings.calibratedCount()
        val total = FgoCoords.POINTS.size

        binding.infoText.text = buildString {
            appendLine(if (accessOn) "접근성 서비스: 켜짐" else "접근성 서비스: 꺼짐")
            appendLine(if (captureOn) "화면 캡처: 준비됨" else "화면 캡처: 꺼짐")
            appendLine("좌표: $calibrated / $total 맞춤")
            append(if (settings.hasSupportTemplate()) "서포트 템플릿: 있음" else "서포트 템플릿: 없음")
        }
        binding.btnStop.isEnabled = MacroController.running.value
        binding.btnStart.isEnabled = !MacroController.running.value
    }

    private fun runDiagnostics() {
        val capture = ScreenCaptureService.current
        if (capture == null || !capture.isReady) {
            Toast.makeText(this, "화면 캡처를 먼저 허용해 주세요", Toast.LENGTH_LONG).show()
            return
        }
        val analyzer = FgoScreenAnalyzer(PointResolver(settings))
        binding.infoText.text = "화면을 읽는 중..."

        lifecycleScope.launch {
            val report = withContext(Dispatchers.Default) {
                capture.refreshIfNeeded()
                val bitmap = capture.capture() ?: return@withContext "화면을 캡처하지 못했습니다"
                try {
                    val cards = analyzer.cards(bitmap)
                    val cardText = cards.joinToString("  ") { sample ->
                        "${sample.index + 1}:${sample.kind.name}"
                    }
                    val builder = StringBuilder()
                    builder.appendLine("공격 버튼 준비: ${analyzer.isAttackReady(bitmap)}")
                    builder.appendLine("영주 사용 가능: ${analyzer.hasCommandSeal(bitmap)}")
                    builder.appendLine("화면 평균 밝기: ${analyzer.meanLuma(bitmap).toInt()}")
                    builder.appendLine("카드: $cardText")
                    builder.appendLine("1턴 선택: ${analyzer.chooseTurnOneCards(cards).joinToString(",") { "${it + 1}" }}")
                    builder.appendLine("2턴 선택: ${analyzer.chooseStarCards(cards).joinToString(",") { "${it + 1}" }}")
                    builder.appendLine("3턴 선택: ${analyzer.chooseNpBusterBuster(cards).joinToString(",") { "${it + 1}" }}")

                    val template = settings.loadSupportTemplate()
                    if (template == null) {
                        builder.append("서포트 템플릿: 없음")
                    } else {
                        val signature = TemplateMatcher.signature(template)
                        template.recycle()
                        val scores = analyzer.supportRowScores(bitmap, signature)
                        builder.append(
                            "서포트 유사도: " + scores.joinToString("  ") { (row, score) ->
                                "${row}번 ${"%.2f".format(score)}"
                            }
                        )
                    }
                    builder.toString()
                } catch (e: Exception) {
                    "진단 중 오류: ${e.message}"
                } finally {
                    bitmap.recycle()
                }
            }
            binding.infoText.text = report
        }
    }
}
