package com.candlr.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter

object ICalendar {
    private fun escape(value: String) = value.replace("\\","\\\\").replace(";","\\;").replace(",","\\,").replace("\r\n","\n").replace("\r","\n").replace("\n","\\n")
    private fun fold(value: String): String {
        val out=StringBuilder();var size=0
        value.codePoints().toArray().forEach {point->val text=String(Character.toChars(point));val width=text.toByteArray().size
            if(size+width>75) {out.append("\r\n ");size=1};out.append(text);size+=width
        }
        return out.toString()
    }
    fun export(snapshot: Snapshot, scope: String="local"): String {
        val lines=mutableListOf("BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//Candlr//Android//EN","CALSCALE:GREGORIAN","METHOD:PUBLISH")
        val format=DateTimeFormatter.BASIC_ISO_DATE
        snapshot.people.forEach {p->p.events.forEach {e->
            val start=LocalDate.of(if(e.yearKnown) e.year ?: 2000 else 2000,e.month,e.day)
            val frequency=mapOf("day" to "DAILY","week" to "WEEKLY","month" to "MONTHLY","year" to "YEARLY")[e.type.unit]!!
            var rule="FREQ=$frequency"+if(e.type.interval>1) ";INTERVAL=${e.type.interval}" else ""
            if(e.type.unit=="month" && e.day>28) rule+=";BYMONTHDAY=${e.day},-1;BYSETPOS=1"
            else if(e.type.unit=="year" && e.month==2 && e.day==29) rule+=";BYMONTH=2;BYMONTHDAY=28,29;BYSETPOS=-1"
            lines.addAll(listOf("BEGIN:VEVENT","UID:candlr-$scope-event-${e.id}@candlr","DTSTAMP:"+DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.now()),
                "DTSTART;VALUE=DATE:${format.format(start)}","DTEND;VALUE=DATE:${format.format(start.plusDays(1))}","RRULE:$rule","SUMMARY:${escape(p.name+"'s "+e.type.name)}"))
            p.address?.let {lines.add("LOCATION:${escape(it)}")};e.notes?.let {lines.add("DESCRIPTION:${escape(it)}")}
            lines.add("END:VEVENT")
        }}
        lines.add("END:VCALENDAR");return lines.joinToString("\r\n",postfix="\r\n",transform=::fold)
    }
}
