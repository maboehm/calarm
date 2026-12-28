import datetime as d, json, sys
s = json.load(sys.stdin)
f = lambda t: d.datetime.fromtimestamp(t / 1000).strftime('%d. %H:%M:%S')
print('planned', [(p['title'], p['kind'], f(p['trigger'])) for p in s.get('planned', [])][:3])
print('active', [(a['alarm']['title'], f(a['nextRing']), 'ringing' if a['ringing'] else 'snoozed') for a in s.get('active', [])])
