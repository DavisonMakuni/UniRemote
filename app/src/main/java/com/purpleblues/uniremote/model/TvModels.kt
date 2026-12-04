package com.purpleblues.uniremote.model

/** Television brands the app knows about. */
enum class TvBrand(
    val id: String,
    val displayName: String,
    /** True once the app has a controller that can actually operate this brand. */
    val supported: Boolean
) {
    Samsung("samsung", "Samsung", supported = true),
    LG("lg", "LG", supported = true),

    /** Roku TVs: TCL, Hisense (Roku models), Philips, Sharp, Insignia, onn. and Roku's own. */
    Roku("roku", "Roku / TCL", supported = true),

    /** Google TV and Android TV (Sony, Philips, TCL, Xiaomi, Nvidia Shield...). Pairs with a code shown on the TV. */
    GoogleTv("googletv", "Google TV / Android TV", supported = true),

    /** Hisense VIDAA models (Hisense Roku TVs are covered by [Roku]). */
    Hisense("hisense", "Hisense", supported = true);

    companion object {
        fun fromId(id: String): TvBrand? = entries.firstOrNull { it.id == id }
    }
}

/** A saved television. Secrets (pairing token, certificate) are NOT stored here. */
data class TvDevice(
    val id: String,
    val name: String,
    val ipAddress: String,
    val brand: TvBrand = TvBrand.Samsung,
    val macAddress: String? = null,
    val room: String = "Living Room",
    /** A stable identity for the TV (its UUID or serial), used to find it again if its IP changes. */
    val uid: String? = null
)

/** Why a connection attempt failed. [message] is safe to show to the user. */
enum class TvError(val message: String) {
    InvalidAddress("That IP address isn't valid. Example: 192.168.1.20"),
    NoNetwork("Your phone isn't connected to Wi-Fi."),
    LocalNetworkDenied("Local network access was denied. Allow it in the app's permissions."),
    Unreachable("Couldn't reach the TV. Check that it is on and on the same Wi-Fi."),
    ControlDisabled("The TV refused remote control. On a Roku TV: Settings > System > Advanced system settings > Control by mobile apps > Network access > Default."),
    Timeout("The TV didn't respond in time."),
    ApprovalDenied("The TV rejected the connection. Choose Allow on the TV when asked."),
    ApprovalTimeout("No answer from the TV. Choose Allow on the TV when asked."),
    PairingCodeWrong("That pairing code isn't right. Try again and type the code the TV is showing."),
    CertificateChanged("The TV's security certificate changed. Remove the device and pair again."),
    Protocol("The TV replied in a way this app doesn't understand."),
    Unknown("Something went wrong while talking to the TV.")
}

/**
 * The truthful connection status. Only [Connected] means a real, open
 * connection that the TV has accepted.
 */
sealed interface TvConnectionState {
    data object Disconnected : TvConnectionState
    data object Connecting : TvConnectionState
    data object WaitingForApproval : TvConnectionState
    data object Connected : TvConnectionState
    data class Reconnecting(val attempt: Int) : TvConnectionState
    data class Failed(val error: TvError, val detail: String? = null) : TvConnectionState
}

/** Brand-neutral remote buttons. Each brand's controller translates these. */
enum class TvKey {
    Power,
    VolumeUp, VolumeDown, Mute,
    ChannelUp, ChannelDown,
    Up, Down, Left, Right, Ok,
    Back, Home, Menu,
    Play, Pause, Stop, Rewind, FastForward,
    Source
}

/** The inputs the app can ask the TV to switch to. */
enum class TvSource(val displayName: String) {
    Tv("TV"),
    Hdmi1("HDMI 1"),
    Hdmi2("HDMI 2");

    companion object {
        fun fromDisplayName(name: String): TvSource? = entries.firstOrNull { it.displayName == name }
    }
}

/** What happened when a command was sent. */
sealed interface CommandResult {
    /** The command was written to the TV. This does not prove the TV acted on it. */
    data object Sent : CommandResult

    /** This TV or brand doesn't support the command. [reason] explains why. */
    data class Unsupported(val reason: String) : CommandResult

    /** The command could not be sent. */
    data class Failed(val reason: String) : CommandResult
}
