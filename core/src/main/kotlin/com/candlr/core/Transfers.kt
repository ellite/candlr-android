package com.candlr.core

import kotlinx.serialization.json.*
import java.time.LocalDate

object Transfers {
    data class Result(val snapshot: Snapshot,val people: Int,val events: Int,val skipped: Int,val invalid: Int=0,val errors: List<String> = emptyList())
    fun export(snapshot: Snapshot): String = buildJsonObject {
        put("version",1);put("exported_at",java.time.Instant.now().toString())
        put("event_types",JsonArray(snapshot.types.map {type->buildJsonObject {put("name",type.name);put("interval",type.interval);put("unit",type.unit)} }))
        put("people",JsonArray(snapshot.people.map {person->buildJsonObject {
            put("name",person.name);put("address",person.address?.let(::JsonPrimitive) ?: JsonNull)
            put("events",JsonArray(person.events.map {event->buildJsonObject {
                put("type",event.type.name);put("month",event.month);put("day",event.day)
                put("year",if(event.yearKnown && event.year!=null) JsonPrimitive(event.year) else JsonNull)
                put("notes",event.notes?.let(::JsonPrimitive) ?: JsonNull);put("notify",event.notify)
            }}))
        }}))
    }.toString()
    private fun quote(value: String) = if(value.any {it in ",\r\n\""}) "\""+value.replace("\"","\"\"")+"\"" else value
    fun csv(snapshot: Snapshot) = "\uFEFFname,type,month,day,year,notes,notify,address\r\n" + snapshot.people.flatMap {p->p.events.map {e->
        listOf(p.name,e.type.name,e.month.toString(),e.day.toString(),if(e.yearKnown) e.year?.toString() ?: "" else "",e.notes ?: "",e.notify.toString(),p.address ?: "").joinToString(",",transform=::quote)+"\r\n"
    }}.joinToString("")
    private fun clean(value: String?, max: Int, label: String): String? {
        val text=value?.trim()?.ifEmpty {null};require((text?.codePointCount(0,text.length) ?: 0)<=max) {"$label is too long"};return text
    }
    private data class Row(val name: String,val type: String?,val month: Int,val day: Int,val year: Int?,val notes: String?,val notify: Boolean,val address: String?)
    private fun bool(value: String?): Boolean = when(value?.lowercase()?.trim()) {
        null,"","true","1","yes","y"->true
        "false","0","no","n"->false
        else->throw IllegalArgumentException("notify must be true or false")
    }
    private fun row(name: String?,type: String?,month: String?,day: String?,year: String?,notes: String?,notify: String?,address: String?): Row {
        val n=clean(name,100,"name") ?: throw IllegalArgumentException("name is empty")
        val m=month?.trim()?.toInt() ?: throw IllegalArgumentException("month is missing")
        val d=day?.trim()?.toInt() ?: throw IllegalArgumentException("day is missing")
        val y=year?.trim()?.ifEmpty {null}?.toInt()
        require(y==null || y in 1..2100) {"Year must be between 1 and 2100"}
        LocalDate.of(y ?: 2000,m,d)
        return Row(n,clean(type,64,"type"),m,d,y,clean(notes,10000,"notes"),bool(notify),clean(address,500,"address"))
    }
    private fun parseCsv(text: String): List<List<String>> {
        val rows=mutableListOf<List<String>>();val cells=mutableListOf<String>();val cell=StringBuilder();var quoted=false;var i=0
        while(i<text.length) {
            val c=text[i++]
            when {
                c=='"' && quoted && i<text.length && text[i]=='"'->{cell.append('"');i++}
                c=='"'->{quoted=!quoted}
                c==',' && !quoted->{cells.add(cell.toString());cell.clear()}
                c=='\n' && !quoted->{cells.add(cell.toString().removeSuffix("\r"));cell.clear();rows.add(cells.toList());cells.clear()}
                else->cell.append(c)
            }
        }
        require(!quoted) {"The CSV has an unclosed quoted field"}
        if(cell.isNotEmpty() || cells.isNotEmpty()) {cells.add(cell.toString());rows.add(cells.toList())}
        return rows
    }
    private fun unescape(text: String) = Regex("\\\\([nN,;\\\\])").replace(text) {if(it.groupValues[1].lowercase()=="n") "\n" else it.groupValues[1]}.trim()
    fun merge(current: Snapshot, raw: String): Result {
        val text=raw.removePrefix("\uFEFF");val rows=mutableListOf<Row>();val cadences=mutableMapOf<String,Pair<Int,String>>()
        val errors=mutableListOf<String>();var invalid=0
        fun reject(label: String,e: Exception) {invalid++;if(errors.size<20) errors.add("$label: ${e.message ?: "Invalid row"}")}
        fun attempt(label: String, block: ()->Row) {try {rows.add(block())} catch(e: Exception) {reject(label,e)}}
        when {
            text.trimStart().startsWith("{") || text.trimStart().startsWith("[")-> {
                val data=json.parseToJsonElement(text) as? JsonObject ?: throw IllegalArgumentException("The JSON needs a top-level people list")
                val people=data["people"] as? JsonArray ?: throw IllegalArgumentException("The JSON needs a top-level people list")
                (data["event_types"] as? JsonArray)?.forEach {entry->runCatching {
                    val obj=entry.jsonObject;val name=obj["name"]!!.jsonPrimitive.content.trim();val interval=obj["interval"]?.jsonPrimitive?.int ?: 1;val unit=obj["unit"]?.jsonPrimitive?.content ?: "year"
                    if(interval in 1..1000 && unit in listOf("day","week","month","year")) cadences[name.lowercase()]=interval to unit
                }}
                people.forEachIndexed {index,entry->
                    val obj=entry as? JsonObject
                    if(obj==null) reject("Person ${index+1}",IllegalArgumentException("Expected an object"))
                    else {
                        fun value(key: String) = obj[key]?.takeIf {it!=JsonNull}?.jsonPrimitive?.content
                        val events=obj["events"] as? JsonArray
                        if(events.isNullOrEmpty()) reject("Person ${index+1}",IllegalArgumentException("Needs at least one event"))
                        else events.forEach {event->attempt("Person ${index+1}") {
                            val e=event.jsonObject
                            fun v(key: String) = e[key]?.takeIf {it!=JsonNull}?.jsonPrimitive?.content
                            row(value("name"),v("type"),v("month"),v("day"),v("year"),v("notes"),v("notify"),value("address"))
                        }}
                    }
                }
            }
            text.trimStart().startsWith("BEGIN:VCARD",true)->{
                val lines=mutableListOf<String>()
                text.replace("\r\n","\n").replace('\r','\n').split('\n').forEach {line->
                    if((line.startsWith(" ") || line.startsWith("\t")) && lines.isNotEmpty()) lines[lines.lastIndex]+=line.drop(1) else lines.add(line)
                }
                var card=mutableListOf<Pair<String,String>>()
                for(line in lines) {
                    if(line.equals("BEGIN:VCARD",true)) card=mutableListOf()
                    else if(line.equals("END:VCARD",true)) {
                        val name=card.find {it.first.substringBefore(';').substringAfterLast('.').equals("FN",true)}?.second?.let(::unescape)
                            ?: card.find {it.first.substringBefore(';').substringAfterLast('.').equals("N",true)}?.second?.split(';')?.let {parts->listOf(parts.getOrNull(1),parts.getOrNull(0)).filterNotNull().joinToString(" ")}
                        val omit=card.any {it.first.contains("X-APPLE-OMIT-YEAR",true)}
                        card.filter {it.first.substringBefore(';').substringAfterLast('.').uppercase() in listOf("BDAY","ANNIVERSARY","X-ANNIVERSARY")}.forEach {(key,value)->attempt(name ?: "vCard") {
                            val clean=value.substringBefore('T').trim()
                            val match=Regex("^(?:(\\d{4})-?)?(\\d{2})-?(\\d{2})$").matchEntire(clean.removePrefix("--")) ?: throw IllegalArgumentException("Unrecognized vCard date")
                            var year=match.groupValues[1].ifEmpty {null};if(year=="1604" || omit || key.contains("X-APPLE-OMIT-YEAR",true)) year=null
                            row(name,if(key.substringBefore(';').substringAfterLast('.').equals("BDAY",true)) "Birthday" else "Anniversary",match.groupValues[2],match.groupValues[3],year,null,null,null)
                        }}
                    } else if(':' in line) card.add(line.substringBefore(':') to line.substringAfter(':'))
                }
            }
            else->{
                val csv=parseCsv(text);require(csv.isNotEmpty()) {"The CSV file is empty"}
                val headers=csv.first().map {it.trim().lowercase()}
                require("name" in headers && ("date" in headers || ("month" in headers && "day" in headers))) {"The CSV needs name and either date or month/day columns"}
                csv.drop(1).forEachIndexed {index,cells->if(cells.any {it.isNotBlank()}) attempt("Row ${index+2}") {
                    fun v(key: String) = headers.indexOf(key).takeIf {it>=0}?.let {cells.getOrNull(it)}
                    var month=v("month");var day=v("day");var year=v("year")
                    if(month.isNullOrBlank() && day.isNullOrBlank() && !v("date").isNullOrBlank()) {
                        val match=Regex("^(?:(\\d{4})-)?(\\d{1,2})-(\\d{1,2})$").matchEntire(v("date")!!.trim().removePrefix("--")) ?: throw IllegalArgumentException("Use YYYY-MM-DD or MM-DD")
                        year=match.groupValues[1].ifEmpty {null};month=match.groupValues[2];day=match.groupValues[3]
                    }
                    row(v("name"),v("type"),month,day,year,v("notes"),v("notify"),v("address"))
                }}
            }
        }
        require(rows.isNotEmpty()) {"No valid rows found. ${errors.firstOrNull() ?: ""}"}
        val people=current.people.toMutableList();val types=current.types.toMutableList();var next=current.nextId
        var added=0;var created=0;var skipped=0
        rows.forEach {r->
            var type=if(r.type==null) types.firstOrNull() else types.find {it.name.equals(r.type,true)}
            if(type==null && r.type!=null) {
                val cadence=cadences[r.type.lowercase()] ?: (1 to "year")
                type=EventType(next++,r.type,interval=cadence.first,unit=cadence.second);types.add(type)
            }
            if(type==null) skipped++ else {
                val event=Event(next,type!!,r.month,r.day,r.year,r.year!=null,r.notes,r.notify)
                try {
                    event.validate()
                    val index=people.indexOfFirst {it.name.equals(r.name,true)};val old=people.getOrNull(index)
                    val address=old?.address ?: r.address
                    if(old!=null && old.events.any {it.type.id==type!!.id && it.month==r.month && it.day==r.day}) {
                        skipped++; if(old.address==null && address!=null) people[index]=old.copy(address=address)
                    } else {
                        next++
                        if(old==null) {people.add(Person(next++,r.name,address,events=listOf(event)));created++}
                        else people[index]=old.copy(address=address,events=old.events+event)
                        added++
                    }
                } catch(e: Exception) {reject(r.name,e)}
            }
        }
        return Result(Snapshot(people,types,next),created,added,skipped,invalid,errors)
    }
}
