package com.srm.app

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import java.util.Locale

/** Языки приложения. Выбор хранится в настройках; пока не выбран, берётся язык телефона (если нет в списке, то русский). */
object Loc {
    class Lang(val code: String, val short: String, val name: String)

    val LANGS = listOf(
        Lang("ru", "RU", "Русский"),
        Lang("en", "EN", "English"),
        Lang("zh", "中文", "中文"),
        Lang("de", "DE", "Deutsch"),
        Lang("fr", "FR", "Français"),
    )

    private const val PREFS = "srm_lang"
    private const val KEY = "code"

    lateinit var ctx: Context
        private set
    var code: String = "ru"
        private set

    val current: Lang get() = LANGS.first { it.code == code }

    private fun pick(base: Context): String {
        val saved = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        if (saved != null && LANGS.any { it.code == saved }) return saved
        val phone = Locale.getDefault().language
        return if (LANGS.any { it.code == phone }) phone else "ru"
    }

    /** Оборачивает контекст в выбранную локаль и запоминает его для S(). Вызывается из Application и Activity. */
    fun wrap(base: Context, global: Boolean = true): Context {
        code = pick(base)
        val loc = Locale(code)
        Locale.setDefault(loc)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        val wrapped = base.createConfigurationContext(cfg)
        if (global) ctx = wrapped
        return wrapped
    }

    /** Сохраняет выбор и перезапускает приложение (тексты собираются при запуске). */
    fun change(context: Context, newCode: String) {
        if (newCode == code) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, newCode).commit()
        val app = context.applicationContext
        val intent = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        app.startActivity(intent)
        android.os.Process.killProcess(android.os.Process.myPid())
    }
}

/** Строка из ресурсов на выбранном языке. */
fun S(@StringRes id: Int, vararg args: Any): String =
    if (args.isEmpty()) Loc.ctx.getString(id) else Loc.ctx.getString(id, *args)
