package me.saffer.sill.android.protocol

/** The device's Virtual Desktop words, shared with the iPhone client. */
object VirtualDesktopWords {
    const val name = "Virtual Desktop"
    const val appsRow = "Open Apps on the Virtual Desktop"

    fun panelFootnote(on: Boolean, mac: String, size: VirtualDesktopState.Size?, hz: Int?): String {
        val what = if (on) "Tap Desktop to step to it. It is here only while a device shows it."
            else "A desktop of its own for your devices, after $mac’s screens. Turning it on shows it."
        return if (on && size != null) what + " " + sizeLine(size.widthPt, size.heightPt, hz) else what
    }

    fun sizeLine(widthPt: Int, heightPt: Int, hz: Int?) =
        "Its size: $widthPt × $heightPt" + (hz?.let { " at $it Hz" } ?: "") + "."

    fun unpaired(mac: String) = "Only a device paired with $mac can change this."

    fun appsPanelFootnote(on: Boolean) = if (on)
        "An app you open from the Apps list while you’re on the $name opens there. One that’s open already moves its window over, and back when the $name goes."
    else "With $name on, an app you open from the Apps list while you’re on it opens there."
}
