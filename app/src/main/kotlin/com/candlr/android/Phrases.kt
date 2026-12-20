package com.candlr.android

import com.candlr.core.Calendar
import com.candlr.core.Event
import java.time.LocalDate

/** Counts and dates worded in the chosen language. The English patterns are the keys in the language tables. */
fun daysAhead(days: Int) = when(days) { 0->tr("Today"); 1->tr("Tomorrow"); else->trf("In {n} days","n" to days) }
fun daysAgo(days: Int) = if(days==1) tr("Yesterday") else trf("{n} days ago","n" to days)

fun unitCount(count: Long, unit: String): String = when(unit) {
    "day"->if(count==1L) tr("1 day") else trf("{n} days","n" to count)
    "week"->if(count==1L) tr("1 week") else trf("{n} weeks","n" to count)
    "month"->if(count==1L) tr("1 month") else trf("{n} months","n" to count)
    else->if(count==1L) tr("1 year") else trf("{n} years","n" to count)
}

/** "Every year", "Every 3 weeks". */
fun everyUnit(interval: Int, unit: String): String = when(unit) {
    "day"->if(interval==1) tr("Every day") else trf("Every {n} days","n" to interval)
    "week"->if(interval==1) tr("Every week") else trf("Every {n} weeks","n" to interval)
    "month"->if(interval==1) tr("Every month") else trf("Every {n} months","n" to interval)
    else->if(interval==1) tr("Every year") else trf("Every {n} years","n" to interval)
}

/** "Turns 30" for birthdays, otherwise the elapsed time ("2 years"). Empty when the year is unknown. */
fun milestoneText(e: Event, occurrence: LocalDate): String = Calendar.milestoneParts(e,occurrence)?.let {
    if(it.turns) trf("Turns {n}","n" to it.count) else unitCount(it.count,it.unit)
} ?: ""

/** [milestoneText] with its number marked, for on-screen text only (never notifications). */
fun milestoneMarked(e: Event, occurrence: LocalDate): String = accentNumber(milestoneText(e,occurrence))
