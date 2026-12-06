'use strict';
const dhLanguages=[['en','English'],['pt','Português (Brasil)'],['es','Español'],['fr','Français'],['de','Deutsch'],['it','Italiano'],['nl','Nederlands'],['pl','Polski'],['tr','Türkçe'],['ru','Русский'],['uk','Українська'],['ar','العربية'],['hi','हिन्दी'],['id','Bahasa Indonesia'],['th','ไทย'],['vi','Tiếng Việt'],['ko','한국어'],['ja','日本語'],['zh','中文（简体）'],['af','Afrikaans'],['sq','Shqip'],['be','Беларуская'],['bn','বাংলা'],['bg','Български'],['ca','Català'],['hr','Hrvatski'],['cs','Čeština'],['da','Dansk'],['eo','Esperanto'],['et','Eesti'],['fi','Suomi'],['gl','Galego'],['ka','ქართული'],['el','Ελληνικά'],['gu','ગુજરાતી'],['ht','Kreyòl ayisyen'],['he','עברית'],['hu','Magyar'],['is','Íslenska'],['ga','Gaeilge'],['kn','ಕನ್ನಡ'],['lv','Latviešu'],['lt','Lietuvių'],['mk','Македонски'],['ms','Bahasa Melayu'],['mr','मराठी'],['mt','Malti'],['no','Norsk'],['fa','فارسی'],['ro','Română'],['sk','Slovenčina'],['sl','Slovenščina'],['sw','Kiswahili'],['sv','Svenska'],['tl','Filipino'],['ta','தமிழ்'],['te','తెలుగు'],['ur','اردو'],['cy','Cymraeg']];
const dhLocale=()=>prefs.lang==='pt'?'pt-BR':prefs.lang==='en'?'en-US':prefs.lang;
// Translation never rebuilds the page. UI strings and public content have separate bounded caches.
const dhTextCache=new Map(),dhJobs=new Map(),dhFailures=new Map(),dhQueue=[];
let dhActive=null,dhSeq=0,dhLastLang='',dhUIStore={},dhDiskOwner='',dhDiskCache=new Map(),dhDiskTimer=0;
try{dhUIStore=JSON.parse(localStorage.getItem('dh.ui.translations.v2')||'{}')||{}}catch{}
const dhKey=(source,target,text)=>source+'\u0001'+target+'\u0001'+text;
function dhOpenDisk(){
 let owner=typeof account==='string'?account:'';
 if(owner===dhDiskOwner)return;
 clearTimeout(dhDiskTimer);dhDiskOwner=owner;dhDiskCache=new Map();
 if(!owner)return;try{let rows=JSON.parse(localStorage.getItem('dh.postTranslations.v2.'+owner)||'[]');if(Array.isArray(rows))for(let r of rows.slice(-160))if(Array.isArray(r)&&typeof r[0]==='string'&&typeof r[1]==='string')dhDiskCache.set(r[0],r[1])}catch{}
}
function dhDiskSave(key,value){
 dhOpenDisk();if(!dhDiskOwner||key.length+value.length>24000)return;
 dhDiskCache.delete(key);dhDiskCache.set(key,value);
 while(dhDiskCache.size>160)dhDiskCache.delete(dhDiskCache.keys().next().value);
 clearTimeout(dhDiskTimer);let owner=dhDiskOwner;dhDiskTimer=setTimeout(()=>{if(owner!==dhDiskOwner)return;let rows=[...dhDiskCache],json=JSON.stringify(rows);while(json.length>240000&&rows.length){rows.shift();json=JSON.stringify(rows)}try{localStorage.setItem('dh.postTranslations.v2.'+owner,json)}catch{}},350);
}
function dhCached(source,target,text,ui){
 let key=dhKey(source,target,text);
 if(dhTextCache.has(key))return dhTextCache.get(key);
 if(!ui){dhOpenDisk();if(dhDiskCache.has(key))return dhDiskCache.get(key)}
 return undefined;
}
function dhUI(text){
 if(typeof text!=='string'||!text.trim()||!native?.translateText)return text;
 let lang=prefs.lang,dict=dhUIStore[lang]||(dhUIStore[lang]={});
 if(Object.prototype.hasOwnProperty.call(dict,text))return dict[text];
 dhRequest('en',lang,text,true,result=>{
  if(result===text)return;
  dict[text]=result;
  if(Object.keys(dict).length>600)delete dict[Object.keys(dict)[0]];
  try{localStorage.setItem('dh.ui.translations.v2',JSON.stringify(dhUIStore))}catch{}
  if(prefs.lang===lang)dhApplyUI(text,result);
 });
 return text;
}
// Only change exact UI labels and attributes, not user content, inputs or entire screen HTML.
function dhApplyUI(original,translated){
 if(!document.body||!original||original===translated)return;
 const skip='.social-post .post-body,.cm-caption,.cm-bubble,.reader-body,.story-main,.discord-about p,.discord-profile h1,.settings-identity,.avatar,.cm-person,.editor-preview,.story-label,script,style,textarea,input';
 const selector='button,label,h1,h2,h3,small,option,summary,.settings-description b,.settings-description small,.settings-intro b,.settings-state,.note,.empty,.select-trigger';
 const visited=new Set();
 for(const el of document.querySelectorAll(selector)){
  if(el.closest(skip))continue;
  const walker=document.createTreeWalker(el,NodeFilter.SHOW_TEXT);let node;
  while(node=walker.nextNode()){
   if(visited.has(node)||node.parentElement?.closest(skip))continue;visited.add(node);
   let v=node.nodeValue,m=v.match(/^(\s*)([\s\S]*?)(\s*)$/);
   if(m&&m[2]===original)node.nodeValue=m[1]+translated+m[3];
  }
 }
 for(const el of document.querySelectorAll('[placeholder],[aria-label],[title]')){
  if(el.closest('.social-post .post-body,.cm-caption,.cm-bubble,.reader-body'))continue;
  for(let attr of ['placeholder','aria-label','title'])if(el.getAttribute(attr)===original)el.setAttribute(attr,translated);
 }
}
function dhRequest(source,target,text,ui,done){
 if(!native?.translateText||!text.trim()||text.length>7000||source===target){done(text);return}
 let key=dhKey(source,target,text),hit=dhCached(source,target,text,ui);
 if(hit!==undefined){done(hit);return}
 if((dhFailures.get(key)||0)>Date.now()){done(text);return}
 let old=dhJobs.get(key);if(old){if(!ui&&old.callbacks.length<60)old.callbacks.push(done);return}
 if(dhQueue.length>=180){done(text);return}
 let job={id:String(++dhSeq),key,source,target,text,ui,owner:typeof account==='string'?account:'',callbacks:[done]};
 dhJobs.set(key,job);
 // Visible content has priority, in viewport order; UI labels are not allowed to starve it.
 if(ui)dhQueue.push(job);else {let i=dhQueue.findIndex(x=>x.ui);if(i<0)dhQueue.push(job);else dhQueue.splice(i,0,job)}
 dhPump();
}
function dhPump(){
 if(dhActive)return;
 while(dhQueue.length){
  let j=dhQueue.shift();
  if(j.target!==prefs.lang||(!j.ui&&j.owner!==(typeof account==='string'?account:''))){dhJobs.delete(j.key);continue}
  dhActive=j;
  j.timer=setTimeout(()=>dhFinish(j,j.text,false),165000);
  try{native.translateText(j.id,j.source,j.target,j.text)}catch{dhFinish(j,j.text,false)}
  return;
 }
}
function dhFinish(j,value,ok){
 if(dhActive!==j)return;clearTimeout(j.timer);dhJobs.delete(j.key);dhActive=null;
 if(ok){
  dhFailures.delete(j.key);dhTextCache.set(j.key,value);
  if(!j.ui&&j.owner===(typeof account==='string'?account:''))dhDiskSave(j.key,value);
 }else{
  dhFailures.set(j.key,Date.now()+60000);
  if(dhFailures.size>350)dhFailures.delete(dhFailures.keys().next().value)
 }
 if(dhTextCache.size>350)dhTextCache.delete(dhTextCache.keys().next().value);
 for(const fn of j.callbacks)try{fn(value)}catch{}
 dhPump();
}
function dhTranslationEvent(e,s){if(e!=='translation')return false;try{let v=JSON.parse(s),j=dhActive;if(j&&v.id===j.id)dhFinish(j,v.ok?String(v.text):j.text,!!v.ok)}catch{}return true}
const dhPostSelector='.social-post .post-body h3,.social-post .post-body p,.story-label,.story-main h1,#storyText .story-summary-paragraph,#storyText .story-section-title,#storyText .story-table-cell,.reader-article h1,.reader-text,.cm-caption-text,.public-profile .cm-post p';
const dhNodes=new WeakMap();let dhObserver=null;
function dhPaint(el,state,value,animate){
 if(!el.isConnected||dhNodes.get(el)!==state||prefs.lang!==state.lang)return;
 state.translated=value;el.classList.remove('dh-translating');el.removeAttribute('aria-busy');
 if(state.showOriginal||el.textContent===value)return;
 // Text stays in place during loading. One atomic replacement; no layout teardown.
 if(el.classList.contains('story-summary-paragraph'))el.innerHTML=storyEmphasis(value,el.closest('#storyText')?.dataset.title||'');else el.textContent=value;
 if(animate&&typeof el.animate==='function'&&!matchMedia('(prefers-reduced-motion: reduce)').matches)el.animate([{opacity:.25},{opacity:1}],{duration:220,easing:'ease-out'});
 let box=el.closest('.social-post,.cm-social-post,.reader-article,.story-main,.public-profile .cm-post');
 if(box&&value!==state.original)dhTranslationToggle(box);
}
function dhTranslateNode(el){
 let state=dhNodes.get(el);if(!state||state.lang!==prefs.lang||state.started)return;
 state.started=true;
 let cached=dhCached('auto',state.lang,state.original,false);
 if(cached!==undefined){dhPaint(el,state,cached,false);return}
 el.classList.add('dh-translating');el.setAttribute('aria-busy','true');
 dhRequest('auto',state.lang,state.original,false,value=>dhPaint(el,state,value,true));
}
function dhTranslationToggle(box){
 if(box.closest('#storyDialog')||box.querySelector('.dh-original-toggle'))return;
 let b=document.createElement('button');b.type='button';b.className='dh-original-toggle';b.textContent=prefs.lang==='pt'?'Ver original':t('See original');b.title='Powered by Google Translate';
 b.onclick=()=>{
  let states=[...box.querySelectorAll(dhPostSelector)].map(el=>[el,dhNodes.get(el)]).filter(x=>x[1]?.translated!==null&&x[1]?.translated!==undefined);
  let original=!states.every(x=>x[1].showOriginal);
  for(let [el,s] of states){s.showOriginal=original;let value=original?s.original:s.translated;if(el.classList.contains('story-summary-paragraph'))el.innerHTML=storyEmphasis(value,el.closest('#storyText')?.dataset.title||'');else el.textContent=value}
  b.textContent=original?(prefs.lang==='pt'?'Ver tradução':t('See translation')):(prefs.lang==='pt'?'Ver original':t('See original'));
 };
 box.append(b)
}
function dhScan(){
 if(!native?.translateText)return;
 if(dhLastLang!==prefs.lang){dhLastLang=prefs.lang;if(dhObserver)dhObserver.disconnect();dhObserver=null}
 if(!dhObserver&&'IntersectionObserver'in window)dhObserver=new IntersectionObserver(entries=>{for(let e of entries)if(e.isIntersecting){dhObserver.unobserve(e.target);dhTranslateNode(e.target)}},{rootMargin:'100px'});
 for(let el of document.querySelectorAll(dhPostSelector)){
  if(!el.getClientRects().length)continue;
  let state=dhNodes.get(el),value=el.textContent;
  if(state&&state.lang===prefs.lang&&(value===state.original||value===state.translated))continue;
  let original=state&&(value===state.original||value===state.translated)?state.original:value;
  if(!original.trim())continue;
  let next={lang:prefs.lang,original,translated:null,showOriginal:false,started:false};
  dhNodes.set(el,next);el.classList.remove('dh-translating');el.removeAttribute('aria-busy');
  if(value!==original)el.textContent=original;
  let hit=dhCached('auto',next.lang,original,false);
  if(hit!==undefined){next.started=true;dhPaint(el,next,hit,false)}
  else if(dhObserver)dhObserver.observe(el);else dhTranslateNode(el);
 }
}
document.addEventListener('DOMContentLoaded',()=>{
 let scheduled=false;
 const schedule=()=>{if(scheduled)return;scheduled=true;queueMicrotask(()=>{scheduled=false;dhScan()})};
 let observer=new MutationObserver(schedule);
 observer.observe(document.body,{childList:true,subtree:true,characterData:true,attributes:true,attributeFilter:['open','hidden']});
 dhScan();
});
