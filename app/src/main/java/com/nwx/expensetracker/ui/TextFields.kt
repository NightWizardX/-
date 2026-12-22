package com.nwx.expensetracker.ui

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.then
import com.nwx.expensetracker.data.Money

/**
 * What a money field keeps while typing: digits (Thai ones become 0-9) and one '.', at most 2
 * decimals and 12 characters. Null rejects the edit, so the field keeps its previous text.
 */
internal fun moneyInput(input: String): String? {
    val cleaned = Money.plainDigits(input).filter { it in '0'..'9' || it == '.' }
    val parts = cleaned.split('.')
    return if (parts.size <= 2 && (parts.getOrNull(1)?.length ?: 0) <= 2 && cleaned.length <= 12) cleaned else null
}

/** Lets a text field take only what [moneyInput] allows. */
internal val MoneyInput: InputTransformation =
    InputTransformation.byValue { current, proposed -> moneyInput(proposed.toString()) ?: current }

/** Lets a text field hold [max] characters: the end of what is typed or pasted too much is left out. */
internal fun atMost(max: Int): InputTransformation = InputTransformation.maxLengthTrim(max).then(NoHalfEmoji)

/** Leaving out the end of a pasted text can cut an emoji in two; the half that stays goes too. */
private object NoHalfEmoji : InputTransformation {
    override fun TextFieldBuffer.transformInput() {
        var i = 0
        while (i < length) {
            val c = charAt(i)
            when {
                c.isHighSurrogate() && i + 1 < length && charAt(i + 1).isLowSurrogate() -> i += 2
                c.isSurrogate() -> delete(i, i + 1)
                else -> i++
            }
        }
    }
}
