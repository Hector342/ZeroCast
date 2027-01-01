package com.zerocast

/** Preferences shared by the screen and the casting service. */
object Settings {
    const val FILE = "zerocast"
    const val HOST = "host"
    const val QUALITY = "quality"
    const val VOLUME = "volume"
    const val PHONE_BUTTONS = "phone_buttons"
}

enum class Quality(val maxSide: Int, val fps: Int, val bitrate: Int, val summary: String) {
    LOW(854, 30, 3_000_000, "854 px · 30 fps · 3 Mbps. Para redes débiles o equipos lentos."),
    NORMAL(1280, 60, 8_000_000, "1280 px · 60 fps · 8 Mbps. Predeterminada."),
    HIGH(1920, 60, 14_000_000, "1920 px · 60 fps · 14 Mbps. Requiere buen enlace y un equipo rápido."),
    FLUID(1280, 120, 12_000_000, "1280 px · 120 fps · 12 Mbps. La más fluida; la pantalla debe ser de 90 o 120 Hz."),
    ULTRA(2560, 60, 24_000_000, "2560 px · 60 fps · 24 Mbps. Más nitidez; puede aumentar el retraso.");

    companion object {
        fun from(name: String?) = values().firstOrNull { it.name == name } ?: NORMAL
    }
}
