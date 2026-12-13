package com.bud.ai.assistant

/** Commands the Stage 1 on-device engine can actually carry out. */
sealed interface DeviceCommand {
    data object Greeting : DeviceCommand
    data object Help : DeviceCommand
    data object Time : DeviceCommand
    data object Date : DeviceCommand
    data object Battery : DeviceCommand
    data object Storage : DeviceCommand
    /** [turnOn] null means toggle. */
    data class Flashlight(val turnOn: Boolean?) : DeviceCommand
    data object OpenCamera : DeviceCommand
    data object WifiSettings : DeviceCommand
    data object BluetoothSettings : DeviceCommand
    data class Unsupported(val text: String) : DeviceCommand
}

object CommandParser {

    private fun Regex.hit(s: String) = containsMatchIn(s)

    private val flashlight = Regex("""\b(flash ?light|torch)\b""")
    private val off = Regex("""\b(off|disable|stop)\b""")
    private val on = Regex("""\b(on|enable|start)\b""")
    private val battery = Regex("""\b(battery|charge|charging)\b""")
    private val storage = Regex("""\b(storage|space|disk)\b""")
    private val camera = Regex("""\b(camera|photo|picture)\b""")
    private val wifi = Regex("""\b(wi-?fi|wireless)\b""")
    private val bluetooth = Regex("""\bbluetooth\b""")
    private val time = Regex("""\b(time|clock)\b""")
    private val date = Regex("""\b(date|today|day is it)\b""")
    private val help = Regex("""\b(help|what can you do|commands)\b""")
    private val greeting = Regex("""^(hi|hello|hey|good (morning|afternoon|evening))\b""")

    fun parse(input: String): DeviceCommand {
        val s = input.trim().lowercase()
        return when {
            flashlight.hit(s) -> DeviceCommand.Flashlight(
                when {
                    off.hit(s) -> false
                    on.hit(s) -> true
                    else -> null
                },
            )
            battery.hit(s) -> DeviceCommand.Battery
            storage.hit(s) -> DeviceCommand.Storage
            camera.hit(s) -> DeviceCommand.OpenCamera
            wifi.hit(s) -> DeviceCommand.WifiSettings
            bluetooth.hit(s) -> DeviceCommand.BluetoothSettings
            time.hit(s) -> DeviceCommand.Time
            date.hit(s) -> DeviceCommand.Date
            help.hit(s) -> DeviceCommand.Help
            greeting.hit(s) -> DeviceCommand.Greeting
            else -> DeviceCommand.Unsupported(input.trim())
        }
    }
}
