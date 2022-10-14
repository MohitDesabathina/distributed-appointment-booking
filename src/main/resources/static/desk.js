'use strict';
const $ = id => document.getElementById(id);
const value = id => $(id).value;
const text = (id, content) => { $(id).textContent = content; };
const show = (id, visible) => { $(id).hidden = !visible; };
const options = () => ({provider:value('provider'), zone:value('zone'), date:value('day')});
const pad = n => String(n).padStart(2, '0');
const now = () => Math.floor(Date.now()/1000);
const expired = slot => slot.ms <= Date.now() || (slot.until && slot.until <= now());
const keys = ['provider','previous','day','next','zone','actor','filter','available','action','cancel','reload','export','calendar','retry'];
let busy = false, visits = [], selected, pending;
const requestKey = 'daybook.pending.v1';

function theme(dark) {
  document.body.classList.toggle('dark', dark);
  text('theme', dark?'Light mode':'Dark mode');
}
let dark = false;
try { dark = localStorage.dark === 'true'; } catch {}
theme(location.hash==='#dark' || (location.hash!=='#light' && dark));
$('theme').onclick = () => {
  theme(!document.body.classList.contains('dark'));
  try { localStorage.dark = String(document.body.classList.contains('dark')); } catch {}
};

function message(msg='') {
  text('error', msg);
  show('error', !!msg);
}
function stamp(iso) {
  return iso.replace('T',' ').slice(0,16);
}
function localize(day, zone) {
  const format = new Intl.DateTimeFormat('en-GB',{
    timeZone:zone, hour:'2-digit', minute:'2-digit',hourCycle:'h23',
    year:'numeric',month:'2-digit',day:'2-digit'
  });
  const seen = new Map();
  for (const v of day) {
    v.instant = v.slot.split('@')[1];
    v.ms = Date.parse(v.instant);
    const parts = Object.fromEntries(format.formatToParts(v.ms).map(f => [f.type,f.value]));
    v.time = parts.hour + ':' + parts.minute;
    v.local = [parts.year,parts.month,parts.day].join('-') + 'T' + v.time;
    const minutes = (Date.parse(v.local+'Z')-v.ms)/60000;
    const n = Math.abs(minutes);
    v.offset = (minutes<0?'-':'+')+pad(Math.floor(n/60))+':'+pad(n%60);
    if (seen.has(v.local)) v.repeated = seen.get(v.local).repeated = true;
    seen.set(v.local,v);
  }
  return day;
}

