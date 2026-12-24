// Jason himself: one drawing per pose, brought to life with breathing, blinking, hops and a moving mouth.
let mode='Stand',expr='Auto',talk=false;
(()=>{
const cv=document.getElementById('c'),g=cv.getContext('2d');
const art={};
for(const n of['neutral','blink','talk1','talk2','wink','blush','excited','cry','wave','wipe','curious','listen','joke','worried','bow','sorry','love','surprised','think','sleep','party'])
  (art[n]=new Image()).src='cat/'+n+'.webp';
// The box every drawing was cut to, and where his feet and middle are in it.
const BOX={w:596,h:630,feet:615,mid:298};
const SLEEP_AFTER=120000;
let shown='neutral',changedAt=0,activeAt=performance.now(),blinkAt=2000,winkAt=9000,tappedUntil=0,drawnAt=0;

function pick(ms){
  const lips=window.lipAt&&ms-window.lipAt<400,speaking=lips||talk;
  if(window.pose||speaking||window.busyNow||mode!=='Stand'||expr!=='Auto')activeAt=ms;
  if(ms<tappedUntil)return'excited';
  if(window.pose)return window.pose;
  if(expr==='Thinking')return'think';
  if(mode==='Wave')return'curious';
  if(speaking){const v=lips?window.level:(Math.sin(ms/70)+1)/2.6;return v>.45?'talk2':v>.1?'talk1':'neutral'}
  if(ms-activeAt>SLEEP_AFTER)return'sleep';
  if(ms>winkAt+900)winkAt=ms+9000+Math.random()*14000;
  if(ms>winkAt)return'wink';
  if(ms>blinkAt+140)blinkAt=ms+1800+Math.random()*3500;
  return ms>blinkAt?'blink':'neutral';
}

// Frames that only change his face, so swapping between them should not make him bounce.
const STILL=new Set(['neutral','blink','talk1','talk2','wink']);
function frame(ms){
  requestAnimationFrame(frame);
  if(ms-drawnAt<(window.thinking?250:32))return;drawnAt=ms;
  const r=Math.min(2,devicePixelRatio||1),W=cv.clientWidth,H=cv.clientHeight;if(!W||!H)return;
  if(cv.width!==Math.round(W*r)||cv.height!==Math.round(H*r)){cv.width=Math.round(W*r);cv.height=Math.round(H*r)}
  g.setTransform(r,0,0,r,0,0);g.clearRect(0,0,W,H);
  const next=pick(ms);
  if(next!==shown){if(!(STILL.has(next)&&STILL.has(shown)))changedAt=ms;shown=next}
  const img=art[shown];if(!img.complete||!img.naturalWidth)return;
  const t=ms/1000,small=H<500,s=Math.min(W*.82/BOX.w,H*(small?.96:.6)/BOX.h),floor=H*(small?.98:.68);
  const since=(ms-changedAt)/1000,squash=since<.45?Math.sin(since*Math.PI*4.4)*.05*(1-since/.45):0;
  const breath=Math.sin(t*(shown==='sleep'?1.4:2.2))*.008;
  const happy=shown==='excited'||shown==='party',hop=happy?Math.abs(Math.sin(t*6))*22*s:0;
  const tilt=shown==='sleep'?0:Math.sin(t*.7)*.012+(window.nod||0)*1.6+(shown==='wave'?Math.sin(t*7)*.02:0);
  g.translate(W/2,floor-hop+(window.nod||0)*BOX.h*s);g.rotate(tilt);g.scale(s*(1+squash-breath*.5),s*(1-squash+breath));
  g.drawImage(img,-BOX.mid,-BOX.feet);
}
cv.addEventListener('click',()=>{if(window.lookDragged||document.getElementById('app').classList.contains('telling'))return;tappedUntil=activeAt=performance.now()+1500});
requestAnimationFrame(frame);
})();
