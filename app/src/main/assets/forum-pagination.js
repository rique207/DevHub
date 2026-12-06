'use strict';
// Cursor and request state belong to the public DevForum feed, not Supabase.
let forumPager={next:null,request:null,error:'',initialized:false,seq:0,fingerprints:new Set(),emptyPages:0},forumPageObserver=null,forumPageFrame=0;
function forumPageTranslations(){Object.assign(pt,{'Loading more posts…':'A carregar mais publicações…','Could not load more posts':'Não foi possível carregar mais publicações','Retry loading':'Tentar novamente','All available publications loaded':'Todas as publicações disponíveis foram carregadas','Load more posts':'Carregar mais publicações'})}
function forumPageVisible(){return account&&page==='home'&&feedTab!=='saved'&&!document.body.classList.contains('locked')&&!readerOpen()&&!document.querySelector('dialog[open]')&&!document.hidden}
function forumMerge(existing,rows){let seen=new Set(),out=[];for(const x of [...(existing||[]),...rows]){let id=String(x?.id??'');if(id&&!seen.has(id)){seen.add(id);out.push(x)}}return out}
function forumFooterContent(){
 if(forumPager.error)return '<div class="forum-more-error"><p class="note">'+esc(t('Could not load more posts'))+'</p>'+bt('Retry loading','forumLoadMore','flat')+'</div>';
 if(forumPager.request)return '<span class="forum-page-spinner" aria-hidden="true"></span><small>'+esc(t('Loading more posts…'))+'</small>';
 if(forumPager.initialized&&forumPager.next===-1)return '<span class="forum-page-end-mark"></span><small>'+esc(t('All available publications loaded'))+'</small>';
 return bt(forumPager.emptyPages>=5?'Search more posts':'Load more posts','forumLoadMore','flat');
}
function forumFooter(){return '<div id="forumPagination" class="forum-pagination" role="status" aria-live="polite">'+forumFooterContent()+'</div>'}
function forumUpdateFooter(){let el=$('#forumPagination');if(el)el.innerHTML=forumFooterContent();forumObserve()}
function forumRequest(pageNumber,reset=false){
 if(!native||typeof native.portfolioPage!=='function'||forumPager.request||!Number.isInteger(pageNumber)||pageNumber<0)return;
 if(reset){forumPager.emptyPages=0;forumPager.fingerprints.clear();forumPager.next=null;forumPager.initialized=false}
 let request=String(++forumPager.seq);forumPager.error='';forumPager.request={id:request,page:pageNumber,reset};busy.portfolio=true;errors.portfolio='';forumUpdateFooter();
 native.portfolioPage(request,pageNumber);
}
function forumRefresh(){if(!native||typeof native.portfolioPage!=='function')return false;if(!forumPager.request)forumRequest(0,true);return true}
function forumLoadMore(manual=false){
 if(!forumPageVisible()||forumPager.request||!manual&&(forumPager.error||forumPager.emptyPages>=5)||forumPager.initialized&&forumPager.next===-1)return;if(manual)forumPager.emptyPages=0;
 forumRequest(forumPager.initialized?forumPager.next:0,!forumPager.initialized);
}
function forumObserve(){
 forumPageObserver?.disconnect();let footer=$('#forumPagination');if(!footer||!forumPageVisible()||forumPager.request||forumPager.error||forumPager.emptyPages>=5||forumPager.initialized&&forumPager.next===-1)return;
 if('IntersectionObserver'in window){forumPageObserver=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting))forumLoadMore()},{rootMargin:'0px 0px 700px 0px'});forumPageObserver.observe(footer)}else forumSchedule();
}
function forumSchedule(){if(forumPageFrame)return;forumPageFrame=requestAnimationFrame(()=>{forumPageFrame=0;let el=$('#forumPagination');if(el&&forumPageVisible()&&el.getBoundingClientRect().top<innerHeight+700)forumLoadMore()})}
function forumPageEvent(e,s){
 if(e!=='portfolioPage'&&e!=='portfolioPageError')return false;
 let data;try{data=JSON.parse(s)}catch{return true}let req=forumPager.request;if(!req||req.id!==String(data.request)||req.page!==Number(data.page))return true;
 forumPager.request=null;busy.portfolio=false;
 if(e==='portfolioPageError'||!Array.isArray(data.items)){forumPager.error=String(data.message||'Network error');forumUpdateFooter();return true}
 const old=feed.portfolio||[],oldIds=new Set(old.map(x=>String(x.id))),repeated=!!data.fingerprint&&forumPager.fingerprints.has(data.fingerprint);if(data.fingerprint)forumPager.fingerprints.add(data.fingerprint);
 const next=Number(data.next);forumPager.next=!repeated&&Number.isInteger(next)&&next>req.page?next:-1;forumPager.initialized=true;forumPager.error='';
 feed.portfolio=forumMerge(req.reset?[]:old,data.items);errors.portfolio='';let added=data.items.filter(x=>(req.reset||!oldIds.has(String(x.id)))&&forumMatches(x));forumPager.emptyPages=added.length?0:forumPager.emptyPages+1;
 // Cache only the first page, while retaining all loaded posts in memory.
 if(req.reset)save('feed.portfolio',feed.portfolio);
 if(page==='home'&&feedTab!=='saved'){
  let root=$('#feedItems');if(root){if(req.reset||!old.length||!root.querySelector('.social-post'))root.innerHTML=feedContent('portfolio');
   else {let additions=feed.portfolio.filter(x=>!oldIds.has(String(x.id))&&forumMatches(x));if(additions.length)root.insertAdjacentHTML('beforeend',additions.map(x=>card(x,'portfolio')).join(''))}
  }else render();
 }
 forumUpdateFooter();return true;
}
function forumPageInit(){
 forumPageTranslations();window.addEventListener('scroll',forumSchedule,{passive:true});window.addEventListener('resize',forumSchedule,{passive:true});document.addEventListener('visibilitychange',()=>{if(!document.hidden)forumObserve()});document.addEventListener('close',()=>forumObserve(),true);
 document.addEventListener('click',e=>{if(e.target.closest('[data-action="forumLoadMore"]'))forumLoadMore(true)});
}