async function post(path, data) {
  const response = await fetch('/api/'+path,{
    method:'POST',headers:{'Content-Type':'application/json','X-Lab':'local'},
    signal:AbortSignal.timeout(12000),body:JSON.stringify(data)
  });
  if (!response.ok) {
    const error = new Error({
      400:'Check your date and time zone.',
      409:'That visit changed. Review its latest details before trying again.',
      429:'This waitlist is full. Choose another time.'
    }[response.status] || 'Could not reach the booking service.');
    error.status = response.status;
    throw error;
  }
  return response.json();
}
function remember(command) {
  pending = command;
  try {
    if (command) sessionStorage.setItem(requestKey,JSON.stringify(command));
    else sessionStorage.removeItem(requestKey);
  } catch {}
}
async function send(command) {
  remember(command);
  try {
    await post('act',command);
    remember(null);
    text('notice', {
      hold:'Held for '+command.actor,confirm:'Visit confirmed for '+command.actor,
      join:'Added '+command.actor+' to the waitlist',cancel:'Reservation or queue entry cancelled'
    }[command.action]);
  } catch (e) {
    if ([400,409,429].includes(e.status)) {
      remember(null);
      message(e.message);
    }
    // A timeout or a server fault can occur after commit. Reuse the entire command.
  }
}
function retryNotice() {
  show('recovery',!!pending);
  if (!pending) return;
  const s=pending.slot;
  text('uncertain','Outcome unknown for '+pending.actor+' · '+pending.action+' · '+s.provider+' · '+stamp(s.local)+' UTC'+s.offset+'. Retry to recover the receipt.');
}
async function refresh(command) {
  if (busy) return;
  busy = true;
  message();
  text('notice','');
  const old = selected;
  const active = document.activeElement;
  const focusSlot = $('slots').contains(active);
  keys.forEach(id => { $(id).disabled = true; });
  $('slots').inert = true;
  $('health').classList.remove('ready');
  text('health',command?'Saving…':'Loading…');
  try {
    if (command) await send(command);
    const params = options();
    if (!params.date || !$('day').validity.valid) throw new Error('Choose a valid date.');
    visits = localize(await post('day',params),params.zone);
    selected = visits.find(v => v.slot===old?.slot)
      || visits.find(v => v.time===(old?.time||'01:30') && v.offset===(old?.offset||'-05:00'))
      || visits.find(v => v.time===old?.time)
      || visits.find(v => v.status==='Available')
      || visits[0];
    if (selected && !matches(selected)) $('filter').value='all';
    $('health').classList.add('ready');
    text('health','Ready');
  } catch (e) {
    visits=[];
    selected=undefined;
    text('health','Offline');
    message(e.status || e.message==='Choose a valid date.' ? e.message : 'Unable to load the schedule. Check your connection and refresh.');
  } finally {
    keys.forEach(id => { $(id).disabled = false; });
    $('slots').inert = false;
    busy = false;
    retryNotice();
    render();
    if (focusSlot) $('slots').querySelector('[tabindex="0"]')?.focus({preventScroll:true});
    else if (active?.disabled || active?.hidden) $('actor').focus({preventScroll:true});
    else if (keys.includes(active?.id)) active.focus({preventScroll:true});
  }
}
function summary() {
  const date=value('day');
  text('heading',date ? new Intl.DateTimeFormat('en-US',{
    timeZone:'UTC',weekday:'short',month:'short',day:'numeric',year:'numeric'
  }).format(new Date(date+'T12:00Z')) : 'Day view');
  $('summary').replaceChildren();
  if (visits.length) {
    const numbers = {
      open:visits.filter(v => v.status==='Available').length,
      held:visits.filter(v => v.status==='Held').length,
      confirmed:visits.filter(v => v.status==='Confirmed').length,
      waiting:visits.reduce((n,v) => n+v.queue.length,0)
    };
    for (const [name,n] of Object.entries(numbers)) {
      const item=document.createElement('span'),strong=document.createElement('b');
      strong.textContent=n;
      item.append(strong,' '+name);
      $('summary').append(item);
    }
  }
  show('dst',visits.length && visits.length!==48);
  text('dst',visits.length>48 ? 'Clocks move back today. Repeated times show their UTC offset.' : 'Clocks move forward today. Skipped times are omitted.');
  $('available').disabled=!visits.some(v => v.status==='Available' && !expired(v));
  $('export').disabled=!visits.length;
}

function matches(v) {
  const f = value('filter');
  if (f==='guest') return v.owner===value('actor') || v.queue.includes(value('actor'));
  return f==='all' || f===v.status;
}
function grid() {
  const slots=$('slots');
  slots.replaceChildren();
  const rows=visits.filter(matches);
  for (const v of rows) {
    const b=document.createElement('button'),label=document.createElement('small');
    b.type='button';
    b.className=v.status;
    b.textContent=v.time;
    b.tabIndex=v===selected || (v===rows[0] && !rows.includes(selected)) ? 0 : -1;
    b.setAttribute('aria-pressed',String(v===selected));
    label.textContent=v.status==='Available'?'Open':v.status;
    if (v.repeated) {
      const meta=document.createElement('small');
      meta.textContent='UTC'+v.offset;
      b.append(meta);
    }
    b.append(label);
    b.onclick=() => choose(v,true);
    slots.append(b);
  }
  show('empty',!rows.length);
  text('empty',visits.length?'No matches. Change the filter to see other times.':'No times to display.');
}
$('slots').onkeydown=e => {
  const buttons=[...$('slots').children],i=buttons.indexOf(e.target);
  const columns=getComputedStyle($('slots')).gridTemplateColumns.split(' ').length;
  const index={ArrowRight:i+1,ArrowLeft:i-1,ArrowDown:i+columns,ArrowUp:i-columns,Home:0,End:buttons.length-1}[e.key];
  if (index===undefined) return;
  e.preventDefault();
  if (buttons[index]) {
    e.target.tabIndex=-1;
    buttons[index].tabIndex=0;
    buttons[index].focus();
  }
};
function countdown() {
  const t=Math.max(0,(selected?.until||0)-now());
  text('remaining',t?Math.floor(t/60)+':'+pad(t%60):'—');
}
function visit() {
  const v=selected,a=value('actor');
  const own=v?.owner===a, waiting=v?.queue.includes(a);
  const closed=!v || v.status==='Past' || expired(v);
  text('title','Visit with '+value('provider'));
  text('status',v?.status || 'Unavailable');
  $('status').className=v?.status||'';
  text('date',v?v.time+' · '+new Intl.DateTimeFormat('en-US',{timeZone:value('zone'),month:'short',day:'numeric'}).format(v.ms):'—');
  text('utc',v?'UTC'+v.offset+' · '+stamp(v.instant)+' UTC':'');
  text('owner',v?.owner || '—');
  countdown();
  const action=!v?.owner?'hold':own?'confirm':'join';
  text('action',closed?'Unavailable':waiting?'On waitlist':own&&!v.until?'Visit confirmed':
    {hold:'Hold appointment',confirm:'Confirm visit',join:'Join waitlist'}[action]);
  $('action').disabled=!!(closed || pending || waiting || (own && !v.until));
  $('action').onclick=()=>act(action);
  show('cancel',!closed && (own||waiting));
  $('cancel').disabled=!!pending;
  text('cancel',waiting?'Leave waitlist':v?.until?'Release hold':'Cancel visit');
  show('calendar',v?.status==='Confirmed' && own);
  text('count',v?.queue.length||0);
  show('noGuests',!v?.queue.length);
  $('queue').replaceChildren();
  v?.queue.forEach((name,i) => {
    const li=document.createElement('li'),next=document.createElement('span');
    next.textContent=i?'Waiting':'Next hold';
    li.append(next,name);
    $('queue').append(li);
  });
}
function render() { summary(); grid(); visit(); }
function choose(v,focus) {
  if (!v || busy) return;
  selected=v;
  message();
  text('notice','');
  grid(); visit();
  const current=$('slots').querySelector('[aria-pressed="true"]');
  if (focus) current?.focus({preventScroll:true});
  if (current) $('slots').scrollTop=Math.max(0,current.offsetTop-$('slots').offsetTop-65);
}
function act(action) {
  if (busy || pending || !selected) return;
  if (expired(selected)) return refresh();
  const {provider,zone}=options();
  const {local,offset,version}=selected;
  refresh({slot:{provider,zone,local,offset},actor:value('actor'),action,id:crypto.randomUUID(),expectedVersion:version});
}

