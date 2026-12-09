package aether.android.mirror

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface MirrorStatus {
    data object Idle : MirrorStatus
    data class Connecting(val receiver: String) : MirrorStatus
    data class Mirroring(val receiver: String, val width: Int, val height: Int, val audio: Boolean) : MirrorStatus
    data class Failed(val message: String) : MirrorStatus
}

/** Estado do espelhamento, compartilhado entre o serviço e a tela. */
object MirrorState {
    private val _status = MutableStateFlow<MirrorStatus>(MirrorStatus.Idle)
    val status: StateFlow<MirrorStatus> = _status.asStateFlow()

    internal fun set(s: MirrorStatus) {
        _status.value = s
    }
}
