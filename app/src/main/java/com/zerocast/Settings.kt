package com.zerocast

/** Preferences shared by the screen and the casting service. */
object Settings {
    const val FILE = "zerocast"
    const val HOST = "host"
    const val QUALITY = "quality"
    const val VOLUME = "volume"
}

enum class Quality(val maxSide: Int, val fps: Int, val bitrate: Int, val summary: String) {
    LOW(854, 30, 3_000_000, "854 px · 30 fps · 3 Mbps. Para redes débiles o equipos lentos."),
    NORMAL(1280, 60, 8_000_000, "1280 px · 60 fps · 8 Mbps. Predeterminada."),
    HIGH(1920, 60, 14_000_000, "1920 px · 60 fps · 14 Mbps. Requiere buen enlace y un equipo rápido.");

    companion object {
        fun from(name: String?) = values().firstOrNull { it.name == name } ?: NORMAL
    }
}