function step(direction) {
  if (!value('day')) return refresh();
  const d=new Date(value('day')+'T00:00Z');
  d.setUTCDate(d.getUTCDate()+direction);
  $('day').value=d.toISOString().slice(0,10);
  refresh();
}
$('previous').onclick=()=>step(-1);
$('next').onclick=()=>step(1);
$('available').onclick=()=>{
  const open=visits.filter(v=>v.status==='Available' && !expired(v));
  $('filter').value='all';
  choose(open.find(v=>v.ms>(selected?.ms??0))||open[0],true);
};
$('cancel').onclick=()=>act('cancel');
$('retry').onclick=()=>refresh(pending);
$('reload').onclick=()=>refresh();
for (const id of ['provider','zone','day']) $(id).onchange=()=>refresh();
for (const id of ['actor','filter']) $(id).onchange=()=>{
  text('notice','');
  message();
  if (!selected || !matches(selected)) selected=visits.find(matches);
  render();
};
function download(name,type,lines) {
  const link=document.createElement('a');
  link.href=URL.createObjectURL(new Blob([lines.join('\r\n')+'\r\n'],{type}));
  link.download=name;
  link.click();
  setTimeout(()=>URL.revokeObjectURL(link.href),30000);
}
$('export').onclick=()=>{
  const {provider,date,zone}=options();
  const rows=visits.map(v=>[provider,v.local,zone,'UTC'+v.offset,v.instant,v.status,v.owner||'',v.queue.length,v.version].join(','));
  download(provider+'-'+date+'.csv','text/csv;charset=utf-8',[
    'Provider,Local start,Zone,Offset,UTC start,Status,Guest,Waiting,Version',...rows
  ]);
};
function calendarTime(ms) {
  return new Date(ms).toISOString().replace(/[-:]/g,'').slice(0,15)+'Z';
}
$('calendar').onclick=()=>{
  const {ms,owner}=selected;
  const provider=value('provider');
  download('visit-'+provider+'.ics','text/calendar;charset=utf-8',[
    'BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//Daybook//Local visits//EN',
    'BEGIN:VEVENT','UID:'+provider+'-'+ms+'-'+owner+'@daybook.local',
    'DTSTAMP:'+calendarTime(Date.now()),'DTSTART:'+calendarTime(ms),
    'DTEND:'+calendarTime(ms+1800000),'SUMMARY:Visit with '+provider+' for '+owner,
    'END:VEVENT','END:VCALENDAR'
  ]);
};

try {
  const saved=JSON.parse(sessionStorage.getItem(requestKey));
  if (saved?.slot && saved.id && saved.actor && saved.action) pending=saved;
} catch {}
setInterval(()=>{
  if (busy) return;
  countdown();
  if (visits.some(v=>v.status!=='Past' && expired(v))) refresh();
},1000);
refresh();

