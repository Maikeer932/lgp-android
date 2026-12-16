package com.liuguang.player.data

object EmbyAuthHeader {
    const val CLIENT_NAME = "LiuguangPlayer"

    fun build(
        device: String,
        deviceId: String,
        version: String,
        token: String? = null,
    ): String {
        val safeDevice = sanitize(device.ifBlank { "Android" })
        val safeDeviceId = sanitize(deviceId)
        val safeVersion = sanitize(version.ifBlank { "0.1.0" })
        val base =
            """MediaBrowser Client="$CLIENT_NAME", Device="$safeDevice", DeviceId="$safeDeviceId", Version="$safeVersion""""
        val trimmedToken = token?.trim().orEmpty()
        return if (trimmedToken.isNotEmpty()) {
            """$base, Token="${sanitize(trimmedToken)}""""
        } else {
            base
        }
    }

    private fun sanitize(value: String): String =
        value.replace("\"", "").replace("\r", "").replace("\n", "").trim()
}
