package com.luna.android.mornye

import android.content.Context

object MornyeEngineProvider {
    fun create(
        context: Context,
        onInboundLinkRequest: suspend (op: String, method: String, argsJson: String) -> Pair<Int, String> = { _, _, _ ->
            404 to """{"error":"not_found"}"""
        },
    ): MornyeEngine = MornyeSidecarEngine(context.applicationContext, onInboundLinkRequest)
}
