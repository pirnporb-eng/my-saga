package dev.caraalink.carphone

import kotlinx.coroutines.flow.MutableStateFlow

/** What the car phone shows about itself. Only the phone that stays in the car uses this. */
data class CarPhoneSnapshot(
    val step: Step = Step.IDLE,
    /** To type on the driver's own phone while linking, or in the car simulator during a test. */
    val code: String? = null,
    val delayMs: Int? = null,
    val wifiOff: Boolean = false,
    /** The car simulator on a computer plays the car. */
    val isTest: Boolean = false,
) {
    /** WAITING: plugged in, but the driver's phone isn't here yet. LINKED: it is here, the car isn't. */
    enum class Step { IDLE, PAIRING, PAIRED, WAITING, LINKED, WORKING, CAR_TROUBLE }
}

object CarPhoneState {
    val now = MutableStateFlow(CarPhoneSnapshot())
}
