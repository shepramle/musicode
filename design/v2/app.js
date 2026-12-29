const $=s=>document.querySelector(s), app=$('#app')
const paths={play:'M6 4V20L20 12Z',pause:'M6 4H10V20H6ZM14 4H18V20H14Z',next:'M4 5V19L15 12ZM19 5V19',prev:'M20 5V19L9 12ZM5 5V19',folder:'M2 7V5H10L12 7H22V20H2Z',tracks:'M9 17V5L20 3V15M9 17a3 3 0 1 1-6 0a3 3 0 1 1 6 0M20 15a3 3 0 1 1-6 0a3 3 0 1 1 6 0',album:'M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0',list:'M3 6H20M3 12H15M3 18H11M17 16V22L22 19Z',search:'M17 10a7 7 0 1 1-14 0a7 7 0 1 1 14 0M15 15L21 21',eq:'M5 4V12M5 17V20M12 4V7M12 12V20M19 4V13M19 18V20M2 14H8M9 9H15M16 15H22',timer:'M21 13a9 9 0 1 1-18 0a9 9 0 1 1 18 0M12 8V13L15 15M10 1H14',settings:'M10 2H14L15 5L18 6L21 5L23 9L20 12L22 16L19 20L15 19L14 22H10L9 19L5 20L2 16L4 12L1 9L3 5L6 6L9 5ZM16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0',heart:'M12 21L3 12C-2 4 7 0 12 7C17 0 26 4 21 12Z',down:'M5 9L12 16L19 9',back:'M14 5L7 12L14 19',close:'M5 5L19 19M19 5L5 19',repeat:'M3 11V6H20L17 3M20 6L17 9M21 13V18H4L7 21M4 18L7 15',shuffle:'M3 6H6C11 6 13 18 18 18H21M18 15L21 18L18 21M3 18H6Q8 18 10 15M14 9Q16 6 18 6H21M18 3L21 6L18 9',more:'M5 12h.2M12 12h.2M19 12h.2',out:'M3 17V11a9 9 0 0 1 18 0V17M3 13H7V20H3ZM21 13H17V20H21Z',drag:'M4 8H20M4 12H20M4 16H20',add:'M5 12H19M12 5V19',check:'M4 12L9 17L20 6'}
const icon=k=>'<svg viewBox="0 0 24 24" style="stroke-width:'+(k=='more'?3.6:1.8)+';fill:'+(['play','pause','next','prev'].includes(k)?'currentColor':'none')+'"><path d="'+paths[k]+'"/></svg>'
const btn=(text,fn,cl='',title='')=>`<button class="${cl}" title="${title}" onclick="${fn}">${text}</button>`
const key=(k,fn,c='',t=k)=>btn(icon(k),fn,c,t)
const songs=['Северный свет','Орбита','Линия воды','Медленный ток','В сторону моря','Дальше','Эхо','После дождя','Кислород','Связь','Янтарь','Точка отсчёта']
const artists=['Тихий полюс','Forma','Синяя комната','Маяк','Линии','Иней'],albums=['Широта 68°','Пульс','Побережье','Полутон','Воздух','Север']
const palette=[['#071c26','#0a979f','#aaffdf'],['#290e25','#fc4929','#ffdd87'],['#17143e','#6168ef','#f2dcff'],['#23202a','#cc8754','#fff1ce'],['#0e1932','#2184dc','#a6e4ff'],['#261337','#bd4874','#ffc5b0']]
function art(i){
 const c=document.createElement('canvas');c.width=c.height=700;let x=c.getContext('2d'),[a,b,d]=palette[i],r=59+i,rand=()=> (r=r*16807%2147483647)/2147483647
 let g=x.createLinearGradient(0,0,280,700);g.addColorStop(0,a);g.addColorStop(.58,b);g.addColorStop(.7,d);g.addColorStop(1,a);x.fillStyle=g;x.fillRect(0,0,700,700)
 x.fillStyle=d;x.beginPath();x.arc(440-i*34,300,108+i*9,0,7);x.fill()
 for(let j=0;j<7;j++){x.fillStyle=a;x.globalAlpha=.32+j*.11;x.beginPath();x.moveTo(0,700);let n=0;for(let k=0;k<=700;k++){n=n*.94+(rand()-.5)*5;x.lineTo(k,375+45*j+Math.sin(k*.009+j+i)*55+Math.cos(k*.024+i)*11+n+(k-350)*.21*(j%2?1:-1))}x.lineTo(700,700);x.fill()}
 x.globalAlpha=1;let data=x.getImageData(0,0,700,700);for(let j=0;j<data.data.length;j+=4){let n=24*(rand()-.5);for(let k=0;k<3;k++)data.data[j+k]+=n}x.putImageData(data,0,0)
 x.font='bold 17px monospace';x.fillStyle='#ffffffdd';x.fillText('0'+(i+1)+'   /   '+albums[i].toUpperCase(),34,53)
 return c.toDataURL('image/jpeg',.9)
}
const arts=palette.map((_,i)=>art(i)),img=i=>'<img src="'+arts[i%6]+'" alt="">'
const tabs=['Папки','Треки','Альбомы','Плейлисты'],icons=['folder','tracks','album','list']
let page=+location.hash.slice(1)||1,tab=1,filter='',theme=0,modal='',playing=false,shuffle=false,repeat=0,wave=true,liked=[1,6],qa=0,queues=[songs.map((_,i)=>i),[4,3,7,5],[0,6]],names=['Основная','В машину','Бег'],indexes=[0,0,0],times=[83,26,140],selected=0,lyrics=false,flat=false,folder='',timer='Выключен',order=[0,1,2,3],roots=[true,false],cols=2
if(page==3){page=2;modal='queue'}
const id=()=>queues[qa][indexes[qa]]??0,dur=i=>[248,212,292,319,177,239][i%6],clock=s=>Math.floor(s/60)+':'+String(s%60).padStart(2,'0')
const go=n=>{page=n;modal='';lyrics=false;render()},openSheet=m=>{modal=m;render()}
const choose=(i,l)=>{if(!queues[qa].includes(i))queues[qa].push(i);indexes[qa]=queues[qa].indexOf(i);times[qa]=0;playing=true;go(2)}
function jump(n){let l=queues[qa].length;indexes[qa]=(indexes[qa]+l+(shuffle&&n>0?1+Math.floor(Math.random()*Math.max(1,l-1)):n))%l;times[qa]=0;lyrics=false;render();$('.cover')?.animate([{transform:'translateX('+n*55+'px)',opacity:.4},{}],{duration:260})}
function like(i){liked=liked.includes(i)?liked.filter(x=>x!=i):[...liked,i];render()}
function track(i,j=-1){return `<div class="item" data-index="${j}" id="song${i}" onclick="choose(${i})">${j>=0?icon('drag'):''}${img(i)}<div class="grow"><b class="${i==id()?'on':''}">${songs[i]}</b><small>${artists[i%6]}</small></div><span class="mut">${clock(dur(i))}</span>${key('more',"event.stopPropagation();selected="+i+";openSheet('info')")}</div>`}
const playKey=(c='')=>key(playing?'pause':'play','playing=!playing;render()',c,playing?'Пауза':'Играть')
const mini=()=>`<div class="mini" onclick="go(2)">${img(id())}<div class="grow"><b>${songs[id()]}</b><small>${artists[id()%6]}</small></div><div onclick="event.stopPropagation()">${playKey()}${key('next','jump(1)')}</div></div>`
function showTab(i){tab=i;folder=filter='';go(1)}
function library(){
let search=key('search',"openSheet('search')"),body='',rows=songs.map((_,i)=>i)
if(filter)rows=rows.filter(i=>[artists[i%6],albums[i%6],songs[i]].join(' ').toLowerCase().includes(filter.toLowerCase()))
if(tab==1){
 rows.sort((a,b)=>songs[a].localeCompare(songs[b],'ru'))
 body='<div class="row" style="margin:8px 15px 10px 0">'+btn(icon('shuffle')+' Вразброс','shuffle=true;jump(1);playing=true;go(2)','pill')+'<span class="mut">'+rows.length+' треков</span></div><div style="padding-right:10px">'+rows.map(i=>track(i)).join('')+'</div><div class="letters">'+[...new Set(rows.map(i=>songs[i][0]))].map(s=>btn(s,"document.getElementById('song"+rows.find(i=>songs[i][0]==s)+"').scrollIntoView()")).join('')+'</div>'
}else if(tab==2)body=btn(cols+' в ряд','cols=5-cols;render()','pill')+'<div class="grid" style="margin-top:12px;grid-template-columns:repeat('+cols+',1fr)">'+albums.map((a,i)=>`<div onclick="filter=albums[${i}];tab=1;render()">${img(i)}<b>${a}</b><small>${artists[i]}</small></div>`).join('')+'</div>'
else {
 let sets=tab==0?(flat||folder?albums:['Music','SD • Audio']):['Избранное','Недавно добавленные','Часто слушаю','Ещё не играли']
 if(tab==0)body=btn(flat?'Плоский список':'Дерево папок','flat=!flat;folder="";render()'.replace('""',"''"),'pill')+btn(folder?'← '+folder:'Выбрать папки',folder?"folder='';render()":"go(6)",'pill')
 body+=sets.map((s,i)=>{let ids=tab==0?(sets===albums?[i,i+6]:i?[4,5,10,11]:[0,1,2,3,6,7,8,9]):[liked,[11,10,9],[0,4,5,6],[8,9]][i]
 if(folder&&((folder=='Music')!=(i<4)))return ''
 let action=tab==0&&sets!==albums?"folder='"+s+"';render()":"subset=["+ids+"];openSheet('subset')"
 return `<div class="item" onclick="${action}"><div class="iconbox">${icon(icons[tab])}</div><div class="grow"><b>${s}</b><small>Треков · ${ids.length}</small></div>${ids.length?key('play','event.stopPropagation();queues[qa]=['+ids+'];choose('+ids[0]+')'):''}</div>`}).join('')
}
return `<header><h1 class="grow">${tabs[tab]}</h1>${search}${key('settings','go(5)')}</header>${filter?btn('Сбросить поиск ×',"filter='';render()",'pill'):''}<main>${body}</main>${mini()}<footer>${order.map(i=>btn(icon(icons[i])+tabs[i],'showTab('+i+')',i==tab?'on':'')).join('')}${search}</footer>`
}
let subset=[]
function player(){let i=id(),v=times[qa]/dur(i)*100
let range=`<input aria-label="Позиция" type="range" max="${dur(i)}" value="${times[qa]}" oninput="times[qa]=+this.value;tick()">`
return `<header>${key('down','go(1)')}<div class="center"><b>${albums[i%6]}</b><small>Очередь ${qa+1} из ${queues.length} · ${names[qa]}</small></div>${key('settings','go(5)')}</header>
<div class="player"><div class="cover" onclick="lyrics=!lyrics;render()">${img(i)}${lyrics?'<div class="lyrics">В окнах тает тишина<br><span class="on">За волной идёт волна</span>Ночь рисует берега</div>':''}</div>
<div class="row"><div class="grow"><h1 class="cut">${songs[i]}</h1>${btn(artists[i%6],'filter=artists[id()%6];tab=1;go(1)','mut')}</div>${key('heart','like(id())',liked.includes(i)?'on':'')}</div>
<div><div class="center"><span class="badge">${i%2?'MP3 · 320 kbps':'FLAC · 24 bit · 96 kHz · 2840 kbps'}</span></div>
${wave?'<div class="wave">'+Array.from({length:72},(_,j)=>'<i style="height:'+(10+76*Math.abs(Math.sin(j*3.74+i)*Math.cos(j*.1)))+'%"></i>').join('')+range+'</div>':range}
<div class="row mut"><span id="time"></span><span>${clock(dur(i))}</span></div></div>
<div class="ctrl">${key('shuffle','shuffle=!shuffle;render()',shuffle?'on':'')}${key('prev','jump(-1)')}${playKey('big')}${key('next','jump(1)')}${btn(icon('repeat')+(repeat==2?'¹':''),'repeat=(repeat+1)%3;render()',repeat?'on':'')}</div></div>
<div class="tools">${btn(icon('eq')+'Звук','go(4)')}${btn(icon('timer')+'Таймер',"openSheet('timer')",timer!='Выключен'?'on':'')}${btn(icon('list')+'Очередь',"openSheet('queue')")}${btn(icon('more')+'Трек',"selected=id();openSheet('info')")}</div>`}

