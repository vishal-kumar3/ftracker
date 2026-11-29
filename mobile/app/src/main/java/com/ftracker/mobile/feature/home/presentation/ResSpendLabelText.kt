package com.ftracker.mobile.feature.home.presentation

import android.content.res.Resources
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.insights.domain.SpendLabelText

class ResSpendLabelText(private val resources: Resources) : SpendLabelText {
    override fun lastDays(days: Int): String =
        resources.getQuantityString(R.plurals.spend_label_last_days, days, days)

    override fun previousDays(days: Int): String =
        resources.getQuantityString(R.plurals.spend_label_previous_days, days, days)

    override fun averageMonths(count: Int): String =
        resources.getQuantityString(R.plurals.spend_label_average_months, count, count)

    override fun averagePeriods(count: Int): String =
        resources.getQuantityString(R.plurals.spend_label_average_periods, count, count)
}
