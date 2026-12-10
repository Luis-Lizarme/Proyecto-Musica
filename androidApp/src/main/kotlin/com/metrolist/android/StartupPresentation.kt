package com.metrolist.android

internal class StartupPresentation {
    var contentLaidOut = false

    fun keepSplash(
        startupReady: Boolean,
        recovering: Boolean,
        restoringBackup: Boolean,
    ): Boolean = !recovering && !restoringBackup && (!startupReady || !contentLaidOut)
}
