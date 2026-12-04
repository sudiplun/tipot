package com.sudiplun.notes.auth

import android.os.Build

class AndroidDeviceInfo : DeviceInfo {
    override fun title(): String = "${Build.MANUFACTURER} ${Build.MODEL}"
}
