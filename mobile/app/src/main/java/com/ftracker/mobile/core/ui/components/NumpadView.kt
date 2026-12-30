package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ViewNumpadBinding

class NumpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private var input: String = ""
    private var onAmountChanged: ((Long) -> Unit)? = null

    init {
        ViewNumpadBinding.inflate(LayoutInflater.from(context), this)
        orientation = VERTICAL
        val keys: List<Pair<Int, Char>> = listOf(
            R.id.numpadOne to '1',
            R.id.numpadTwo to '2',
            R.id.numpadThree to '3',
            R.id.numpadFour to '4',
            R.id.numpadFive to '5',
            R.id.numpadSix to '6',
            R.id.numpadSeven to '7',
            R.id.numpadEight to '8',
            R.id.numpadNine to '9',
            R.id.numpadDecimal to '.',
            R.id.numpadZero to '0',
            R.id.numpadBackspace to '\b'
        )
        keys.forEach { (viewId: Int, key: Char) ->
            findViewById<android.view.View>(viewId).setOnClickListener { append(key) }
        }
    }

    val amountMinor: Long
        get() = NumpadInput.amountMinor(input) ?: 0L

    fun setOnAmountChangedListener(listener: ((Long) -> Unit)?): Unit {
        onAmountChanged = listener
    }

    fun setAmountMinor(amountMinor: Long): Unit {
        input = NumpadInput.fromAmountMinor(amountMinor)
        onAmountChanged?.invoke(this.amountMinor)
    }

    fun clear(): Unit {
        input = ""
        onAmountChanged?.invoke(0L)
    }

    private fun append(key: Char): Unit {
        input = NumpadInput.append(input, key)
        onAmountChanged?.invoke(amountMinor)
    }
}
