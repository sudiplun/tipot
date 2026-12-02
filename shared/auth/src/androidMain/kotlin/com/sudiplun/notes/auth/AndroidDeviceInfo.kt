package com.sudiplun.notes.auth

import android.os.Build

/** Port of the Android branch of `getDeviceName`: `<manufacturer> <model>`. */
class AndroidDeviceInfo : DeviceInfo {
    override fun title(): String = "${Build.MANUFACTURER} ${Build.MODEL}"
}
