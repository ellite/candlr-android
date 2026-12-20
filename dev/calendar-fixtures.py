"""Generate Kotlin calendar fixtures from the sibling Candlr backend."""
import os
import sys
from datetime import date
from pathlib import Path

root = Path(sys.argv[1] if len(sys.argv)>1 else '../candlr').resolve()
sys.path.insert(0,str(root/'backend'))
os.environ.setdefault('SECRET_KEY','calendar-fixtures-only-not-a-real-secret')
os.environ.setdefault('DATABASE_URL','sqlite://')
from app.events_logic import next_occurrence, previous_occurrence
lines=[]
for month,day,year in [(2,29,None),(1,31,None),(4,30,2001),(12,31,2024),(2,29,2024),(1,31,2025)]:
 for interval,unit in [(1,'year'),(1,'month'),(2,'year'),(3,'month'),(5,'day'),(2,'week')]:
  if year is None and (interval,unit) not in [(1,'year'),(1,'month')]: continue
  for today in [date(2023,2,28),date(2024,2,29),date(2025,2,28),date(2026,1,1),date(2026,12,16),date(2100,3,1)]:
   next_date=next_occurrence(month,day,today,year,interval,unit)
   previous=previous_occurrence(month,day,today,year,interval,unit)
   lines.append('\t'.join(map(str,[month,day,year or '',interval,unit,today,next_date,previous or ''])))
output=Path(__file__).resolve().parents[1]/'core/src/test/resources/calendar.tsv'
output.write_text('\n'.join(lines)+'\n')
print(f'Wrote {len(lines)} recurrence fixtures.')
