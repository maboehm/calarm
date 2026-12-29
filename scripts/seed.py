#!/usr/bin/env python3
"""Fills the emulator's calendar with test events. Usage: seed.py [minutes until the 'Soon' meeting]"""
import subprocess, sys, time, datetime as dt
soon = int(sys.argv[1]) if len(sys.argv) > 1 else 60
def adb(cmd): return subprocess.run(['adb', '-e', 'shell', cmd], capture_output=True, text=True).stdout
SA = 'caller_is_syncadapter=true&account_name=test@example.com&account_type=com.example'
Q = lambda v: "'" + str(v).replace("'", "'\\''") + "'"
def ins(table, **kv):
    b = ' '.join('--bind ' + Q(f"{k}:{'i' if isinstance(v,int) and abs(v)<2**31 else 'l' if isinstance(v,int) else 's'}:{v}") for k, v in kv.items())
    out = adb(f"content insert --uri 'content://com.android.calendar/{table}?{SA}' {b}")
    if out.strip(): print(table, kv.get('title'), out.strip()[:300])
adb(f"content delete --uri 'content://com.android.calendar/calendars?{SA}' --where \"account_name='test@example.com'\"")
for name, color in (('Work', -12417548), ('Private', -13070788)):
    ins('calendars', account_name='test@example.com', account_type='com.example', name=name, calendar_displayName=name,
        calendar_color=color, calendar_access_level=700, ownerAccount=name.lower() + '@example.com', visible=1, sync_events=1)
rows = adb("content query --uri content://com.android.calendar/calendars --projection _id:name")
ids = {l.split('name=')[1].strip(): int(l.split('_id=')[1].split(',')[0]) for l in rows.splitlines() if 'name=' in l}
now = dt.datetime.now().replace(second=0, microsecond=0)
day = now.replace(hour=0, minute=0)
ms = lambda d: int(d.timestamp() * 1000)
n = 0
def ev(title, start, mins, cal='Work', **kw):
    global n; n += 1
    t = dict(calendar_id=ids[cal], title=title, dtstart=ms(start), eventTimezone='Europe/Berlin', _sync_id=f'sync{n}')
    if 'rrule' in kw: t['duration'] = f'P{mins*60}S'
    else: t['dtend'] = ms(start) + mins * 60000
    ins('events', **t, **kw)
H = lambda d, h, m=0: day + dt.timedelta(days=d, hours=h, minutes=m)
ev('Soon', now + dt.timedelta(minutes=soon), 30, eventLocation='Room 4.2')
ev('Daily standup', H(-7, 9, 30), 15, rrule='FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR')
ev('Planning', H(1, 10), 60); ev('Sync with Alex', H(1, 10, 30), 30); ev('Architecture review', H(1, 13), 90)
ev('Declined thing', H(1, 15), 60, selfAttendeeStatus=2); ev('Unanswered invite', H(2, 11), 30, selfAttendeeStatus=3)
ev('Focus time', H(2, 14), 120, availability=1)
ev('Dentist', H(3, 8), 45, 'Private'); ev('Dinner', H(4, 19), 120, 'Private')
ev('Overnight deploy', H(0, 23, 30), 120); ev('Offsite', H(1, 16), 60*42)
u = dt.datetime(*(day + dt.timedelta(days=2)).timetuple()[:3], tzinfo=dt.timezone.utc)
n += 1
ins('events', calendar_id=ids['Private'], title='Birthday', dtstart=ms(u), dtend=ms(u) + 86400000, allDay=1, eventTimezone='UTC', _sync_id=f'sync{n}')
n += 1
ins('events', calendar_id=ids['Private'], title='Vacation', dtstart=ms(u) - 3*86400000, dtend=ms(u) + 2*86400000, allDay=1, eventTimezone='UTC', _sync_id=f'sync{n}')
for i, title in enumerate(('Company summer party preparation', 'Public holiday in Bavaria', 'Conference registration deadline', 'School holidays', 'Release week')):
    n += 1
    ins('events', calendar_id=ids['Work'], title=title, dtstart=ms(u) + 86400000, dtend=ms(u) + 2*86400000, allDay=1, eventTimezone='UTC', _sync_id=f'sync{n}')
ev('Quarterly budget alignment meeting', H(0, 8), 30); ev('Interview preparation with hiring team', H(1, 8), 20)
print(ids, n, 'events')
