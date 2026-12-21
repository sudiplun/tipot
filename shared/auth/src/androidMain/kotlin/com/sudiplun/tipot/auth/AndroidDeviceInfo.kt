package com.sudiplun.tipot.auth

import android.os.Build

class AndroidDeviceInfo : DeviceInfo {
    override fun title(): String = "${Build.MANUFACTURER} ${Build.MODEL}"
}
