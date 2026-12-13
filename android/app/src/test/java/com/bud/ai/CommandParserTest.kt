package com.bud.ai

import com.bud.ai.assistant.CommandParser
import com.bud.ai.assistant.DeviceCommand
import org.junit.Assert.assertEquals
import org.junit.Test

class CommandParserTest {
    private fun parse(s: String) = CommandParser.parse(s)

    @Test fun flashlight() {
        assertEquals(DeviceCommand.Flashlight(true), parse("Turn the flashlight on"))
        assertEquals(DeviceCommand.Flashlight(false), parse("torch off please"))
        assertEquals(DeviceCommand.Flashlight(null), parse("Toggle the flashlight"))
    }

    @Test fun deviceStatus() {
        assertEquals(DeviceCommand.Battery, parse("Battery status"))
        assertEquals(DeviceCommand.Storage, parse("How much storage is free?"))
        assertEquals(DeviceCommand.Time, parse("What time is it?"))
        assertEquals(DeviceCommand.Date, parse("What's the date today"))
    }

    @Test fun shortcuts() {
        assertEquals(DeviceCommand.OpenCamera, parse("Open the camera"))
        assertEquals(DeviceCommand.WifiSettings, parse("Open Wi-Fi settings"))
        assertEquals(DeviceCommand.BluetoothSettings, parse("bluetooth"))
    }

    @Test fun conversational() {
        assertEquals(DeviceCommand.Greeting, parse("Hello BUD"))
        assertEquals(DeviceCommand.Help, parse("help"))
        assertEquals(DeviceCommand.Unsupported("Write me a poem"), parse("Write me a poem"))
    }
}