let bands=[3,4,2,0,-2,-1,1,3,4,2],preset=0,param=false,device=0
const presets=['Мой профиль','Ровный','Больше баса'],devices=['Sony WH-1000XM5','Динамик','Проводные']
function plot(){
 let pts=bands.map((n,i)=>[i*32+6,42-n*3])
 $('#curve').setAttribute('d','M'+pts[0]+pts.slice(1).map(([x,y],i)=>' C'+(x-16)+' '+pts[i][1]+' '+(x-16)+' '+y+' '+x+' '+y).join(''))
}
const head=(name,n=2)=>'<header>'+key('back','go('+n+')')+'<h2 class="grow">'+name+'</h2></header>'
function sound(){
return head('Звук')+`<main><div class="card row"><div class="iconbox">${icon('out')}</div><div class="grow"><b>${devices[device]}</b><small>${device?'Локальный выход':'Bluetooth · LDAC'}</small></div>${key('down','device=(device+1)%3;render()')}</div>
<h3>Пресет устройства</h3><div class="tabs">${presets.map((s,i)=>btn(s,'preset='+i+';bands=[[3,4,2,0,-2,-1,1,3,4,2],Array(10).fill(0),[7,6,4,2,1,0,0,0,0,0]][preset];render()',i==preset?'primary':'pill')).join('')}</div>
<div class="card"><div class="row"><b>Эквалайзер</b>${btn(param?'Параметрический':'10 полос','param=!param;render()','on')}</div>
<svg class="plot" viewBox="0 0 300 84" preserveAspectRatio="none"><path stroke="var(--a)" stroke-width="2.5" id="curve"/></svg>
${param?['Частота, Гц','Усиление, дБ','Добротность Q'].map((s,i)=>s+'<input type="range" aria-label="'+s+'">').join(''):'<div class="band">'+['31','62','125','250','500','1к','2к','4к','8к','16к'].map((s,i)=>`<label><span>${bands[i]>0?'+':''}${bands[i]}</span><input type="range" min="-12" max="12" value="${bands[i]}" oninput="bands[${i}]=+this.value;this.previousSibling.textContent=this.value;plot()">${s}</label>`).join('')+'</div>'}</div>
${['Предусилитель','Баланс','Усиление басов'].map((s,i)=>`<div class="row" style="margin:13px 0 4px">${s}<span class="on">0</span></div><input aria-label="${s}" type="range" min="${i==2?0:-12}" max="12" value="0" oninput="this.previousSibling.lastChild.textContent=this.value">`).join('')}
<h3>ReplayGain</h3><select><option>По альбому</option><option>По треку</option><option>Выключен</option></select></main>`}
function settings(){
 return head('Настройки',1)+'<main><h3>Оформление</h3>'+['AMOLED Black','Adaptive Album Tint','Material You'].map((s,i)=>btn('<span>'+s+'</span>'+(theme==i?icon('check'):''),'theme='+i+';render()','menu '+(theme==i?'on':''))).join('')+
 btn('Перемотка <span class="on">'+(wave?'Форма волны':'Слайдер')+'</span>','wave=!wave;render()','menu')+
 btn('Папки с музыкой '+icon('folder'),'go(6)','menu')+btn('Эквалайзер '+icon('eq'),'go(4)','menu')+
 '<h3>Порядок вкладок</h3>'+tabs.map((s,i)=>'<div class="row"><div class="grow">'+s+'</div>'+btn(order.includes(i)?'Скрыть':'Показать','changeTab('+i+')','mut')+(order.includes(i)?btn('↑','up('+i+')'):'')+'</div>').join('')+
 '<h3>О приложении</h3><p>musicode · макет</p><a href="https://t.me/musicodeplayer" target="_blank" rel="noopener">Telegram · @musicodeplayer</a></main>'+btn('К плееру','go(2)','primary full')
}
function up(i){let n=order.indexOf(i);if(n>0){order.splice(n,1);order.splice(n-1,0,i)}render()}
function changeTab(i){if(order.includes(i)){if(order.length>1)order=order.filter(t=>t!=i)}else order.push(i);if(!order.includes(tab))tab=order[0];render()}
function start(){return '<main><div class="hero">'+icon('folder')+'<h1>Твоя музыка</h1><p class="mut">Выбери папки для musicode. Остальные записи останутся за пределами библиотеки.</p></div>'+['Music · Телефон','Audio · SD-карта'].map((s,i)=>btn(s+(roots[i]?icon('check'):icon('add')),'roots['+i+']=!roots['+i+'];render()','menu '+(roots[i]?'on':''))).join('')+'<p class="mut">В макете показаны примеры папок.</p></main>'+btn('Открыть библиотеку','if(roots.some(Boolean))go(1)','primary full')}
function widgets(){return head('Виджеты',1)+'<main style="background:linear-gradient(145deg,#306365,#342737);border-radius:22px;padding:12px">'+['4 × 1','4 × 2','4 × 4'].map((s,i)=>s+'<div class="widget '+(i==2?'large':'')+'"><div class="row">'+img(id())+(i!=2?'<div class="grow"><b>'+songs[id()]+'</b><small>'+artists[id()%6]+'</small></div>': '')+(i==0?playKey():'')+'</div>'+(i?'<div class="row">'+(i==2?songs[id()]:'')+key('prev','jump(-1)')+playKey()+key('next','jump(1)')+'</div>':'')+'</div>').join('')+'</main><h3>Прозрачность</h3><input type="range" value="10" oninput="for(let el of document.querySelectorAll(\'.widget\'))el.style.background=\'rgba(0,0,0,\'+(1-this.value/100)+\')\'">'}
function sheet(){
let body='',title=''
if(modal=='queue'){
 title='Очереди'
 body='<div class="tabs">'+names.map((s,i)=>btn(s,'qa='+i+';render()',i==qa?'primary':'pill')).join('')+(names.length<5?key('add',"names.push('Новая '+(names.length+1));queues.push([id()]);indexes.push(0);times.push(0);qa=names.length-1;render()"):'')+'</div>'+queues[qa].map((i,j)=>track(i,j)).join('')
}else if(modal=='timer'){
 title='Таймер сна';body=['Выключен','15 минут','30 минут','60 минут','До конца трека'].map(s=>btn(s+(timer==s?icon('check'):''),"timer='"+s+"';openSheet('')",'menu')).join('')
}else if(modal=='info'){
 title='О треке';body=img(selected).replace('<img','<img style="width:90px;border-radius:14px"')+'<h3>'+songs[selected]+'</h3>'+artists[selected%6]+' · '+albums[selected%6]+btn(liked.includes(selected)?'В избранном ♥':'В избранное','like(selected)','full pill')+btn('В конец очереди','queues[qa].push(selected);openSheet(\'\')','full pill')
}else if(modal=='search'){title='Поиск';body='<input type="search" class="full" placeholder="Трек, альбом или артист" oninput="find(this.value)"><div id="results"></div>'}
else{title='Подборка';body=subset.map(i=>track(i)).join('')||'Пока пусто'}
return `<div class="shade" onclick="openSheet('')"><div class="sheet slide" onclick="event.stopPropagation()"><header><h2>${title}</h2>${key('close',"openSheet('')")}</header>${body}</div></div>`
}
function find(v){if(!document.getElementById("results"))return;$('#results').innerHTML=songs.map((s,i)=>(s+artists[i%6]+albums[i%6]).toLowerCase().includes(v.toLowerCase())?track(i):'').join('')||'Ничего не найдено'}
function tick(){app.style.setProperty('--pos',times[qa]/dur(id())*100+'%');if($('#time')){$('#time').textContent=clock(times[qa]);$('.player input').value=times[qa];document.querySelectorAll('.wave i').forEach((e,i)=>e.style.background=i/72<times[qa]/dur(id())?'var(--a)':'#646465')}}
function render(){
 let pal=palette[id()%6]
 app.style.setProperty('--a',['#82efd5',pal[2],'#d7bcff'][theme])
 app.style.setProperty('--bg',['#000','linear-gradient('+pal[0]+','+pal[1]+'40,#090909)','#1d1824'][theme])
 app.style.setProperty('--c',['#121212',pal[0],'#32293f'][theme])
 app.innerHTML='<div class="status">9:41<svg viewBox="0 0 56 16"><path d="M2 13v-2m4 2V9m4 4V6m4 7V3M20 6q7-6 14 0m-11 3q4-4 8 0m-5 3h2M39 4h14v9H39zM55 8v1M42 7h8v3h-8Z"/></svg></div>'+({1:library,2:player,4:sound,5:settings,6:start,7:widgets}[page])()+'<div class="home"></div>'+(modal?sheet():'')
 if($('#curve'))plot();if(modal=='search')$('input[type=search]').focus();tick()
}
let drag
app.onpointerdown=e=>{let el=e.target.closest('.cover,.mini,.sheet .item');if(el){drag=[el,e.clientX,e.clientY];if(el.matches(".cover")&&!e.target.closest("button"))el.setPointerCapture(e.pointerId)}}
app.onpointercancel=()=>drag=null;app.onpointerup=e=>{
 if(!drag)return
 let [el,x,y]=drag;drag=null;let dx=e.clientX-x,dy=e.clientY-y
 if(Math.max(Math.abs(dx),Math.abs(dy))<35)return
 if(el.matches('.cover')){if(Math.abs(dx)>Math.abs(dy))jump(dx<0?1:-1);else if(dy>0)go(1)}
 else if(el.matches('.mini')&&dy<0)go(2)
 else if(modal=='queue'){let a=+el.dataset.index,q=queues[qa],b=Math.max(0,Math.min(q.length-1,a+Math.round(dy/64))),old=id()
 if(Math.abs(dx)>60){if(q.length>1)q.splice(a,1)}else q.splice(b,0,q.splice(a,1)[0])
 indexes[qa]=Math.max(0,q.indexOf(old));if(!q.includes(old))times[qa]=0;render()}
}
document.onkeydown=e=>{if(e.key=='Escape'){e.preventDefault();modal?openSheet(''):go(1)}}
setInterval(()=>{if(playing){if(++times[qa]>=dur(id())){if(repeat==2)times[qa]=0;else jump(1)}tick()}},1000)
render()



