package com.purpleblues.uniremote.ui.navigation

enum class BottomTab(val route: String, val label: String) {
    REMOTE("remote", "Remote"),
    TOUCHPAD("touchpad", "Touchpad"),
    KEYBOARD("keyboard", "Keyboard"),
    DEVICES("devices", "Devices")
}

object Routes {
    const val REMOTE = "remote"
    const val TOUCHPAD = "touchpad"
    const val KEYBOARD = "keyboard"
    const val DEVICES = "devices"
    const val SOURCE_SELECTION = "source_selection"
    const val ADD_DEVICE = "add_device"
    const val DEVICE_DETAILS = "device_details"
    const val SETTINGS = "settings"
}
