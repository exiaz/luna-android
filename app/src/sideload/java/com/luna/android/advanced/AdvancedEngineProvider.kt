package com.luna.android.advanced

import android.content.Context

object AdvancedEngineProvider {
    fun create(context: Context): AdvancedEngine = YtDlpEngine(context.applicationContext)
}
