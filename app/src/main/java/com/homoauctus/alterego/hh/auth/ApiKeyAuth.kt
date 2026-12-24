package com.homoauctus.alterego.hh.auth

import com.homoauctus.alterego.hh.i18n.tr
import com.homoauctus.alterego.hh.model.ModelAuth

class ApiKeyAuth(private val key: String) : ModelAuth {
    override val baseUrl = "https://api.openai.com/v1/"
    override val unauthorizedMessage = tr("Check your API key", "API 키를 확인해 주세요")
    override suspend fun headers() = mapOf("Authorization" to "Bearer $key")
    override suspend fun onUnauthorized() = false
}
