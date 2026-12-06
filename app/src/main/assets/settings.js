'use strict';
function modernSettings(){
 let email=cloudAccount(),r=profile.roblox;
 const group=(title,body)=>'<section class="settings-group"><h2>'+esc(t(title))+'</h2><div class="settings-list">'+body+'</div></section>';
 const line=(glyph,title,sub,action,attrs='')=>'<button type="button" class="settings-row" data-action="'+action+'" '+attrs+'><span class="settings-symbol">'+glyph+'</span><span class="settings-description"><b>'+esc(t(title))+'</b>'+(sub?'<small>'+esc(t(sub))+'</small>':'')+'</span><span class="settings-chevron">›</span></button>';
 const control=(glyph,title,html)=>'<div class="settings-row"><span class="settings-symbol">'+glyph+'</span><span class="settings-description"><b>'+esc(t(title))+'</b></span>'+html+'</div>';
 return '<div class="settings-page"><div class="workspace-top"><div><h1>'+esc(t('Settings'))+'</h1><p>DevHub · '+esc(cfg.version)+'</p></div></div><div class="settings-identity">'+(safeImage(profile.avatar)?'<img src="'+esc(profile.avatar)+'" alt="">':'<span>'+esc((profile.name||'D').slice(0,1).toUpperCase())+'</span>')+'<div><b>'+esc(profile.name||'Developer')+'</b><small>'+esc(email)+'</small></div>'+bt('Edit profile','editProfile','compact')+'</div>'+
 group('Appearance',control('◐','Theme','<select id="theme">'+['dark','light','midnight','ocean'].map(a=>option(a,t(a[0].toUpperCase()+a.slice(1)),prefs.theme)).join('')+'</select>')+control('◎','Language','<select id="lang">'+option('en','English',prefs.lang)+option('pt','Português',prefs.lang)+'</select>'))+
 group('Notifications',control('♢','Job alerts','<input class="settings-switch" type="checkbox" id="alerts" '+(prefs.alerts?'checked':'')+' aria-label="'+esc(t('Job alerts'))+'">'))+
 group('Connections',line('G','Google Drive backup',cloudMessage||'Connected','cloudSync')+line(uiIcon('roblox'),'Roblox',r?'@'+r.username:'Not connected','rbLink')+line('↗','Sign out','','cloudDisconnect'))+
 group('Data and privacy',line('⇧','Export backup','','backup')+line('⇩','Restore backup','','restore')+line('↻','Restore from Google Drive','','cloudRestore')+line('☁','Replace cloud backup','','cloudForce'))+
 group('Application',line('⌗','Calculator','DevEx','nav','data-page="calc"')+line('↻','Check for updates',updateInfo?.available?updateInfo.tag:updateStatus||cfg.version,'checkUpdate')+updateControls()+line('⌘','Open source','','external','data-url="https://github.com/'+esc(cfg.repo)+'"'))+
 '<p class="note settings-foot">DevHub · '+esc(cfg.version)+'<br>'+esc(t('Third-party app, not affiliated with Roblox.'))+'</p></div>';
}
function cleanDisplayText(value){return String(value??'').replace(/(?:^|\n)\s*(?:image|screenshot|screen shot|unknown|untitled|img[_-]?\d+|[^\n ]+\.(?:png|jpe?g|webp|gif))\s*(?:\d{2,5}\s*[×x]\s*\d{2,5}\s*(?:\d+(?:\.\d+)?\s*(?:KB|MB))?)?\s*(?=\n|$)/gi,'').replace(/\b(?:image|screenshot|unknown|[^\s]+\.(?:png|jpe?g|webp|gif))\s+\d{2,5}\s*[×x]\s*\d{2,5}\s*\d+(?:\.\d+)?\s*(?:KB|MB)\b/gi,'').replace(/\uFFFC/g,'').replace(/\n{3,}/g,'\n\n').trim()}
function storyLabel(x,i){return String(x.title||'').replace(/^\s*\[(?:update|announcement|new)\]\s*/i,'').trim()||'Roblox '+(i+1)}
function storySnippet(value){let text=cleanDisplayText(value);return text.length>440?text.slice(0,440).replace(/\s+\S*$/,'')+'…':text}
