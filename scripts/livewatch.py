# read only: how the live bot flies since its last start; no coordinates
import re,sys
rows=[];ev=[]
for l in open('/srv/zenith/accounts/acc101/log/latest.log',encoding='utf8',errors='replace'):
    t=l[12:20]
    if 'fly y=' in l:
        g={k:float(v) for k,v in re.findall(r'(\w+)=(-?[\d.]+)',l) if k in('y','v','vy','dur','elytras','rockets','rounds','missed','pulls','waited','hp')}
        g['t']=t; g['s']=sum(int(a)*b for a,b in zip(t.split(':'),(3600,60,1))); rows.append(g)
    elif re.search('glide was lost|Moved back|moved back|isconnected|floating|Logged out|Exception',l) and 'token' not in l: ev.append(re.sub(r'-?\d{5,}(\.\d+)?','#',l[12:150].strip()))
a,b=rows[0],rows[-1]; m=(b['s']-a['s'])%86400/60
print(f"{a['t']} to {b['t']}: {m:.0f} min | durability {a['dur']:.0f} -> {b['dur']:.0f}, elytras {a['elytras']:.0f} -> {b['elytras']:.0f}, rockets {a['rockets']:.0f} -> {b['rockets']:.0f} | move-backs {b['pulls']:.0f}, missed {b['missed']:.0f} of {b['rounds']:.0f} rounds | lowest Y {min(r['y'] for r in rows):.0f}, lowest health {min(r['hp'] for r in rows):.0f}, mean speed {sum(r['v'] for r in rows)/len(rows):.0f}, waited {b['waited']/20:.0f} s")
run=worst=0
for p,q in zip(rows,rows[1:]):
    run=run+1 if q['rounds']==p['rounds'] and q['vy']>0 and q['v']>1 else 0; worst=max(worst,run)
print('longest climb without a new round:',worst,'s'); print('\n'.join(ev[-6:]) or 'nothing odd in the log')
