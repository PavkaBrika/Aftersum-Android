package com.breckneck.debtbook.core.ui.components

import java.text.Normalizer
import java.util.Locale

internal fun String.normalizePickerSearch(): String =
    Normalizer.normalize(trim().lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFD).replace(combiningMarks, "")

private val combiningMarks = Regex("\\p{M}+")
