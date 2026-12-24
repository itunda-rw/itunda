// Draws what the app says into the three places: talking, chat and screen.
const $=id=>document.getElementById(id);
function el(tag,cls,text){const e=document.createElement(tag);if(cls)e.className=cls;if(text)e.textContent=text;return e}
let drawn='',boarded='',portraitUrl='cat/face.webp',place='',idleTimer=0,focusSeq=-1;

function look(){const now=!$('chat').hidden?'chat':!$('room').hidden?'screen':'talk';if(now!==place){place=now;Android.view(now)}}

function render(s){
  mode=s.mode;expr=s.expr;talk=s.talk;window.thinking=s.busy;window.busyNow=s.busy;
  $('bub').textContent=s.bubble;$('heard').textContent=s.heard;$('status').textContent=s.status;
  $('bar').hidden=s.progress<0;$('bar').firstChild.style.width=s.progress+'%';
  $('mic').hidden=!s.mic;$('mic').classList.toggle('on',s.listening);
  const picks=s.choices;
  for(const box of[$('choices'),$('picks')])box.replaceChildren(...picks.map(c=>{const b=el('button','',c.label);b.onclick=e=>{e.stopPropagation();Android.choose(c.id)};return b}));
  document.body.classList.toggle('talkonly',!s.words);
  drawCall(s);drawChat(s);drawRoom(s);
  const t=s.story;$('story').style.display=t?'flex':'none';
  if(t){$('story').querySelector('.ic').textContent=t.icon;$('story').querySelector('h1').textContent=t.title;$('story').querySelector('.paper').textContent=t.text;const p=$('story').querySelector('img');p.hidden=!t.photo;if(t.photo)p.src=t.photo;$('story').querySelector('.ic').hidden=!!t.photo}
  look();
}

// ---------- calls ----------
let callSince=0,calling=false;
function drawCall(s){
  if(s.call&&!calling&&!$('chat').hidden)openChat(false);
  calling=!!s.call;callSince=s.since;
  $('call').hidden=!calling;document.body.classList.toggle('calling',calling);document.body.classList.toggle('video',s.call==='video');
  $('mute').classList.toggle('off',!!s.muted);tickCall();
}
function tickCall(){if(!calling)return;const t=Math.max(0,Math.floor((Date.now()-callSince)/1000));
  $('calltime').textContent=(document.body.classList.contains('video')?'영상통화 ':'음성통화 ')+Math.floor(t/60)+':'+String(t%60).padStart(2,'0')}
setInterval(tickCall,1000);
for(const[id,video]of[['acall',false],['vcall',true],['hcall',false],['hvideo',true]])$(id).onclick=e=>{e.stopPropagation();Android.call(video)};
$('mute').onclick=e=>{e.stopPropagation();Android.mute()};$('flip').onclick=e=>{e.stopPropagation();Android.flip()};
$('look').onclick=e=>{e.stopPropagation();Android.look()};$('hang').onclick=e=>{e.stopPropagation();Android.choose('hangup')};

// ---------- chat ----------
const clock=at=>new Date(at).toLocaleTimeString('ko-KR',{hour:'numeric',minute:'2-digit'});
const day=at=>new Date(at).toLocaleDateString('ko-KR',{year:'numeric',month:'long',day:'numeric',weekday:'long'});
function portrait(){const e=el('div','face');if(portraitUrl)e.style.backgroundImage='url('+portraitUrl+')';return e}
function drawChat(s){
  const list=s.chat,typing=(s.busy&&s.typing)||s.composing;
  $('presence').textContent=typing?'입력 중…':'online';
  const key=JSON.stringify([list,typing]);if(key===drawn)return;drawn=key;
  const rows=[];let lastDay='',lastMe=null;
  list.forEach((m,i)=>{
    if(day(m.at)!==lastDay){lastDay=day(m.at);lastMe=null;rows.push(el('div','day',lastDay))}
    const next=list[i+1],row=el('div','msg'+(m.me?' me':'')),col=el('div','col'),lineEl=el('div','line'),bubble=el('p');
    if(m.quote){const q=el('span','quote');
      // Who is being answered, seen from the phone's owner.
      q.append(el('b','',m.quoteMine?(m.me?'나에게 답장':'회원님에게 답장'):(m.me?'Jason에게 답장':'나에게 답장')),el('span','',m.quote));bubble.append(q)}
    bubble.append(m.text);swipeable(row,bubble,m);lineEl.append(bubble);
    // Only the last of several messages sent in the same minute carries the time.
    if(!next||next.me!==m.me||clock(next.at)!==clock(m.at))lineEl.append(el('time','',clock(m.at)));
    if(!m.me){const who=portrait();if(lastMe===false)who.classList.add('none');else col.append(el('span','who','Jason'));row.append(who)}
    col.append(lineEl);row.append(col);rows.push(row);lastMe=m.me});
  if(typing){const row=el('div','msg'),p=el('p','dots');p.append(el('i'),el('i'),el('i'));row.append(portrait(),p);rows.push(row)}
  $('log').replaceChildren(...rows);$('log').scrollTop=$('log').scrollHeight;
  if($('head').dataset.face!==portraitUrl){$('head').dataset.face=portraitUrl;$('head').style.backgroundImage='url('+portraitUrl+')'}
}

