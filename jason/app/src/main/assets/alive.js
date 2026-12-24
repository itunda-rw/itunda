// Makes Jason act out a conversation: reactions, nods, a closer look, subtitles and lips on the voice.
(()=>{
const el=id=>document.getElementById(id),now=()=>performance.now();
let state=null,felt=null,feltUntil=0,feltId=0,line='',hearingYou=0,shown='',shownAt=0,nodFrom=0;
const show=window.render;
const nodNow=()=>{nodFrom=now()};
function pop(emoji){for(let i=0;i<7;i++){const s=document.createElement('span');s.className='pop';s.textContent=emoji;
  s.style.left=(i%2?80+Math.random()*9:2+Math.random()*9)+'%';s.style.top=(14+Math.random()*34)+'%';s.style.animationDelay=i*.11+'s';s.style.fontSize=(26+Math.random()*18)+'px';
  document.body.append(s);setTimeout(()=>s.remove(),3200)}}
function act(){
  if(!state)return;const t=now(),reacting=t<feltUntil,attending=t<hearingYou;
  mode=reacting?felt.mode:state.mode;
  expr=reacting?felt.expr:attending?'Smile':state.expr;
  // Come closer to talk face to face; step back for gestures that need the whole body.
  close=!state.story&&!document.body.classList.contains('chatting')&&!state.board&&mode==='Stand'&&(state.talk||state.busy||attending||reacting||line!=='');
  // Full frame rate while he reacts; slower only while quietly thinking, to leave power for the answer.
  window.thinking=state.busy&&!reacting;
  const text=line||state.bubble;
  if(text!==shown){shown=text;shownAt=t}
  const old=!line&&!state.busy&&!state.choices.length&&t-shownAt>Math.max(7000,shown.length*90);
  el('bub').textContent=old?'':shown;
  // Screen mode has no speech bubble, so what he is saying runs under the pictures.
  el('bsay').textContent=line;
}
window.render=s=>{show(s);state=s;
  if(s.feel&&s.feel.id!==feltId){feltId=s.feel.id;felt=s.feel;feltUntil=now()+3200;pop(felt.emoji);nodNow()}
  act()};
window.lip=v=>{window.level=v;window.lipAt=now()};
window.caption=text=>{line=text;act()};
window.attend=on=>{if(on&&now()>hearingYou)nodNow();hearingYou=on?now()+16000:0;act()};
setInterval(()=>{act();if(now()<hearingYou&&now()-nodFrom>2600)nodNow()},250);
(function move(){const t=(now()-nodFrom)/1000;window.nod=t<1?Math.sin(t*Math.PI*4)*.022*(1-t):0;requestAnimationFrame(move)})();
})();
