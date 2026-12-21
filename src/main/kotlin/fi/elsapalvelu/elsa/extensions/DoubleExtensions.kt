package fi.elsapalvelu.elsa.extensions

import java.time.Period
import kotlin.math.roundToInt

private const val DAYS_IN_YEAR = 365
private const val MONTHS_IN_YEAR = 12
private const val DAYS_IN_MONTH = 30.5

fun Double.toYears(): Int {
    return (this / DAYS_IN_YEAR).toInt()
}

fun Double.toMonths(): Int {
    return this.toMonthsDouble().toInt()
}

fun Double.toMonthsDouble(): Double {
    return (this % DAYS_IN_YEAR) / DAYS_IN_YEAR * MONTHS_IN_YEAR
}

fun Double.toRoundedPeriod(): Period {
    // Keep the conversion in sync with $duration in frontend/src/plugins/date.ts.
    val years = this / DAYS_IN_YEAR
    val wholeYears = years.toInt()
    val months = (years - wholeYears) * MONTHS_IN_YEAR
    val wholeMonths = months.toInt()
    val days = (months - wholeMonths) * DAYS_IN_MONTH
    return Period.of(wholeYears, wholeMonths, days.roundToInt())
}