// Swipe a message to the right, or hold it, to reply to it. Tapping words picks just that part.
let answering=null;
function swipeable(row,bubble,m){
  let x=0,y=0,hold=0,dx=0;
  const end=()=>{clearTimeout(hold);row.style.transform='';if(dx>56)answer(m);dx=0};
  bubble.onpointerdown=e=>{x=e.clientX;y=e.clientY;dx=0;hold=setTimeout(()=>answer(m),450)};
  bubble.onpointermove=e=>{if(!e.buttons&&e.pointerType==='mouse')return;const a=e.clientX-x,b=e.clientY-y;
    if(Math.abs(a)>8||Math.abs(b)>8)clearTimeout(hold);
    if(a>8&&a>Math.abs(b)){dx=a;row.style.transform='translateX('+Math.min(a,72)+'px)'}};
  bubble.onpointerup=end;bubble.onpointercancel=()=>{dx=0;end()};bubble.onpointerleave=end;
}
function answer(m){answering={words:m.text.split(/\s+/),mine:!!m.me,from:-1,to:-1};drawReply();$('q').focus()}
const picked=()=>answering.from<0?answering.words.join(' '):answering.words.slice(answering.from,answering.to+1).join(' ');
function drawReply(){
  $('replying').hidden=!answering;if(!answering)return;
  $('replyto').textContent=(answering.mine?'나에게':'Jason에게')+' 답장 · 단어를 눌러 일부만';
  $('words').replaceChildren(...answering.words.map((w,i)=>{const b=el('button',i>=answering.from&&i<=answering.to?'on':'',w);b.type='button';
    b.onclick=()=>{const a=answering;
      if(a.from===i&&a.to===i)a.from=a.to=-1;else if(a.from<0)a.from=a.to=i;else{a.from=Math.min(a.from,i);a.to=Math.max(a.to,i)}
      drawReply()};return b}));
}
function send(){
  const t=$('q').value.trim();if(!t)return;$('q').value='';
  if(answering){Android.reply(t,picked(),answering.mine);answering=null;drawReply()}else Android.say(t);
}

/** Jason's own face, cut out of the drawing, for the chat. */
function openChat(on=true){$('chat').hidden=!on;document.body.classList.toggle('chatting',on);Android.chat(on);if(on){drawn='';$('log').scrollTop=$('log').scrollHeight}else $('q').blur();look()}

// ---------- screen: panels all round ----------
const PANELS=['지금 · NOW','오늘 · TODAY','내일 · TOMORROW','할 일 · TO DO','당신에 대해 · YOU','JASON'],STEP=360/PANELS.length;
let angle=0,drag=0,yaw=null,yawBase=0,says=[];
function layout(){const w=Math.min(innerWidth*.82,360),r=w/2/Math.tan(Math.PI/PANELS.length)+4;
  $('room').style.setProperty('--w',w+'px');$('room').style.setProperty('--r',r+'px');
  [...$('ring').children].forEach((p,i)=>p.style.transform='rotateY('+(-i*STEP)+'deg) translateZ('+(-r)+'px)');turnRing()}
function turnRing(){const r=parseFloat($('room').style.getPropertyValue('--r'))||260,a=angle+drag+(yaw===null?0:yaw-yawBase);
  $('ring').style.transform='translateZ('+r+'px) rotateY('+a+'deg)';
  const front=((Math.round(a/STEP)%PANELS.length)+PANELS.length)%PANELS.length;
  // What is behind you is not drawn.
  [...$('ring').children].forEach((p,i)=>{const d=Math.abs(((i*STEP-a)%360+540)%360-180);p.style.visibility=d<=STEP+1||d<100?'visible':'hidden'});
  [...$('where').children].forEach((d,i)=>d.classList.toggle('on',i===front))}
