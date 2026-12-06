'use strict';
let settingsAdvanced=false;
function settingsTranslations(){Object.assign(pt,{
 'Your account':'A tua conta','Preferences':'Preferências','Backups':'Cópias de segurança','Tools and app':'Ferramentas e aplicação','Google account':'Conta Google','Public profile':'Perfil público','Connected':'Ligado','Not connected':'Não ligado','Connect Roblox':'Ligar Roblox','Sync now':'Sincronizar agora','Save your private planner and commissions':'Guardar a tua agenda e comissões privadas','Restore from Google Drive':'Restaurar do Google Drive','Recover your latest cloud backup':'Recuperar a última cópia na nuvem','Advanced backup options':'Opções avançadas de backup','Export backup file':'Exportar ficheiro de backup','Save a copy to your device':'Guardar uma cópia no dispositivo','Import backup file':'Importar ficheiro de backup','Restore from a saved file':'Restaurar de um ficheiro guardado','Replace cloud backup':'Substituir backup na nuvem','Overwrite your cloud copy with this device’s data':'Substituir a cópia na nuvem pelos dados deste dispositivo','New commission alerts':'Alertas de novas comissões','Get notified about new jobs':'Receber notificações de novas vagas','DevEx calculator':'Calculadora DevEx','Convert Robux and USD':'Converter Robux e dólares','Current version':'Versão atual','Update available':'Atualização disponível','No update available':'Sem atualizações disponíveis','Checking…':'A verificar…','Update check failed':'Falha ao verificar atualizações','Open official releases':'Abrir versões oficiais','View source code':'Ver código-fonte','Sign out of DevHub?':'Sair do DevHub?','Choose the look of your app':'Escolhe o aspeto da aplicação','App and post language':'Idioma da aplicação e publicações','Powered by Google Translate. Language models may download on first use.':'Tradução por Google Translate. Os modelos de idioma podem ser descarregados na primeira utilização.','Private data only':'Apenas dados privados','A Google account is required. Public profiles are stored in DevHub; private workspace backups use Drive.':'É necessária uma conta Google. Os perfis públicos ficam no DevHub; os backups da área privada ficam no Drive.','Rose':'Rosa','Sunset':'Pôr do sol','Forest':'Floresta','Lavender':'Lavanda','Sand':'Areia','Cherry':'Cereja','Ice':'Gelo','Manage your public profile':'Gerir o teu perfil público','Check for updates':'Verificar atualizações','Checking connection…':'A verificar ligação…','Community not configured':'Comunidade não configurada','Account suspended':'Conta suspensa','Connect community':'Ligar comunidade'
})}
function modernSettings(){
 const email=cloudAccount(),r=profile.roblox,p=cmReady()?cm.profile:null;
 const chevron=()=>'<span class="settings-chevron" aria-hidden="true">'+uiIcon('chevron-right')+'</span>';
 const glyph=k=>'<span class="settings-symbol">'+(k==='discord'?marketIcon('discord'):uiIcon(k))+'</span>';
 const desc=(title,sub='')=>'<span class="settings-description"><b>'+esc(t(title))+'</b>'+(sub?'<small>'+esc(t(sub))+'</small>':'')+'</span>';
 const group=(title,body)=>'<section class="settings-group"><h2>'+esc(t(title))+'</h2><div class="settings-list">'+body+'</div></section>';
 const line=(k,title,sub,action,attrs='',cls='')=>'<button type="button" class="settings-row '+cls+'" data-action="'+action+'" '+attrs+'>'+glyph(k)+desc(title,sub)+chevron()+'</button>';
 const control=(k,title,sub,html)=>'<div class="settings-row settings-control">'+glyph(k)+desc(title,sub)+html+'</div>';
 const status=(k,title,sub,connected,action='')=>'<'+(action?'button type="button" data-action="'+action+'"':'div')+' class="settings-row settings-status">'+glyph(k)+desc(title,sub)+'<span class="settings-state '+(connected?'is-connected':'')+'">'+(connected?uiIcon('check'):'')+esc(t(connected?'Connected':'Not connected'))+'</span>'+(action?chevron():'')+'</'+(action?'button':'div')+'>';
 const updateLabel=updateStatus==='Update check failed'?t(updateStatus):updateInfo?.available?t('Update available')+' · '+String(updateInfo.tag||'').replace('build-','1.0.'):t(updateStatus||'Current version')+(updateStatus?'':' '+cfg.version);
 const accountName=p?.display_name||r?.name||'DevHub';
 let profileState=p?'Manage your public profile':!cmEnabled()?'Community not configured':cm.state==='loading'?'Checking connection…':cm.state==='banned'?'Account suspended':'Connect community';
 const advanced='<details class="settings-advanced" '+(settingsAdvanced?'open':'')+'><summary>'+glyph('hard-drive')+desc('Advanced backup options')+chevron()+'</summary><div class="settings-advanced-body">'+line('download','Export backup file','Save a copy to your device','backup')+line('upload','Import backup file','Restore from a saved file','restore')+line('cloud','Replace cloud backup','Overwrite your cloud copy with this device’s data','cloudForce','','settings-warning')+'</div></details>';
 return '<div class="settings-page settings-v2"><div class="settings-identity">'+(p?publicAvatar(p,'avatar'):safeImage(r?.picture)?'<img class="avatar" src="'+esc(r.picture)+'" alt="">':'<span class="avatar">'+esc(accountName.slice(0,1).toUpperCase())+'</span>')+'<div><b>'+esc(accountName)+(p?profileBadges(p,false):'')+'</b><small>'+esc(r?.username?'@'+r.username:email)+'</small></div><button type="button" class="settings-edit icon-btn" data-action="editProfile" aria-label="'+esc(t('Edit profile'))+'">'+uiIcon('pencil')+'</button></div>'+
 group('Your account',status('shield','Google account',email,!!email)+((r?.id||p?.roblox_id)?status('roblox','Roblox','@'+(p?.roblox_username||r?.username||''),true,'rbLink'):line('roblox','Roblox','Connect Roblox','rbLink'))+(p?.discord_id?status('discord','Discord','@'+p.discord_username,true,'cmDiscord'):line('discord','Discord','Connect Discord','cmDiscord')) )+
 group('Preferences',control('moon','Theme','Choose the look of your app','<select id="theme" aria-label="'+esc(t('Theme'))+'">'+themeOptions()+'</select>')+control('translate','Language','App and post language','<select id="lang" aria-label="'+esc(t('Language'))+'">'+dhLanguages.map(([code,label])=>option(code,label,prefs.lang)).join('')+'</select>')+control('bell','System notifications','Get alerts about jobs, followed posts, reviews, stories and app updates','<input class="settings-switch" type="checkbox" id="alerts" '+(prefs.alerts?'checked':'')+' aria-label="'+esc(t('System notifications'))+'">'))+
 group('Backups','<div class="settings-intro">'+uiIcon('shield')+'<span><b>'+esc(t('Google Drive backup'))+'</b><small>'+esc(t('Private data only'))+'</small></span></div>'+line('refresh','Sync now','Save your private planner and commissions','cloudSync')+line('download','Restore from Google Drive','Recover your latest cloud backup','cloudRestore')+(cloudMessage?'<p class="settings-feedback" role="status">'+esc(t(cloudMessage))+'</p>':'')+advanced)+
 group('Tools and app',line('calc','DevEx calculator','Convert Robux and USD','nav','data-page="calc"')+line('refresh','Check for updates',updateLabel,'checkUpdate')+updateControls()+line('github','View source code','GitHub','external','data-url="https://github.com/'+esc(cfg.repo)+'"')+(cmReady()?line('shield','Blocked users','','cmManageBlocked'):'')+(cmStaff?line('shield','Moderation','','cmManageReports')+line('hard-drive','Admin Logger','Usage and diagnostics','cmAdmin'):''))+
 '<button type="button" class="settings-signout" data-action="settingsSignOut">'+uiIcon('log-out')+'<span>'+esc(t('Sign out'))+'</span></button><div class="settings-foot"><b>DevHub · '+esc(cfg.version)+'</b><p>'+esc(t('Powered by Google Translate. Language models may download on first use.'))+'</p><p>'+esc(t('Third-party app, not affiliated with Roblox.'))+'</p></div></div>';
}
document.addEventListener('toggle',e=>{if(e.target.matches?.('.settings-advanced')&&e.target.isConnected)settingsAdvanced=e.target.open},true);
function cleanDisplayText(value){let text=String(value??'').replace(/&(?:amp;)?hellip;/gi,'…').replace(/&(?:amp;)?nbsp;/gi,' ').replace(/&(?:amp;)?(?:quot|#34);/gi,'"').replace(/&(?:amp;)?(?:apos|#39);/gi,"'").replace(/&(?:amp;)?amp;/gi,'&').replace(/\uFFFC/g,'');return text.replace(/(?:^|\n)\s*(?:outside-caption|image|screenshot|screen shot|unknown|untitled|img[_-]?\d+|[^\n ]+\.(?:png|jpe?g|webp|gif))\s*(?:\d{2,5}\s*[×x]\s*\d{2,5}\s*(?:\d+(?:\.\d+)?\s*(?:KB|MB|GB))?)?\s*(?=\n|$)/gi,'').replace(/\boutside-caption\s*\d{2,5}\s*[×x]\s*\d{2,5}\s*\d+(?:\.\d+)?\s*(?:KB|MB|GB)\b/gi,'').trim()}
function storyLabel(x,i){return String(x.title||'').replace(/^\s*\[(?:update|announcement|new)\]\s*/i,'').trim()||'Roblox '+(i+1)}
// Extractive digest from the full article, not the truncated feed excerpt.
function storySummary(value,title='',budget=1900,maxSentences=10){
 const clean=cleanDisplayText(value).replace(/\r\n?/g,'\n').replace(/https?:\/\/\S+/gi,'').replace(/(?:^|\n)\s*\d{2,5}\s*[×x]\s*\d{2,5}\s*(?:\d+(?:\.\d+)?\s*(?:KB|MB|GB))?\s*(?=\n|$)/gi,'\n').trim();
 if(!clean)return [];
 budget=Math.max(160,Math.min(2600,budget));
 const units=[],keys=new Set((String(title).toLowerCase().match(/[\p{L}\p{N}]{4,}/gu)||[]));
 const skip=/^(?:hello(?: everyone| developers| creators)?|hi(?: everyone| developers| creators)?|hey(?: everyone| developers| creators)?|thanks|thank you|key takeaways|overview|introduction|summary|what'?s new|details|feedback|let us know|please share)[!:. ,]*$/i;
 for(const raw of clean.split(/\n+/)){
  const line=raw.replace(/^\s*(?:[-•*]|\d+[.)])\s+/,'').replace(/\s+/g,' ').trim();
  if(!line||skip.test(line)||/^(?:local |function |end$|--|[{}]|import |const )/.test(line))continue;
  const sentences=typeof Intl.Segmenter==='function'?Array.from(new Intl.Segmenter(undefined,{granularity:'sentence'}).segment(line),x=>x.segment.trim()):line.match(/[^.!?]+(?:[.!?]+(?=\s|$)|$)/g)||[line];
  for(let sentence of sentences){sentence=sentence.trim();if(sentence.length<22||skip.test(sentence))continue;
   let score=(sentence.toLowerCase().match(/[\p{L}\p{N}]{4,}/gu)||[]).filter(w=>keys.has(w)).length*2+(/\b(?:new|now|support|available|enable|update|change|improve|release|beta|feature|fix|limit|require|will|must|performance|studio|deadline|effective)\b/i.test(sentence)?4:0);
   if(/^(?:thanks|thank you|let us know|please share|we appreciate|welcome)/i.test(sentence))score-=8;
   if(!units.some(u=>u.text===sentence))units.push({text:sentence,score,index:units.length});
  }
 }
 const clip=(s,n)=>{let chars=Array.from(s);if(chars.length<=n)return s;let cut=chars.slice(0,n-1).join('');let at=cut.lastIndexOf(' ');if(at>n*.65)cut=cut.slice(0,at);return cut.trimEnd()+'…'};
 if(!units.length)return [clip(clean.replace(/\s+/g,' '),budget)];
 const selected=[],ranked=[...units].sort((a,b)=>b.score-a.score||a.index-b.index);
 const intro=units.find(u=>u.score>=0&&u.text.length<=Math.min(450,budget));
 if(intro)selected.push(intro);
 let size=selected.reduce((sum,u)=>sum+u.text.length,0);
 for(const u of ranked){if(selected.length>=maxSentences||selected.includes(u)||u.score<0)continue;if(size+u.text.length+1<=budget){selected.push(u);size+=u.text.length+1}}
 if(!selected.length)return [clip(ranked[0].text,budget)];
 const paragraphs=[];let current='';
 for(const u of selected.sort((a,b)=>a.index-b.index)){if(current&&current.length+u.text.length>340){paragraphs.push(current);current=''}current+=(current?' ':'')+u.text}if(current)paragraphs.push(current);
 return paragraphs;
}

// Story labels remain localized without sending code through translation.
