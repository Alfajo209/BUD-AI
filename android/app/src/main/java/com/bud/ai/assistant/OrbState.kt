package com.bud.ai.assistant

/** Visual state of the AI orb. Driven by the assistant's real execution pipeline. */
enum class OrbState(val statusLabel: String) {
    IDLE("Ready"),
    LISTENING("Listening…"),
    PROCESSING("Thinking…"),
    PLANNING("Planning…"),
    EXECUTING("Working…"),
    SPEAKING("Speaking…"),
    WAITING_CONFIRMATION("Waiting for confirmation"),
    SUCCESS("Done"),
    ERROR("Something went wrong"),
}