/** Turns the room so that panel [i] is in front, going the short way round. */
function faceTo(i){const now=angle+drag+(yaw===null?0:yaw-yawBase),diff=(((i*STEP-now)%360)+540)%360-180;angle+=diff;turnRing()}
window.turn=deg=>{if(yaw===null)yawBase=deg;
  // Carry on smoothly when the compass wraps from 180 to -180.
  else while(deg-yaw>180)deg-=360;if(yaw!==null)while(yaw-deg>180)deg+=360;yaw=deg;turnRing()};
function events(list,empty){return list.length?list.map((v,i)=>{const row=el('div','ev'+(v.past?' past':'')),card=el('div','',v.title);row.style.animationDelay=i*.1+'s';if(v.place)card.append(el('small','','📍 '+v.place));row.append(el('i','',v.time),card);return row}):[el('p','dim',empty)]}
const PANEL_ICONS=['clock','calendar','calendar','todo','heart','chat'];
function panel(i,nodes){const p=$('ring').children[i],head=el('h2'),icon=el('img');icon.src='icons/'+PANEL_ICONS[i]+'.svg';icon.alt='';head.append(icon,PANELS[i]);p.replaceChildren(head,...nodes)}
function drawRoom(s){
  const d=s.board,open=!!d&&$('chat').hidden;
  if(!d){$('room').hidden=true;document.body.classList.remove('boarding');boarded='';focusSeq=-1;yaw=null;return}
  const was=$('room').hidden;$('room').hidden=!open;document.body.classList.toggle('boarding',open);
  const key=JSON.stringify(d);
  if(key!==boarded){boarded=key;
    const next=d.today.find(v=>!v.past&&v.time!=='All day');
    panel(0,[el('p','big',d.time),el('p','dim',d.date),el('h2','','NEXT'),...events(next?[next]:[],'Nothing else today. 🌙')]);
    panel(1,events(d.today,'Nothing on the calendar. ☀️'));
    panel(2,events(d.tomorrow,'Tomorrow is free. 🌿'));
    panel(3,d.tasks.length?d.tasks.map(t=>el('p','','☐ '+t)):[el('p','dim','No to-dos. "Add to-do …"')]);
    panel(4,d.facts.length?d.facts.map(t=>el('span','chip',t)):[el('p','dim','Tell me what you like, and I will remember.')])}
  if(was&&open)layout();
  if(d.seq!==focusSeq){focusSeq=d.seq;angle=0;drag=0;if(yaw!==null)yawBase=yaw;faceTo(d.focus)}
}
function said(text){if(text&&says[says.length-1]!==text){says=[...says,text].slice(-5);panel(5,says.map(t=>el('p','',t)))}}
for(let i=0;i<PANELS.length;i++){$('ring').append(el('section','panel'));$('where').append(el('i'))}
panel(5,[el('p','dim','What I say appears here.')]);
addEventListener('resize',layout);
let from=null;
$('room').addEventListener('pointerdown',e=>{if(e.target.closest('button'))return;from=e.clientX;$('room').classList.add('turning')});
addEventListener('pointermove',e=>{if(from===null)return;drag+=(e.clientX-from)*.35;from=e.clientX;turnRing()});
addEventListener('pointerup',()=>{if(from===null)return;from=null;$('room').classList.remove('turning');const a=angle+drag+(yaw===null?0:yaw-yawBase);faceTo(Math.round(a/STEP))});

// ---------- touches ----------
function wake(){document.body.classList.remove('idle');clearTimeout(idleTimer);idleTimer=setTimeout(()=>document.body.classList.add('idle'),4000)}
addEventListener('pointerdown',wake);wake();
/** The back button: out of chat or screen mode, back to the two of you. */
function goBack(){if(!$('chat').hidden)openChat(false);else if(!$('room').hidden)Android.screen(false)}
document.addEventListener('click',e=>{
  if(e.target.closest('button,input,#bub,.paper,#chat,#room,#call'))return;
  Android.tap();
});
$('see').onclick=e=>{e.stopPropagation();Android.screen(true)};
$('unsee').onclick=e=>{e.stopPropagation();Android.screen(false)};
$('open').onclick=e=>{e.stopPropagation();openChat()};
$('shut').onclick=()=>openChat(false);
$('ask').onsubmit=e=>{e.preventDefault();send()};
$('q').oninput=()=>Android.typing();
$('unreply').onclick=()=>{answering=null;drawReply()};
// Keeps the keyboard up between messages.
$('go').onpointerdown=e=>e.preventDefault();
$('mic').onclick=e=>{e.stopPropagation();Android.mic()};
