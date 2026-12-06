package com.sudiplun.notes.auth

import java.net.InetAddress

class JvmDeviceInfo : DeviceInfo {
    override fun title(): String {
        val host =
            runCatching { InetAddress.getLocalHost().hostName }.getOrNull()
                ?: System.getProperty("os.name")
                ?: return "Unknown Device"
        return "Linux $host"
    }
}
