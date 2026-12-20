package com.candlr.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.temporal.ChronoUnit

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

@Serializable
data class EventType(val id: Int, val name: String, @SerialName("is_default") val isDefault: Boolean = false, val interval: Int = 1, val unit: String = "year") {
    val needsYear get() = !(interval == 1 && unit in listOf("month", "year"))
}
@Serializable
data class Event(val id: Int = 0, @SerialName("event_type") val type: EventType, val month: Int, val day: Int, val year: Int? = null,
    @SerialName("year_known") val yearKnown: Boolean = year != null, val notes: String? = null, val notify: Boolean = true,
    @SerialName("days_until") val serverDaysUntil: Int = 0, @SerialName("days_since") val serverDaysSince: Int = 0) {
    fun next(today: LocalDate = LocalDate.now()) = Calendar.next(this, today)
    fun days(today: LocalDate) = ChronoUnit.DAYS.between(today, next(today)).toInt()
    fun validate() {
        require(type.interval in 1..1000 && type.unit in listOf("day", "week", "month", "year")) { "Invalid recurrence" }
        require(!type.needsYear || (yearKnown && year != null)) { "This recurrence needs a full start date, including the year" }
        require(year == null || year in 1..2100) { "Year must be between 1 and 2100" }
        LocalDate.of(if (yearKnown) year ?: 2000 else 2000, month, day)
        require((notes?.length ?: 0) <= 10000) { "Notes are too long" }
    }
}
@Serializable
data class Person(val id: Int = 0, val name: String, val address: String? = null, @SerialName("image_url") val imageUrl: String? = null,
    val source: String? = null, val events: List<Event> = emptyList())
@Serializable
data class Snapshot(val people: List<Person> = emptyList(), val types: List<EventType> = listOf(EventType(1,"Birthday",true),EventType(2,"Anniversary",true)), val nextId: Int = 3)

object Calendar {
    private fun date(year: Int, month: Int, day: Int) = LocalDate.of(year, month, minOf(day, java.time.YearMonth.of(year, month).lengthOfMonth()))
    private fun nth(e: Event, k: Long): LocalDate {
        val start = date(e.year!!, e.month, e.day)
        val delta = e.type.interval.toLong() * k
        return when(e.type.unit) {
            "day" -> start.plusDays(delta)
            "week" -> start.plusWeeks(delta)
            "month" -> java.time.YearMonth.from(start).plusMonths(delta).let { date(it.year,it.monthValue,e.day) }
            else -> date(start.year + delta.toInt(), e.month,e.day)
        }
    }
    fun next(e: Event, today: LocalDate): LocalDate {
        if(e.yearKnown && e.year != null && e.type.needsYear) {
            val start = date(e.year,e.month,e.day)
            if(today <= start) return start
            var k = when(e.type.unit) {
                "day", "week" -> {
                    val period = e.type.interval.toLong() * if(e.type.unit == "week") 7 else 1
                    (ChronoUnit.DAYS.between(start,today) + period - 1) / period
                }
                "month" -> maxOf(0L, ((today.year-e.year)*12L+today.monthValue-e.month)/e.type.interval-1)
                else -> maxOf(0L,(today.year-e.year).toLong()/e.type.interval-1)
            }
            while(nth(e,k) < today) k++
            return nth(e,k)
        }
        if(e.type.unit == "month") {
            val current = date(today.year,today.monthValue,e.day)
            return if(current >= today) current else java.time.YearMonth.from(today).plusMonths(1).let { date(it.year,it.monthValue,e.day) }
        }
        val current = date(today.year,e.month,e.day)
        return if(current >= today) current else date(today.year+1,e.month,e.day)
    }
    fun previous(e: Event,today: LocalDate): LocalDate? {
        if(e.yearKnown && e.year!=null && e.type.needsYear) {
            val start=date(e.year,e.month,e.day)
            if(today<start) return null
            var k=when(e.type.unit) {
                "day"->ChronoUnit.DAYS.between(start,today)/e.type.interval
                "week"->ChronoUnit.DAYS.between(start,today)/(7L*e.type.interval)
                "month"->((today.year-e.year)*12L+today.monthValue-e.month)/e.type.interval
                else->(today.year-e.year).toLong()/e.type.interval
            }
            while(k>0 && nth(e,k)>today) k--
            return nth(e,k)
        }
        if(e.type.unit=="month") {
            val current=date(today.year,today.monthValue,e.day)
            return if(current<=today) current else java.time.YearMonth.from(today).minusMonths(1).let {date(it.year,it.monthValue,e.day)}
        }
        val current=date(today.year,e.month,e.day)
        return if(current<=today) current else date(today.year-1,e.month,e.day)
    }
    fun daysSince(e: Event,today: LocalDate) = previous(e,today)?.let {ChronoUnit.DAYS.between(it,today).toInt()} ?: 100000
    fun occurs(e: Event, day: LocalDate) = next(e,day) == day
    /** A milestone as numbers, so each app can word it in its own language. */
    data class Milestone(val count: Long, val unit: String, val turns: Boolean)
    fun milestone(e: Event, occurrence: LocalDate): String = milestoneParts(e,occurrence)?.let {
        if(it.turns) "Turns ${it.count}" else "${it.count} ${it.unit}${if(it.count==1L) "" else "s"}"
    } ?: ""
    fun milestoneParts(e: Event, occurrence: LocalDate): Milestone? {
        if(!e.yearKnown || e.year == null) return null
        val count = when(e.type.unit) {
            "day" -> ChronoUnit.DAYS.between(LocalDate.of(e.year,e.month,e.day), occurrence)
            "week" -> ChronoUnit.DAYS.between(LocalDate.of(e.year,e.month,e.day), occurrence)/7
            "month" -> (occurrence.year-e.year)*12L+occurrence.monthValue-e.month
            else -> (occurrence.year-e.year).toLong()
        }
        if(count<0 || (e.type.unit!="year" && count==0L)) return null
        val name=java.text.Normalizer.normalize(e.type.name.trim(),java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"),"").lowercase()
        return Milestone(count,e.type.unit,name in listOf("birthday","aniversario","aniversario de nascimento","cumpleanos","geburtstag") && e.type.unit == "year")
    }
}
