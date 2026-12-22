package com.maphack.doublebogey.shared.flags

/**
 * Every flag the apps ask about. Each default is the behavior to keep when the server can't be reached, so a flag that guards
 * something that already ships defaults to on, and a flag for something new defaults to off.
 */
object Flags {
    /**
     * Aerial map images from Esri. The server can turn this off for everyone, for example if Esri's terms stop us using it. Off, the
     * phone downloads nothing, sends no imagery to the watch, and Settings doesn't offer the switch.
     */
    val EsriImagery = Flag("esri-imagery", default = true)

    /**
     * Plays like: counting the climb or drop to the pin in the club recommendation and in how far past shots went. Off, the phone and
     * the watch recommend from the flat distance, and Settings doesn't offer the switch.
     */
    val PlaysLike = Flag("plays-like", default = true)
}
