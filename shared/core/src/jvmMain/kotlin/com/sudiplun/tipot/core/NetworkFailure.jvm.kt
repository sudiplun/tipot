package com.sudiplun.tipot.core

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

actual fun isNetworkFailure(error: Throwable): Boolean {
    var current: Throwable? = error
    while (current != null) {
        when (current) {
            is UnknownHostException,
            is ConnectException,
            is SocketTimeoutException,
            is IOException -> return true
        }
        if (current::class.simpleName.orEmpty().contains("HttpRequestException")) return true
        current = current.cause
    }
    return false
}
