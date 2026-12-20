package com.candlr.core
import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class CalendarTest {
    @Test fun matchesPythonCalendarFixtures() {
        val stream=javaClass.getResourceAsStream("/calendar.tsv")!!
        stream.bufferedReader().useLines { lines->lines.forEach {line->
            val p=line.split('\t')
            val type=EventType(1,"Custom",interval=p[3].toInt(),unit=p[4])
            val e=Event(type=type,month=p[0].toInt(),day=p[1].toInt(),year=p[2].toIntOrNull())
            assertEquals(line,LocalDate.parse(p[6]),e.next(LocalDate.parse(p[5])))
            assertEquals(line,p[7].takeIf {it.isNotEmpty()}?.let(LocalDate::parse),Calendar.previous(e,LocalDate.parse(p[5])))
        } }
    }
    @Test fun jsonRoundTripPreservesDatesAddressAndCadence() {
        val type=EventType(1,"Water plants",interval=3,unit="day")
        val p=Person(2,"Alex","A street",events=listOf(Event(3,type,1,3,2025,notes="**hi**",notify=false)))
        val snapshot=Snapshot(listOf(p),listOf(type),4)
        val first=Transfers.merge(Snapshot(),Transfers.export(snapshot))
        assertEquals(1,first.people);assertEquals(1,first.events)
        assertEquals("A street",first.snapshot.people.single().address)
        assertEquals(3,first.snapshot.people.single().events.single().type.interval)
        assertFalse(first.snapshot.people.single().events.single().notify)
        val second=Transfers.merge(first.snapshot,Transfers.export(snapshot))
        assertEquals(0,second.people);assertEquals(0,second.events);assertEquals(1,second.skipped)
    }
    @Test fun invalidDatesAndMissingAnchorAreRejected() {
        for(e in listOf(Event(type=EventType(1,"Birthday"),month=2,day=30),Event(type=EventType(1,"Every two years",interval=2),month=1,day=1))) {
            assertThrows(Exception::class.java) {e.validate()}
        }
        Event(type=EventType(1,"Birthday"),month=2,day=29).validate()
    }
    @Test fun csvHandlesBomQuotedNewlinesDuplicatesAndInvalidRows() {
        val csv="\uFEFFname,type,month,day,year,notes,notify,address\r\n\"Alex, A\",Birthday,2,29,,\"Line one\nLine two\",false,Street\r\nBad,Birthday,2,30,,,,\r\n\"alex, a\",Birthday,2,29,,,,\r\n"
        val result=Transfers.merge(Snapshot(),csv)
        assertEquals(1,result.people);assertEquals(1,result.events);assertEquals(1,result.invalid);assertEquals(1,result.skipped)
        assertEquals("Line one\nLine two",result.snapshot.people.single().events.single().notes)
        assertFalse(result.snapshot.people.single().events.single().notify)
    }
    @Test fun appleVcardsPreserveUnknownYearsAndBothDateTypes() {
        val vcf="BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Alex\r\nBDAY:16040229\r\nitem1.X-ANNIVERSARY:2010-03-04\r\nEND:VCARD\r\n"
        val result=Transfers.merge(Snapshot(),vcf)
        assertEquals(1,result.people);assertEquals(2,result.events)
        assertNull(result.snapshot.people.single().events.first().year)
        assertEquals(2010,result.snapshot.people.single().events.last().year)
    }
    @Test fun calendarExportEscapesTextAndClampsLeapDays() {
        val e=Event(4,EventType(1,"Birthday"),2,29,notes="Hi, Alex;\nNext line")
        val text=ICalendar.export(Snapshot(listOf(Person(2,"Alex",events=listOf(e)))))
        assertTrue(text.contains("BYMONTHDAY=28,29;BYSETPOS=-1"))
        assertTrue(text.contains("DESCRIPTION:Hi\\, Alex\\;\\nNext line"))
        assertTrue(text.split("\r\n").all {it.toByteArray().size<=75})
    }

}
