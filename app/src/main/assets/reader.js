'use strict';
let readerState=null,readerCache=new Map();
function readerOpen(){return !!readerState}
function openReader(x,k){if(x.devhubJob){readerCache.set(String(x.id),{text:x.body,author:x.author,blocks:[{type:'text',text:x.body}]})}
 readerState={x,k,scroll:window.scrollY,loading:!readerCache.has(String(x.id)),error:''};
 document.body.classList.add('reader-open');$('#postReader').hidden=false;drawReader();$('#postReader').scrollTop=0;
 if(readerState.loading&&native)native.detail(String(x.id));else if(readerState.loading){readerState.loading=false;readerState.error=t('Source unavailable');drawReader()}
}
function closeReader(){
 if(!readerState)return;let y=readerState.scroll;readerState=null;document.body.classList.remove('reader-open');$('#postReader').hidden=true;$('#postReader').innerHTML='';requestAnimationFrame(()=>window.scrollTo(0,y));
}
function drawReader(){
 if(!readerState)return;let {x,k,loading,error}=readerState,d=readerCache.get(String(x.id)),blocks=d?.blocks||[],author=d?.author||x.author||'DevForum';
 let body=blocks.length?blocks.map(b=>b.type==='image'&&safeImage(b.url)&&b.url.startsWith('https://')?'<figure><img class="reader-media" loading="lazy" decoding="async" src="'+esc(b.url)+'" alt="'+esc(b.alt||'')+'"></figure>':b.type==='text'?'<p class="reader-text">'+esc(cleanDisplayText(b.text))+'</p>':'').join(''):'';
 if(!x.devhubJob&&Array.isArray(d?.story_blocks)&&d.story_blocks.some(b=>['image','video','code','table'].includes(b.type))){body=d.story_blocks.map(b=>b.type==='text'?'<p class="reader-text">'+esc(cleanDisplayText(b.text))+'</p>':b.type==='heading'?'<h2>'+esc(b.text)+'</h2>':b.type==='code'?'<div class="story-code-block" dir="ltr"><div class="story-code-label">Code</div><pre><code>'+storyCode(b.text)+'</code></pre></div>':b.type==='table'?storyTableHTML(b.rows||[]):b.type==='image'||b.type==='video'?'<figure class="reader-forum-media">'+storyMediaHTML(b)+'</figure>':'').join('')||body}
 if(!body&&!loading)body='<p class="reader-text">'+esc(cleanDisplayText(d?.text||x.excerpt||error||t('Source unavailable')))+'</p>';
 if(loading)body=(x.excerpt?'<p class="reader-text">'+esc(cleanDisplayText(x.excerpt))+'</p>':'')+'<div class="reader-skeleton"></div><p class="note">'+esc(t('Loading details…'))+'</p>';
 if(error)body+='<p class="note danger">'+esc(error)+'</p>';
 if(safeImage(x.image)&&x.image.startsWith('https://')&&!blocks.some(b=>b.url===x.image)&&!blocks.some(b=>b.type==='image')&&!d?.story_blocks?.some(b=>b.type==='image'||b.type==='video'))body='<figure><img class="reader-media" src="'+esc(x.image)+'" alt=""></figure>'+body;
 $('#postReader').innerHTML='<div class="reader-top"><button type="button" class="icon-btn" data-action="readerBack" aria-label="'+esc(t('Back'))+'"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M19 12H5m7-7-7 7 7 7"/></svg></button><b>'+esc(t(x.devhubJob?'Recruitment':'Publication'))+'</b>'+iconButton('socialShare','share','Share','data-url="'+esc(x.url)+'"')+'</div><article class="reader-article"><div class="post-header">'+(safeImage(x.avatar)?'<img class="avatar" src="'+esc(x.avatar)+'" alt="">':'<div class="avatar">'+esc(author.slice(0,1).toUpperCase())+'</div>')+'<div class="post-author"><b>'+esc(author)+'</b><small>'+esc(x.devhubJob?'DevHub':'DevForum')+' · '+esc(date(x.date))+'</small></div></div><h1>'+esc(cleanDisplayText(x.title))+'</h1><div class="reader-body">'+(x.devhubJob?marketJobInfo(x):'')+body+'</div><div class="stack reader-actions">'+bt(x.devhubJob?'Contact recruiter':'Tap to view original post','external','primary','data-url="'+esc(x.url)+'"')+(x.devhubJob&&x.author_id===cm.profile?.id?cmBtn('cmJobEdit','Edit recruitment',cmData(x.jobId))+cmBtn('cmJobClose','Close recruitment',cmData(x.jobId),'danger'):'')+(k==='jobs'?bt('Import as commission','readerImport',''):'')+'</div></article>';
 $('#postReader').querySelectorAll('img.reader-media').forEach(img=>img.addEventListener('error',()=>{let fig=img.parentElement;fig.textContent=t('Image unavailable');fig.classList.add('reader-image-error')},{once:true}));
}
function readerEvent(e,s){
 if(e==='detail'){try{let d=JSON.parse(s);detailCache[d.id]=d.text;readerCache.set(String(d.id),d);if(readerCache.size>30)readerCache.delete(readerCache.keys().next().value);if(readerState&&String(readerState.x.id)===String(d.id)){readerState.loading=false;drawReader();return true}}catch{}}
 if(e==='detailError'&&readerState){readerState.loading=false;readerState.error=s||t('Source unavailable');drawReader();return true}return false;
}
