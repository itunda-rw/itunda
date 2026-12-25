// Draws what the app says: the chat, which is home, and calls.
const $=id=>document.getElementById(id);
function el(tag,cls,text){const e=document.createElement(tag);if(cls)e.className=cls;if(text)e.textContent=text;return e}
let drawn='',portraitUrl='cat/face.webp';

function render(s){
  mode=s.mode;expr=s.expr;talk=s.talk;window.thinking=s.busy;window.busyNow=s.busy;
  $('bub').textContent=s.bubble;$('heard').textContent=s.heard;$('status').textContent=s.status;
  $('bar').hidden=s.progress<0;$('bar').firstChild.style.width=s.progress+'%';
  $('cbar').hidden=s.progress<0;$('cbar').firstChild.style.width=s.progress+'%';
  const picks=s.choices;
  for(const box of[$('choices'),$('picks')])box.replaceChildren(...picks.map(c=>{const b=el('button','',c.label);b.onclick=e=>{e.stopPropagation();Android.choose(c.id)};return b}));
  document.body.classList.toggle('talkonly',!s.words);
  drawCall(s);drawChat(s);
  const t=s.story;$('story').style.display=t?'flex':'none';
  if(t){$('story').querySelector('.ic').textContent=t.icon;$('story').querySelector('h1').textContent=t.title;$('story').querySelector('.paper').textContent=t.text;const p=$('story').querySelector('img');p.hidden=!t.photo;if(t.photo)p.src=t.photo;$('story').querySelector('.ic').hidden=!!t.photo}
}

// ---------- calls ----------
let callSince=0,calling=false;
function drawCall(s){
  calling=!!s.call;callSince=s.since;
  // The chat is home: it steps aside for a call and comes back after it.
  if($('chat').hidden!==calling)openChat(!calling);
  $('call').hidden=!calling;document.body.classList.toggle('calling',calling);document.body.classList.toggle('video',s.call==='video');
  $('mute').classList.toggle('off',!!s.muted);tickCall();
}
function tickCall(){if(!calling)return;const t=Math.max(0,Math.floor((Date.now()-callSince)/1000));
  $('calltime').textContent=(document.body.classList.contains('video')?'영상통화 ':'음성통화 ')+Math.floor(t/60)+':'+String(t%60).padStart(2,'0')}
setInterval(tickCall,1000);
for(const[id,video]of[['hcall',false],['hvideo',true]])$(id).onclick=e=>{e.stopPropagation();Android.call(video)};
$('mute').onclick=e=>{e.stopPropagation();Android.mute()};$('flip').onclick=e=>{e.stopPropagation();Android.flip()};
$('look').onclick=e=>{e.stopPropagation();Android.look()};$('hang').onclick=e=>{e.stopPropagation();Android.choose('hangup')};

// ---------- chat ----------
const clock=at=>new Date(at).toLocaleTimeString('ko-KR',{hour:'numeric',minute:'2-digit'});
const day=at=>new Date(at).toLocaleDateString('ko-KR',{year:'numeric',month:'long',day:'numeric',weekday:'long'});
function portrait(){const e=el('div','face');if(portraitUrl)e.style.backgroundImage='url('+portraitUrl+')';return e}
function drawChat(s){
  const list=s.chat,typing=(s.busy&&s.typing)||s.composing;
  $('presence').textContent=typing?'입력 중…':s.status||'online';
  const key=JSON.stringify([list,typing]);if(key===drawn)return;drawn=key;
  const rows=[];let lastDay='',lastMe=null;
  list.forEach((m,i)=>{
    if(day(m.at)!==lastDay){lastDay=day(m.at);lastMe=null;rows.push(el('div','day',lastDay))}
    const next=list[i+1],row=el('div','msg'+(m.me?' me':'')),col=el('div','col'),lineEl=el('div','line'),bubble=el('p');
    if(m.quote){const q=el('span','quote');
      // Who is being answered, seen from the phone's owner.
      q.append(el('b','',m.quoteMine?(m.me?'나에게 답장':'회원님에게 답장'):(m.me?'Jason에게 답장':'나에게 답장')),el('span','',m.quote));bubble.append(q)}
    if(m.photo){const pic=el('img','pic');pic.src='file://'+m.photo;pic.alt='Photo';pic.onload=()=>{$('log').scrollTop=$('log').scrollHeight};bubble.append(pic)}
    bubble.append(m.text);if(!m.photo)swipeable(row,bubble,m);lineEl.append(bubble);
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
function openChat(on=true){$('chat').hidden=!on;document.body.classList.toggle('chatting',on);Android.chat(on);if(on){drawn='';$('log').scrollTop=$('log').scrollHeight}else $('q').blur()}
document.body.classList.add('chatting');

// ---------- touches ----------
// A tap on him during a call makes him stop talking.
document.addEventListener('click',e=>{if(!e.target.closest('button,input,#bub,.paper,#chat,#call'))Android.tap()});
$('ask').onsubmit=e=>{e.preventDefault();send()};
$('q').oninput=()=>Android.typing();
$('plus').onclick=()=>Android.attach();
$('unreply').onclick=()=>{answering=null;drawReply()};
// Keeps the keyboard up between messages.
$('go').onpointerdown=e=>e.preventDefault();
