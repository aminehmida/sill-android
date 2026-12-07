package me.saffer.sill.android.protocol

/** The Desktop button's face and tap, from the stops the Mac reports. */
object DesktopDisplays {
    const val maxDots = 6
    const val todaysLabel = "Show the full Mac desktop"
    const val virtualLabel = "Virtual"

    data class Button(
        val onVirtual: Boolean, val label: String, val dots: Int, val lit: Int, val counter: String?,
        val accessibilityLabel: String, val accessibilityValue: String?, val accessibilityHint: String?, val steps: Boolean,
    )

    fun button(displays: Int?, current: Int?, names: List<String>?, desktopStreams: Boolean, virtual: Int? = null): Button {
        val n = shown(displays, current)
            ?: return Button(false, "Desktop", 0, 0, null, todaysLabel, null, null, false)
        val count = displays!!
        val onVirtual = virtual == n
        val dots = if (desktopStreams && count <= maxDots) count else 0
        return Button(onVirtual, label(count, n, virtual), dots, if (dots > 0) n else 0,
            if (desktopStreams && count > maxDots) "$n/$count" else null, "Desktop",
            if (onVirtual) "Virtual Desktop, $n of $count" else value(n, count, names),
            if (desktopStreams) "Shows the next display." else "Shows the Mac’s desktop.", desktopStreams)
    }

    fun label(displays: Int?, current: Int?, virtual: Int? = null): String {
        val n = shown(displays, current) ?: return "Desktop"
        return if (n == virtual) virtualLabel else "Desktop $n"
    }

    fun tapSendsNext(desktopStreams: Boolean, displays: Int?, current: Int?) = desktopStreams && shown(displays, current) != null

    fun value(n: Int, count: Int, names: List<String>?): String {
        val name = if (names?.size == count && n in 1..count) names[n - 1].trim() else ""
        return "Display $n of $count" + if (name.isEmpty()) "" else ", $name"
    }

    private fun shown(displays: Int?, current: Int?): Int? =
        current?.takeIf { displays != null && displays > 1 && it in 1..displays }
}
