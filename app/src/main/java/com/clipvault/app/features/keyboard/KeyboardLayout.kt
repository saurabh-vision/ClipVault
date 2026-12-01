package com.clipvault.app.features.keyboard

/**
 * Standard English QWERTY keyboard layout definition.
 *
 * 100% pure Kotlin with zero Android framework imports.
 * Provides multi-layer definitions (Letters, Symbols 1, Symbols 2, Phone/Number keypad)
 * with field-aware bottom row adaptations (Email, URI).
 */
object EnglishQwertyLayout {

    val NUMBER_ROW = KeyRow(
        listOf(
            KeySpec("1"),
            KeySpec("2"),
            KeySpec("3"),
            KeySpec("4"),
            KeySpec("5"),
            KeySpec("6"),
            KeySpec("7"),
            KeySpec("8"),
            KeySpec("9"),
            KeySpec("0", longPressAlternates = listOf("°")),
        ),
    )

    fun createLayout(
        inputContext: KeyboardInputContext,
        includeNumberRow: Boolean = false,
    ): KeyboardLayout = createLayout(
        isEmail = inputContext.isEmailField,
        isUri = inputContext.isUriField,
        includeNumberRow = includeNumberRow,
    )

    fun createLayout(
        isEmail: Boolean = false,
        isUri: Boolean = false,
        includeNumberRow: Boolean = false,
    ): KeyboardLayout {
        return KeyboardLayout(
            lettersLayer = createLettersLayer(isEmail, isUri),
            symbolsLayer1 = createSymbols1Layer(isEmail, isUri),
            symbolsLayer2 = createSymbols2Layer(isEmail, isUri),
            numberRow = if (includeNumberRow) NUMBER_ROW else null,
            phoneLayer = createPhoneLayer(),
        )
    }

    private fun createLettersLayer(isEmail: Boolean, isUri: Boolean): KeyLayer {
        val row1 = KeyRow(
            listOf(
                KeySpec("q"),
                KeySpec("w"),
                KeySpec("e", longPressAlternates = listOf("è", "é", "ê", "ë", "ē")),
                KeySpec("r"),
                KeySpec("t"),
                KeySpec("y", longPressAlternates = listOf("ÿ")),
                KeySpec("u", longPressAlternates = listOf("ù", "ú", "û", "ü", "ū")),
                KeySpec("i", longPressAlternates = listOf("ì", "í", "î", "ï", "ī")),
                KeySpec("o", longPressAlternates = listOf("ò", "ó", "ô", "ö", "õ", "œ", "ø")),
                KeySpec("p"),
            ),
        )

        val row2 = KeyRow(
            listOf(
                KeySpec("a", longPressAlternates = listOf("à", "á", "â", "ä", "æ", "ã", "å")),
                KeySpec("s", longPressAlternates = listOf("ß", "ś", "š")),
                KeySpec("d"),
                KeySpec("f"),
                KeySpec("g"),
                KeySpec("h"),
                KeySpec("j"),
                KeySpec("k"),
                KeySpec("l"),
            ),
        )

        val row3 = KeyRow(
            listOf(
                KeySpec(
                    label = "⇧",
                    output = "",
                    type = KeyType.SHIFT,
                    weight = 1.4f,
                    contentDescription = "Shift",
                ),
                KeySpec("z"),
                KeySpec("x"),
                KeySpec("c", longPressAlternates = listOf("ç")),
                KeySpec("v"),
                KeySpec("b"),
                KeySpec("n", longPressAlternates = listOf("ñ")),
                KeySpec("m"),
                KeySpec(
                    label = "⌫",
                    output = "",
                    type = KeyType.BACKSPACE,
                    weight = 1.4f,
                    contentDescription = "Backspace",
                ),
            ),
        )

        val row4 = createBottomRow(
            symbolLabel = "?123",
            targetLayer = KeyType.LAYER_SWITCH,
            isEmail = isEmail,
            isUri = isUri,
        )

        return KeyLayer(listOf(row1, row2, row3, row4))
    }

    private fun createSymbols1Layer(isEmail: Boolean, isUri: Boolean): KeyLayer {
        val row1 = NUMBER_ROW

        val row2 = KeyRow(
            listOf(
                KeySpec("@"),
                KeySpec("#"),
                KeySpec("$", longPressAlternates = listOf("€", "£", "¥", "₹", "¢")),
                KeySpec("%"),
                KeySpec("&"),
                KeySpec("-"),
                KeySpec("+"),
                KeySpec("("),
                KeySpec(")"),
                KeySpec("/"),
            ),
        )

        val row3 = KeyRow(
            listOf(
                KeySpec(
                    label = "=\\<",
                    output = "",
                    type = KeyType.LAYER_SWITCH,
                    weight = 1.4f,
                    contentDescription = "More symbols",
                ),
                KeySpec("*"),
                KeySpec("\""),
                KeySpec("'"),
                KeySpec(":"),
                KeySpec(";"),
                KeySpec("!"),
                KeySpec("?"),
                KeySpec(
                    label = "⌫",
                    output = "",
                    type = KeyType.BACKSPACE,
                    weight = 1.4f,
                    contentDescription = "Backspace",
                ),
            ),
        )

        val row4 = createBottomRow(
            symbolLabel = "ABC",
            targetLayer = KeyType.LAYER_SWITCH,
            isEmail = isEmail,
            isUri = isUri,
        )

        return KeyLayer(listOf(row1, row2, row3, row4))
    }

