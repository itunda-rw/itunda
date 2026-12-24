// Makes Jason act out a conversation: reactions, nods, a closer look, subtitles and lips on the voice.
(()=>{
const el=id=>document.getElementById(id),now=()=>performance.now();
let state=null,felt=null,feltUntil=0,feltId=0,line='',hearingYou=0,shown='',shownAt=0,nodFrom=0;
// These drawings already have their own hearts, confetti or marks around them.
const DRAWN=new Set(['party','love','sleep','sorry','excited','curious','joke']);
const show=window.render;
// The little label under him names the mood when the drawing shows one.
const LABELS={wave:'Happy',cry:'Sad',wipe:'Sad',curious:'Curious',joke:'Joking',think:'Thinking...',listen:'Listening'};
// What floats up beside him, drawn with itunda's art where it has some.
const ART={'🎉':'party','🤒':'sick','☕':'coffee','🍜':'food','💗':'heart','📅':'calendar','💧':'water'};
const nodNow=()=>{nodFrom=now()};
function pop(emoji){for(let i=0;i<7;i++){const s=document.createElement('span');s.className='pop';if(ART[emoji]){const i=document.createElement('img');i.src='icons/'+ART[emoji]+'.svg';i.alt='';s.append(i)}else s.textContent=emoji;
  s.style.left=(i%2?80+Math.random()*9:2+Math.random()*9)+'%';s.style.top=(14+Math.random()*34)+'%';s.style.animationDelay=i*.11+'s';s.style.fontSize=(26+Math.random()*18)+'px';
  document.body.append(s);setTimeout(()=>s.remove(),3200)}}
function act(){
  if(!state)return;const t=now(),reacting=t<feltUntil,attending=t<hearingYou;
  mode=state.mode;
  expr=state.expr;
  window.pose=state.call?'excited':reacting?felt.pose:attending&&!state.busy?'listen':null;
  // Full frame rate while he reacts; slower only while quietly thinking, to leave power for the answer.
  window.thinking=state.busy&&!reacting;
  const pose=window.pose||(state.expr==='Thinking'?'think':state.mode==='Wave'?'curious':null);
  // Messages about downloads and the like matter more than a mood.
  const quiet=!state.status||state.status==='👂 Listening',mood=quiet?(LABELS[pose]?pose:state.status?'listen':''):'';
  if(mood)el('status').dataset.mood=mood;else delete el('status').dataset.mood;
  el('status').textContent=mood?LABELS[mood]:state.status;
  const text=line||state.bubble;
  if(text!==shown){shown=text;shownAt=t}
  const old=!line&&!state.busy&&!state.choices.length&&t-shownAt>Math.max(7000,shown.length*90);
  el('bub').textContent=old?'':shown;
  // Screen mode has no speech bubble, so what he is saying runs under the pictures.
  el('bsay').textContent=state.board?line:'';
  if(line)said(line);
}
window.render=s=>{show(s);state=s;
  if(s.feel&&s.feel.id!==feltId){feltId=s.feel.id;felt=s.feel;feltUntil=now()+3200;if(!DRAWN.has(felt.pose))pop(felt.emoji);nodNow()}
  act()};
window.lip=v=>{window.level=v;window.lipAt=now()};
window.caption=text=>{line=text;act()};
window.attend=on=>{if(on&&now()>hearingYou)nodNow();hearingYou=on?now()+16000:0;act()};
setInterval(()=>{act();if(now()<hearingYou&&now()-nodFrom>2600)nodNow()},250);
(function move(){const t=(now()-nodFrom)/1000;window.nod=t<1?Math.sin(t*Math.PI*4)*.022*(1-t):0;requestAnimationFrame(move)})();
})();
