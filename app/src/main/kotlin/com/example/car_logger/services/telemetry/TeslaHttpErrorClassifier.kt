package com.example.car_logger.services.telemetry

internal sealed interface TeslaAuthErrorOutcome {
    data class Unauthorized(val message: String) : TeslaAuthErrorOutcome
    data class MissingScope(val message: String) : TeslaAuthErrorOutcome
    data class Forbidden(val detail: String?) : TeslaAuthErrorOutcome
}

internal fun classifyTeslaAuthError(
    code: Int,
    body: String,
    unauthorizedWithDetail: (String) -> String,
    unauthorizedNoDetail: String,
    missingScopeMessage: String
): TeslaAuthErrorOutcome? = when (code) {
    401 -> {
        val detail = TeslaAuthClient.parseTeslaErrorDetail(body)
        val msg = detail?.let(unauthorizedWithDetail) ?: unauthorizedNoDetail
        TeslaAuthErrorOutcome.Unauthorized(msg)
    }
    403 -> {
        val detail = TeslaAuthClient.parseTeslaErrorDetail(body)
        if (TeslaAuthClient.isTeslaScopeError(403, detail)) {
            TeslaAuthErrorOutcome.MissingScope(missingScopeMessage)
        } else {
            TeslaAuthErrorOutcome.Forbidden(detail)
        }
    }
    else -> null
}
