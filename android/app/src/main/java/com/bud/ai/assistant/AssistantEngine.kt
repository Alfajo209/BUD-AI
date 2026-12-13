package com.bud.ai.assistant

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import java.text.DateFormat
import java.util.Date

/** Events emitted while BUD handles one request. The UI and orb are driven only by these. */
sealed interface EngineEvent {
    data class Phase(val state: OrbState, val label: String) : EngineEvent
    data class Progress(val label: String, val fraction: Float?) : EngineEvent
    /** A streamed piece of the reply text. */
    data class Chunk(val text: String) : EngineEvent
    data object Completed : EngineEvent
    data class Failed(val message: String) : EngineEvent
}

/** Anything that can answer a request. A language-model engine can replace this in a later stage. */
interface AssistantEngine {
    fun handle(input: String): Flow<EngineEvent>
}

/**
 * Stage 1 engine: understands a fixed set of device commands and executes them on the phone.
 * Short pacing delays keep each phase visible on the orb; the work itself is real.
 */
class LocalCommandEngine(
    private val actions: DeviceActions,
    private val pacingMs: Long = 280,
    private val streamDelayMs: Long = 22,
) : AssistantEngine {

    override fun handle(input: String): Flow<EngineEvent> = flow {
        emit(EngineEvent.Phase(OrbState.PROCESSING, "Understanding your request"))
        delay(pacingMs)
        val command = CommandParser.parse(input)

        emit(EngineEvent.Phase(OrbState.PLANNING, "Planning: ${command.taskLabel()}"))
        delay(pacingMs)

        emit(EngineEvent.Phase(OrbState.EXECUTING, command.taskLabel()))
        emit(EngineEvent.Progress(command.taskLabel(), 0f))
        delay(pacingMs / 2)
        val reply = execute(command)
        emit(EngineEvent.Progress(command.taskLabel(), 1f))

        // Stream the reply word by word.
        val words = reply.split(" ")
        words.forEachIndexed { i, w ->
            emit(EngineEvent.Chunk(if (i == words.lastIndex) w else "$w "))
            delay(streamDelayMs)
        }
        emit(EngineEvent.Completed)
    }.catch { e ->
        emit(EngineEvent.Failed(if (e is ActionFailedException) e.message.orEmpty() else "Unexpected error: ${e.message}"))
    }

    private fun execute(command: DeviceCommand): String = when (command) {
        DeviceCommand.Greeting -> "Hello! I'm BUD. Try a quick action, or say \"help\" to see what I can do today."
        DeviceCommand.Help -> HELP_TEXT
        DeviceCommand.Time -> "It's ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())}."
        DeviceCommand.Date -> "Today is ${DateFormat.getDateInstance(DateFormat.FULL).format(Date())}."
        DeviceCommand.Battery -> actions.batteryStatus()
        DeviceCommand.Storage -> actions.storageStatus()
        is DeviceCommand.Flashlight -> if (actions.setFlashlight(command.turnOn)) "Flashlight is on." else "Flashlight is off."
        DeviceCommand.OpenCamera -> { actions.openCamera(); "Opening the camera." }
        DeviceCommand.WifiSettings -> { actions.openWifiSettings(); "Opening Wi-Fi settings." }
        DeviceCommand.BluetoothSettings -> { actions.openBluetoothSettings(); "Opening Bluetooth settings." }
        is DeviceCommand.Unsupported ->
            "I can't handle that yet. Open conversation with an AI model arrives in a later stage of BUD. " +
                "For now, say \"help\" to see the device commands I can run."
    }

    companion object {
        const val HELP_TEXT = "Here's what I can do right now: check the time or date, report battery and storage, " +
            "turn the flashlight on or off, open the camera, and open Wi-Fi or Bluetooth settings."
    }
}

fun DeviceCommand.taskLabel(): String = when (this) {
    DeviceCommand.Greeting -> "Saying hello"
    DeviceCommand.Help -> "Listing commands"
    DeviceCommand.Time -> "Checking the time"
    DeviceCommand.Date -> "Checking the date"
    DeviceCommand.Battery -> "Reading battery status"
    DeviceCommand.Storage -> "Reading storage"
    is DeviceCommand.Flashlight -> "Switching the flashlight"
    DeviceCommand.OpenCamera -> "Opening the camera"
    DeviceCommand.WifiSettings -> "Opening Wi-Fi settings"
    DeviceCommand.BluetoothSettings -> "Opening Bluetooth settings"
    is DeviceCommand.Unsupported -> "Reviewing request"
}
