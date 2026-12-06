'use strict';
(function(){
 const splash=$('#startup');requestAnimationFrame(()=>{setTimeout(()=>{splash.classList.add('startup-out');setTimeout(()=>splash.remove(),250)},650)});
 const indicator=$('#pullIndicator');let start=null,dist=0,refreshing=false;
 function resetPull(){start=null;dist=0;indicator.classList.remove('visible');indicator.style.transform='';}
 document.addEventListener('touchstart',e=>{if(!account||document.body.classList.contains('locked')||readerOpen()||document.querySelector('dialog[open]')||window.scrollY>2||refreshing||e.touches.length!==1||e.target.closest('input,textarea,.stories,.source-grid'))return;start={x:e.touches[0].clientX,y:e.touches[0].clientY};dist=0},{passive:true});
 document.addEventListener('touchmove',e=>{if(!start||e.touches.length!==1)return;let dy=e.touches[0].clientY-start.y,dx=e.touches[0].clientX-start.x;if(dy<0||Math.abs(dx)>Math.max(14,dy)){resetPull();return}if(dy<12)return;dist=Math.min(110,dy*.58);if(e.cancelable)e.preventDefault();indicator.classList.add('visible');indicator.style.transform='translate(-50%,'+Math.min(70,dist)+'px)';indicator.textContent=t(dist>=70?'Release to refresh':'Pull to refresh')},{passive:false});
 document.addEventListener('touchend',()=>{if(!start)return;if(dist>=70){refreshing=true;indicator.textContent=t('Refreshing…');if(page==='home'){if(!busy.portfolio)fetchFeed('portfolio');loadNews()}else if(page==='jobs'){if(!busy.jobs)fetchFeed('jobs')}else if(page==='community'){cmRefresh()}else if(page==='profile')cmOwnRefresh();else if(page==='settings')checkUpdate();else render();setTimeout(()=>{refreshing=false;resetPull()},850)}else resetPull()},{passive:true});
 document.addEventListener('touchcancel',resetPull,{passive:true});
})();
let storyFrame=0,storyElapsed=0,storyLast=0,storyPaused=false,storyPress=null;
function beginStoryClock(){cancelAnimationFrame(storyFrame);storyElapsed=0;storyLast=0;storyPaused=false;const current=$('.story-progress .current');if(!current)return;current.innerHTML='<i></i>';let bar=current.firstChild;
 function tick(now){if(!$('#storyDialog').open||storyIndex<0)return;if(storyLast&&!storyPaused&&!document.hidden)storyElapsed+=Math.min(now-storyLast,100);storyLast=now;bar.style.transform='scaleX('+Math.min(1,storyElapsed/18000)+')';if(storyElapsed>=18000){openStory(storyIndex+1);return}storyFrame=requestAnimationFrame(tick)}storyFrame=requestAnimationFrame(tick);
}
(function(){let d=$('#storyDialog');d.addEventListener('close',()=>cancelAnimationFrame(storyFrame));
 d.addEventListener('pointerdown',e=>{if(e.target.closest('button,a'))return;storyPress={x:e.clientX,y:e.clientY,time:performance.now()};storyPaused=true});
 function resume(e){storyPaused=false;let p=storyPress;storyPress=null;if(!p||e.type==='pointercancel')return;let elapsed=performance.now()-p.time,dx=e.clientX-p.x,dy=e.clientY-p.y;if(elapsed<260&&Math.abs(dx)<15&&Math.abs(dy)<15){let r=d.getBoundingClientRect();if(e.clientX<r.left+r.width*.33)openStory(Math.max(0,storyIndex-1));else if(e.clientX>r.left+r.width*.67)openStory(storyIndex+1)}}
 d.addEventListener('pointerup',resume);d.addEventListener('pointercancel',resume);
})();
