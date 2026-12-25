package com.robodost.bunny

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val FILE = "robo_bunny_prefs"

    const val PROVIDER_AUTO = "auto"
    const val PROVIDER_GEMINI = "gemini"
    const val PROVIDER_OPENROUTER = "openrouter"
    const val PROVIDER_GROQ = "groq"

    private fun sp(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getProvider(ctx: Context): String = sp(ctx).getString("provider", PROVIDER_AUTO) ?: PROVIDER_AUTO
    fun setProvider(ctx: Context, value: String) = sp(ctx).edit().putString("provider", value).apply()

    fun getApiKey(ctx: Context): String = sp(ctx).getString("api_key", "")?.trim() ?: ""
    fun setApiKey(ctx: Context, value: String) = sp(ctx).edit().putString("api_key", value.trim()).apply()

    fun getModel(ctx: Context): String = sp(ctx).getString("model", "")?.trim() ?: ""
    fun setModel(ctx: Context, value: String) = sp(ctx).edit().putString("model", value.trim()).apply()

    fun getServerUrl(ctx: Context): String =
        sp(ctx).getString("server_url", "http://127.0.0.1:8000")?.trim().orEmpty()
            .ifEmpty { "http://127.0.0.1:8000" }
    fun setServerUrl(ctx: Context, value: String) =
        sp(ctx).edit().putString("server_url", value.trim().trimEnd('/')).apply()

    fun getGreeting(ctx: Context): String =
        sp(ctx).getString("greeting", "Hi dost! Main Robo Bunny hoon, bolo kya haal hai?")?.trim().orEmpty()
            .ifEmpty { "Hi dost! Bolo kya haal hai?" }
    fun setGreeting(ctx: Context, value: String) = sp(ctx).edit().putString("greeting", value.trim()).apply()

    fun getLang(ctx: Context): String = sp(ctx).getString("lang", "hi-IN") ?: "hi-IN"
    fun setLang(ctx: Context, value: String) = sp(ctx).edit().putString("lang", value).apply()

    fun getPitch(ctx: Context): Float = sp(ctx).getFloat("pitch", 1.25f)
    fun setPitch(ctx: Context, value: Float) = sp(ctx).edit().putFloat("pitch", value).apply()

    fun getAutoListen(ctx: Context): Boolean = sp(ctx).getBoolean("auto_listen", false)
    fun setAutoListen(ctx: Context, value: Boolean) = sp(ctx).edit().putBoolean("auto_listen", value).apply()

    fun defaultModelFor(provider: String): String = when (provider) {
        PROVIDER_GEMINI -> "gemini-helium"
        PROVIDER_OPENROUTER -> "google/gemini-2.0-flash-exp:free"
        PROVIDER_GROQ -> "llama-3.1-8b-instant"
        else -> ""
    }
}
