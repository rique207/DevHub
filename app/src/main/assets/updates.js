'use strict';
// A known mandatory version remains required even if a later network check fails.
let dhRequiredRelease=null,dhGateKey='',dhUpdatesReady=false,dhLastCheck=0,dhRetryTimer=0,dhManualCheck=false;
function dhValidUpdate(r){return !!r&&Number.isSafeInteger(Number(r.version))&&Number(r.version)>0&&r.tag==='build-'+Number(r.version)&&r.url==='https://github.com/'+cfg.repo+'/releases/download/'+r.tag+'/DevHub.apk'}
function dhRequired(){return !!dhRequiredRelease&&Number(dhRequiredRelease.version)>Number(cfg.code)}
function dhUpdateUrl(){return dhRequired()?'https://github.com/'+cfg.repo+'/releases/download/'+dhRequiredRelease.tag+'/DevHub.apk':'https://github.com/'+cfg.repo+'/releases/latest'}
function dhUpdateVersion(){return dhRequired()?'1.0.'+Number(dhRequiredRelease.version):String(updateInfo?.tag||'').replace('build-','1.0.')}
function dhUpdateStage(){let s=installState.state;return s==='downloading'?'Downloading update…':s==='verifying'?'Verifying update…':s==='permission'?'Allow installation':s==='installing'?'Confirm the Android installation.':s==='error'?'Update failed':s==='idle'&&installState.message?installState.message:'Ready to update'}
function dhUpdatePercent(){let n=Number(installState.percent);return Number.isFinite(n)?Math.min(100,Math.max(-1,n)):-1}
function dhUpdateBytes(){let done=Number(installState.downloaded)||0,total=Number(installState.total)||0;let fmt=v=>new Intl.NumberFormat(dhLocale(),{maximumFractionDigits:1}).format(v/1048576)+' MB';return done>0||total>0?fmt(done)+(total>0?' / '+fmt(total):''):''}
function dhUpdateProgressHTML(){
 let percent=dhUpdatePercent(),unknown=percent<0,complete=['verifying','permission','installing'].includes(installState.state);
 return '<div class="dh-update-progress" data-indeterminate="'+unknown+'"><div class="dh-update-progress-meta"><span data-up-stage>'+esc(t(dhUpdateStage()))+'</span><b data-up-percent>'+ (unknown?'…':num(complete?100:percent)+'%')+'</b></div><div class="dh-update-track" role="progressbar" aria-label="'+esc(t('Update progress'))+'" aria-valuemin="0" aria-valuemax="100"'+(unknown?'':' aria-valuenow="'+(complete?100:percent)+'"')+'><i style="width:'+(unknown?30:complete?100:percent)+'%"></i></div><small data-up-bytes>'+esc(dhUpdateBytes())+'</small></div>';
}
function dhPaintUpdateProgress(root){
 let el=root.querySelector('.dh-update-progress');if(!el)return;let pct=dhUpdatePercent(),unknown=pct<0,complete=['verifying','permission','installing'].includes(installState.state),value=complete?100:pct;
 el.dataset.indeterminate=String(unknown);let label=el.querySelector('[data-up-stage]'),number=el.querySelector('[data-up-percent]'),bytes=el.querySelector('[data-up-bytes]'),track=el.querySelector('.dh-update-track');
 let title=t(dhUpdateStage()),percent=unknown?'…':num(value)+'%',size=dhUpdateBytes();
 if(label.textContent!==title)label.textContent=title;if(number.textContent!==percent)number.textContent=percent;if(bytes.textContent!==size)bytes.textContent=size;
 if(unknown)track.removeAttribute('aria-valuenow');else track.setAttribute('aria-valuenow',String(value));track.firstElementChild.style.width=(unknown?30:value)+'%';
}
function dhGateMarkup(){
 let busy=installBusy(),stage=installState.state,failed=stage==='error',note=installState.message||'',details=failed?note:updateErrorDetail;
 return '<div class="dh-update-card"><div class="dh-update-emblem">'+uiIcon('download')+'</div><small class="dh-update-kicker">'+esc(t('Required update'))+'</small><h1 id="dhUpdateTitle">'+esc(t('Update DevHub'))+'</h1><p class="note dh-update-intro">'+esc(t('A new version is available. Update to continue using DevHub and get the latest fixes, improvements and features.'))+'</p><div class="dh-update-versions"><div><small>'+esc(t('Installed version'))+'</small><b>'+esc(cfg.version)+'</b></div><span class="dh-update-version-arrow" aria-hidden="true">→</span><div><small>'+esc(t('New version'))+'</small><b>'+esc(dhUpdateVersion())+'</b></div></div>'+
 (busy?dhUpdateProgressHTML():'')+
 (stage==='permission'||stage==='installing'?'<p class="note dh-update-help">'+esc(t(note))+'</p>':'')+
 (!busy&&details?'<p class="note dh-update-error" role="status">'+esc(t(details))+'</p>':'')+
 (!busy&&stage==='idle'&&note&&note!=='No update available'?'<p class="note dh-update-help">'+esc(t(note))+'</p>':'')+
 '<div class="dh-update-actions">'+(busy?'<button class="primary" type="button" disabled>'+esc(t(dhUpdateStage()))+'</button>':'<button class="primary" type="button" data-update-action="install">'+uiIcon('download')+esc(t(failed?'Retry update':'Update now'))+'</button><button type="button" class="flat" data-update-action="browser">'+esc(t('Download from GitHub'))+'</button>')+'</div><small class="dh-update-foot">'+esc(t('Your profile and private workspace are kept when updating.'))+'</small></div>';
}
function dhSyncUpdateGate(){
 if(!dhUpdatesReady)return;let dialog=$('#requiredUpdate');if(!dialog)return;
 if(!dhRequired()){dhGateKey='';if(dialog.open)dialog.close();return}
 let key=[dhRequiredRelease.version,installState.state,installState.message,updateErrorDetail,prefs.lang,prefs.theme].join('|');
 if(key!==dhGateKey){dhGateKey=key;dialog.innerHTML=dhGateMarkup()}else if(installBusy())dhPaintUpdateProgress(dialog);
 if(!dialog.open)dialog.showModal();
}
function dhHandleUpdateEvent(e,s){
 if(!['update','updateError','updateProgress'].includes(e))return false;
 if(e==='updateProgress'){try{installState=JSON.parse(s);dhSyncUpdateGate();if(!dhRequired()&&(page==='settings'||!account))render();if(installState.state==='error'&&!dhRequired())toast(installState.message)}catch{}return true}
 if(e==='updateError'){if(dhManualCheck){dhManualCheck=false;toast('Update check failed')}updateErrorDetail=String(s||'Network error').slice(0,350);updateStatus='Update check failed';dhSyncUpdateGate();if(!dhRequired()&&(page==='settings'||!account))render();return true}
 try{let r=JSON.parse(s);if(!dhValidUpdate(r))throw Error('Invalid release information');updateErrorDetail='';updateInfo=r;updateStatus=Number(r.version)>Number(cfg.code)?'Update available':'No update available';if(dhManualCheck){dhManualCheck=false;if(Number(r.version)<=Number(cfg.code))toast('No update available')}if(Number(r.version)>Number(cfg.code)){dhRequiredRelease={version:Number(r.version),tag:r.tag,url:r.url};save('update.required',dhRequiredRelease)}else{dhRequiredRelease=null;save('update.required',null)}dhSyncUpdateGate();if(!dhRequired()&&(page==='settings'||!account))render()}catch(err){updateStatus='Update check failed';updateErrorDetail=String(err.message||err);dhSyncUpdateGate();if(!dhRequired()&&(page==='settings'||!account))render()}
 return true;
}
function dhInitUpdates(){
 Object.assign(pt,{'Required update':'Atualização obrigatória','Update DevHub':'Atualiza o DevHub','A new version is available. Update to continue using DevHub and get the latest fixes, improvements and features.':'Está disponível uma nova versão. Atualiza para continuar a usar o DevHub com as últimas correções, melhorias e funcionalidades.','Installed version':'Versão instalada','New version':'Nova versão','Ready to update':'Pronto para atualizar','Update progress':'Progresso da atualização','Allow installation':'Permitir instalação','Update failed':'Falha na atualização','Retry update':'Tentar novamente','Download from GitHub':'Descarregar pelo GitHub','Your profile and private workspace are kept when updating.':'O teu perfil e espaço de trabalho privado são mantidos ao atualizar.'});
 let cached=load('update.required',null);if(native&&dhValidUpdate(cached)&&Number(cached.version)>Number(cfg.code)){dhRequiredRelease=cached;updateInfo={...cached,available:true};updateStatus='Update available'}else if(cached)save('update.required',null);
 let dialog=$('#requiredUpdate');dialog.addEventListener('cancel',e=>e.preventDefault());dialog.addEventListener('close',()=>{if(dhRequired())dhSyncUpdateGate()});dialog.addEventListener('click',e=>{let b=e.target.closest('[data-update-action]');if(!b||!dhRequired()||!native)return;if(b.dataset.updateAction==='install'&&!installBusy()){installState={state:'downloading',percent:-1,message:'Downloading update…',downloaded:0,total:0};dhSyncUpdateGate();native.installUpdate()}else if(b.dataset.updateAction==='browser'&&!installBusy())external(dhUpdateUrl())});
 // A delayed async response must not open another dialog above the mandatory update.
 let observer=new MutationObserver(records=>{if(!dhRequired()||!dialog.open)return;for(let r of records){let other=r.target;if(other!==dialog&&other.tagName==='DIALOG'&&other.open&&!r.oldValue)other.close()}});
 observer.observe(document.body,{subtree:true,attributes:true,attributeFilter:['open'],attributeOldValue:true});
 dhUpdatesReady=true;
 window.dhUpdateResume=()=>{if(native&&!installBusy()){dhLastCheck=Date.now();native.update()}};
 document.addEventListener('visibilitychange',()=>{if(!document.hidden&&Date.now()-dhLastCheck>15000)window.dhUpdateResume()});
 dhRetryTimer=setInterval(()=>{if(!document.hidden&&native&&!installBusy()&&Date.now()-dhLastCheck>55000)window.dhUpdateResume()},15000);
}
