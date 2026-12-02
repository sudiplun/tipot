package com.sudiplun.notes.auth

import java.net.InetAddress

/**
 * Port of the Linux branch of `getDeviceName`: `Linux <name>`.
 *
 * The Flutter app uses `device_info_plus`; the JVM equivalent is the host
 * name, with `os.name` as the fallback when the lookup fails.
 */
class JvmDeviceInfo : DeviceInfo {
    override fun title(): String {
        val host = runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
            ?: System.getProperty("os.name")
            ?: return "Unknown Device"
        return "Linux $host"
    }
}
