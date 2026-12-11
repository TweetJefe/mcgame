package org.mobachess.auth

import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.utils.Clipboard

internal enum class AccountInputRules(val limit: Int, val hint: String) {
    USERNAME(32, "Для имени используйте английские буквы A-Z, a-z, цифры и знак _. Переключите раскладку на EN."),
    PASSWORD(128, "Для пароля используйте английские буквы, цифры, пробелы и символы английской раскладки (ASCII). Переключите раскладку на EN."),
    RECOVERY_KEY(43, "В ключе допустимы только английские буквы, цифры, знаки _ и -."),
    PLAYTEST(80, "Вставьте персональный ключ или код входа из Telegram-бота.");

    fun accepts(character: Char): Boolean = when (this) {
        USERNAME -> character in 'A'..'Z' || character in 'a'..'z' || character in '0'..'9' || character == '_'
        PASSWORD -> character in ' '..'~'
        RECOVERY_KEY -> USERNAME.accepts(character) || character == '-'
        PLAYTEST -> USERNAME.accepts(character) || character == '-' || character == ' '
    }

    fun accepts(text: String): Boolean = text.all(::accepts)
}

/** Проверяет вставку целиком до того, как TextField отфильтрует или укоротит её. */
internal class AccountTextField(
    skin: Skin,
    inputRules: AccountInputRules,
    onRejected: (String) -> Unit,
) : TextField("", skin) {
    // Конструктор TextField вызывает setText до инициализации полей наследника.
    private var rules: AccountInputRules? = null
    private var reject: ((String) -> Unit)? = null

    init {
        rules = inputRules
        reject = onRejected
        maxLength = inputRules.limit
        setOnlyFontChars(false)
        setTextFieldFilter { _, character ->
            inputRules.accepts(character).also { accepted -> if (!accepted) onRejected(inputRules.hint) }
        }
        val systemClipboard = com.badlogic.gdx.Gdx.app.clipboard
        setClipboard(object : Clipboard {
            override fun hasContents(): Boolean = systemClipboard.hasContents()
            override fun getContents(): String? {
                val content = systemClipboard.contents ?: return null
                return if (acceptsInsertion(content, text.length - selection.length)) content else null
            }
            override fun setContents(content: String) { systemClipboard.contents = content }
        })
    }

    override fun setText(value: String?) {
        if (acceptsInsertion(value.orEmpty(), 0)) super.setText(value)
    }

    override fun appendText(value: String?) {
        if (acceptsInsertion(value.orEmpty(), text.length)) super.appendText(value)
    }

    private fun acceptsInsertion(value: String, retainedLength: Int): Boolean {
        val inputRules = rules ?: return true
        val message = when {
            !inputRules.accepts(value) -> "Вставка отменена целиком. ${inputRules.hint}"
            retainedLength + value.length > inputRules.limit ->
                "Вставка отменена целиком: максимум ${inputRules.limit} символов в поле."
            else -> return true
        }
        reject?.invoke(message)
        return false
    }
}
