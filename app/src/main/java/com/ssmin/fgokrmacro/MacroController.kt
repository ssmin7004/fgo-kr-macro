package com.ssmin.fgokrmacro

import android.content.Context
import com.ssmin.fgokrmacro.capture.ScreenCaptureManager
import com.ssmin.fgokrmacro.macro.MoonlightFarmingRunner
import com.ssmin.fgokrmacro.service.GestureController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 매크로 실행 상태를 한 곳에서 관리합니다.
 * 화면(Activity)과 접근성 오버레이가 같은 상태를 구독합니다.
 */
object MacroController {

    private val _status = MutableStateFlow("대기 중")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private var scope: CoroutineScope? = null
    private var runner: MoonlightFarmingRunner? = null
    private var capture: ScreenCaptureManager? = null

    fun attachCapture(manager: ScreenCaptureManager?) {
        capture = manager
    }

    fun postStatus(message: String) {
        _status.value = message
    }

    fun reportError(message: String) {
        _status.value = message
    }

    /**
     * 매크로 시작. 문제가 있으면 사용자에게 보여 줄 메시지를 돌려주고, 시작했으면 null.
     */
    fun start(context: Context, gesture: GestureController?): String? {
        if (_running.value) return "이미 실행 중입니다"

        val captureManager = capture ?: return "화면 캡처 권한을 먼저 허용해 주세요"
        if (!captureManager.isReady) return "화면 캡처가 준비되지 않았습니다. 권한을 다시 허용해 주세요"
        if (gesture == null) return "접근성 서비스를 먼저 켜 주세요"

        val appContext = context.applicationContext
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val settings = SettingsStore(appContext)
        val newRunner = MoonlightFarmingRunner(
            settings = settings,
            gesture = gesture,
            capture = {
                captureManager.refreshIfNeeded()
                captureManager.capture()
            },
            onStatus = { message -> _status.value = message }
        )

        scope = newScope
        runner = newRunner
        _running.value = true
        _status.value = "준비 중"
        newRunner.start(newScope)

        // 러너가 스스로 끝나면 실행 상태를 내립니다.
        newScope.launch {
            while (newRunner.isRunning) {
                delay(500)
            }
            if (runner === newRunner) {
                _running.value = false
            }
        }
        return null
    }

    fun stop() {
        runner?.stop()
        runner = null
        scope?.cancel()
        scope = null
        if (_running.value) {
            _status.value = "중지되었습니다"
        }
        _running.value = false
    }

    val isRunning: Boolean
        get() = _running.value
}