    private fun createSymbols2Layer(isEmail: Boolean, isUri: Boolean): KeyLayer {
        val row1 = KeyRow(
            listOf(
                KeySpec("~"),
                KeySpec("`"),
                KeySpec("|"),
                KeySpec("^"),
                KeySpec("="),
                KeySpec("{"),
                KeySpec("}"),
                KeySpec("["),
                KeySpec("]"),
                KeySpec("\\"),
            ),
        )

        val row2 = KeyRow(
            listOf(
                KeySpec("<"),
                KeySpec(">"),
                KeySpec("€"),
                KeySpec("£"),
                KeySpec("¥"),
                KeySpec("•"),
                KeySpec("_"),
                KeySpec("¢"),
                KeySpec("§"),
                KeySpec("°"),
            ),
        )

        val row3 = KeyRow(
            listOf(
                KeySpec(
                    label = "?123",
                    output = "",
                    type = KeyType.LAYER_SWITCH,
                    weight = 1.4f,
                    contentDescription = "Symbols",
                ),
                KeySpec("©"),
                KeySpec("®"),
                KeySpec("™"),
                KeySpec("¿"),
                KeySpec("¡"),
                KeySpec("«"),
                KeySpec("»"),
                KeySpec(
                    label = "⌫",
                    output = "",
                    type = KeyType.BACKSPACE,
                    weight = 1.4f,
                    contentDescription = "Backspace",
                ),
            ),
        )

        val row4 = createBottomRow(
            symbolLabel = "ABC",
            targetLayer = KeyType.LAYER_SWITCH,
            isEmail = isEmail,
            isUri = isUri,
        )

        return KeyLayer(listOf(row1, row2, row3, row4))
    }

    private fun createBottomRow(
        symbolLabel: String,
        targetLayer: KeyType,
        isEmail: Boolean,
        isUri: Boolean,
    ): KeyRow {
        val leftKey = when {
            isEmail -> KeySpec("@", weight = 1.0f)
            isUri -> KeySpec("/", weight = 1.0f)
            else -> KeySpec(",", weight = 1.0f)
        }

        val rightKey = when {
            isUri -> KeySpec(".com", weight = 1.3f)
            else -> KeySpec(
                label = ".",
                output = ".",
                weight = 1.0f,
                longPressAlternates = listOf(",", "?", "!", "'", "\"", "-", ":", ";"),
            )
        }

        val spaceWeight = if (isUri) 3.9f else 4.2f

        return KeyRow(
            listOf(
                KeySpec(
                    label = symbolLabel,
                    output = "",
                    type = targetLayer,
                    weight = 1.4f,
                    contentDescription = if (symbolLabel == "ABC") "Letters" else "Symbols",
                ),
                leftKey,
                KeySpec(
                    label = "🌐",
                    output = "",
                    type = KeyType.LANGUAGE_SWITCH,
                    weight = 1.0f,
                    contentDescription = "Switch keyboard",
                ),
                KeySpec(
                    label = " ",
                    output = " ",
                    type = KeyType.SPACE,
                    weight = spaceWeight,
                    contentDescription = "Space",
                ),
                rightKey,
                KeySpec(
                    label = "↵",
                    output = "",
                    type = KeyType.ENTER,
                    weight = 1.4f,
                    contentDescription = "Enter",
                ),
            ),
        )
    }

    fun createPhoneLayer(): KeyLayer {
        val row1 = KeyRow(
            listOf(
                KeySpec("1", weight = 1f),
                KeySpec("2", weight = 1f),
                KeySpec("3", weight = 1f),
                KeySpec(
                    label = "⌫",
                    output = "",
                    type = KeyType.BACKSPACE,
                    weight = 1f,
                    contentDescription = "Backspace",
                ),
            ),
        )

        val row2 = KeyRow(
            listOf(
                KeySpec("4", weight = 1f),
                KeySpec("5", weight = 1f),
                KeySpec("6", weight = 1f),
                KeySpec("-", weight = 1f),
            ),
        )

        val row3 = KeyRow(
            listOf(
                KeySpec("7", weight = 1f),
                KeySpec("8", weight = 1f),
                KeySpec("9", weight = 1f),
                KeySpec("+", weight = 1f),
            ),
        )

        val row4 = KeyRow(
            listOf(
                KeySpec("*", weight = 1f),
                KeySpec("0", weight = 1f),
                KeySpec("#", weight = 1f),
                KeySpec(
                    label = "↵",
                    output = "",
                    type = KeyType.ENTER,
                    weight = 1f,
                    contentDescription = "Enter",
                ),
            ),
        )

        return KeyLayer(listOf(row1, row2, row3, row4))
    }
}

