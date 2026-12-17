'use strict';
// Run from the project root: node --test src/test/frontend/sport-ui.test.cjs
// No npm packages or running server are required. Browser layout is checked separately.
const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const {execFileSync}=require('node:child_process');
const fixtures=require('./sport-fixtures.cjs');
const script=path.resolve(__dirname,'../../main/resources/static/app.js');
const css=path.resolve(__dirname,'../../main/resources/static/app.css');
const source=fs.readFileSync(script,'utf8');

function app(options={}){
  const listeners={},windowListeners={},elements=new Map(),tasks=new Map();let now=options.now??Date.now(),nextTask=1;
  class ClockDate extends Date {constructor(...args){super(...(args.length?args:[now]));}static now(){return now;}}
  const setTimeout=(fn,delay=0)=>{const id=nextTask++;tasks.set(id,{id,fn,at:now+Math.max(0,Number(delay)||0)});return id;};
  const clearTimeout=id=>tasks.delete(id);
  const element=()=>{
    const ownListeners={};let html='';
    const node={textContent:'',hidden:false,open:false,dataset:{},children:[],isConnected:true,htmlWrites:0,classList:{toggle(){}},
      addEventListener(type,fn){(ownListeners[type]??=[]).push(fn);},emit(type,event={}){return Promise.all((ownListeners[type]||[]).map(fn=>fn(event)));},
      append(...children){for(const child of children)this.appendChild(child);},appendChild(child){if(child.parentNode){const i=child.parentNode.children.indexOf(child);if(i>=0)child.parentNode.children.splice(i,1);}this.children.push(child);child.parentNode=this;return child;},
      querySelector(selector){return this.querySelectorAll(selector)[0]||null;},querySelectorAll(selector){return selector.includes('[data-event-section]')?this.children.filter(child=>child.dataset?.eventSection):[];},
      closest(){return null;},remove(){this.isConnected=false;},focus(){document.activeElement=this;},showModal(){this.open=true;},close(){this.open=false;this.emit('close');}};
    Object.defineProperty(node,'innerHTML',{get(){return html;},set(value){html=String(value);node.htmlWrites++;node.children=[];if(elements.get('#content')===node){const previous=elements.get('[data-event-sections]');if(previous)previous.isConnected=false;elements.delete('[data-event-sections]');}}});
    return node;
  };
  const document={hidden:false,activeElement:null,querySelector(selector){if(selector==='[data-event-sections]')return elements.get(selector)||null;if(!elements.has(selector))elements.set(selector,element());return elements.get(selector);},querySelectorAll(){return [];},addEventListener(type,fn){(listeners[type]??=[]).push(fn);},createElement:element};
  class TestFormData {constructor(form){this.rows=Object.values(form.controls).filter(c=>!c.disabled).map(c=>[c.name,c.value]);}*[Symbol.iterator](){yield* this.rows;}}
  const context=vm.createContext({document,window:{addEventListener(type,fn){(windowListeners[type]??=[]).push(fn);},scrollTo(){}},location:{hash:'#/profile'},navigator:{},Date:ClockDate,setTimeout,clearTimeout,setInterval(){},URLSearchParams,URL,FormData:TestFormData,console});
  // The boot request is the only removed line; execute the production handlers and helpers.
  vm.runInContext(source.split('\n').filter(line=>!line.startsWith('(async()=>{try{await csrf();')).join('\n')+`
    S.boot={me:${JSON.stringify(fixtures.user)},myClubs:[],config:{},stats:{}};
    S.profile=${JSON.stringify(fixtures.profile)};
    globalThis.captured=null;
    modal=(title,html,state={})=>{S.modal=state;captured={title,html,state};};
    globalThis.u={S,attachmentsHtml,fileSize,fileField,compositionHtml,clubBoard,canWritePost,clubCard,adviceHtml,manwon,gymsPageHtml,gymManageHtml,gymDetailHtml,rentalTable,rentalTotalText,adminGymOperatorsSection,presentCount,courtPresent,startExerciseHtml,nextUpPanel,courtPage,courtPick,courtDrop,courtEntryHtml,sportsForm,syncSportFields,sportProfilePayload,sportProfileCard,historySportDetail,clubMembers,autoAssignmentForm,allocationDescription,profilePage,eventPage,showAuth,joinClub,reportForm,reasonForm,attendanceForm,clubForm,clubOverview,eventForm,recurrenceForm,selectPlace,chrome,bellIcon,notificationPage,dashboard,checkAvailability,ensureAvailability,resetAvailability,availabilityField,eventSectionOrder,startEventOrderTimer,stopEventOrderTimer,updateEventSectionOrder,route,bindView,assignmentView,restAssignmentsPanel,assignmentForm,syncAssignmentPosition,manualAssignmentPayload,roundSport,allocationTitle,attendanceCandidates,attendanceSelectedIds,bulkAttendanceForm,staffRegistrationTable,eventSpaces,eventSpacesPanel,spaceSettingsPayload,canDeleteClub,clubSettings,externalUrl,equipmentPage,equipmentPageHtml,equipmentConversationHtml,productForm,adminProductsSection,reportReviewHtml,adminPage};
    globalThis.calls=[];
    api=async(path,body)=>{calls.push({path,body});if(path==='/api/profile')return S.profile;if(path==='/api/profile/links')return [];if(path.startsWith('/api/events/'))return S.event;return {};};
    refreshed=async()=>{};
  `,context,{filename:script});
  const clock={now:()=>now,set(value){now=value;},pending:()=>[...tasks.values()],async advanceTo(target){assert.ok(target>=now);let checks=0;for(;;){const task=[...tasks.values()].filter(t=>t.at<=target).sort((a,b)=>a.at-b.at||a.id-b.id)[0];if(!task)break;assert.ok(++checks<=100,'timer callbacks did not settle');now=task.at;tasks.delete(task.id);await task.fn();}now=target;},async advanceBy(ms){await this.advanceTo(now+ms);}};
  function mountSections(eventId,order=['guide','registrations','rotation']){const old=elements.get('[data-event-sections]');if(old)old.isConnected=false;const container=element();container.dataset.eventSections=String(eventId);for(const key of order){const child=element();child.dataset.eventSection=key;container.appendChild(child);}elements.set('[data-event-sections]',container);return container;}
  async function emit(type,event={},target='document'){for(const listener of (target==='window'?windowListeners:listeners)[type]||[])await listener(event);}
  return {context,u:context.u,listeners,windowListeners,clock,mountSections,emit,element};
}
function makeForm(sport){
  const controls=Object.fromEntries(Object.entries({sport,grade:'A',primary_position:'GK',secondary_position:'MF'}).map(([name,value])=>[name,{name,value,disabled:false}]));
  const groups={'grade-fields':{hidden:false,disabled:false,querySelectorAll(){return [controls.grade];}},'position-fields':{hidden:false,disabled:false,querySelectorAll(){return [controls.primary_position,controls.secondary_position];}}};
  const note={textContent:''},submit={disabled:false},error={hidden:true,scrollIntoView(){}};
  const form={controls,groups,querySelectorAll(){return [];},dataset:{form:'sport-profile'},isConnected:true,reportValidity(){return true;},closest(){return form;},querySelector(selector){if(selector.startsWith('[name=')){const key=selector.match(/"([^"]+)"/)[1];return controls[key];}if(selector==='#sport-profile-note')return note;if(selector==='[type="submit"]')return submit;if(selector==='.form-error')return error;if(selector.startsWith('#'))return groups[selector.slice(1)];return null;}};
  return form;
}
function fieldset(html,id){const m=html.match(new RegExp(`<fieldset id="${id}"([^>]*)>([\\s\\S]*?)<\\/fieldset>`));assert.ok(m,`Missing ${id}`);return {attrs:m[1],body:m[2]};}
function plain(value){return JSON.parse(JSON.stringify(value));}

test('production JavaScript parses and hidden attributes override display styles',()=>{
  execFileSync(process.execPath,['--check',script]);
  assert.match(fs.readFileSync(css,'utf8'),/\[hidden\]\s*\{\s*display\s*:\s*none\s*!important\s*\}/);
});

test('initial form enables only the fields supported by each sport, including stale legacy values',()=>{
  const {context,u}=app();
  for(const fixture of fixtures.sports){
    u.sportsForm(fixture.sport);const html=context.captured.html,grades=['BADMINTON','TENNIS'].includes(fixture.sport),positions=fixture.sport==='FUTSAL';
    const grade=fieldset(html,'grade-fields'),position=fieldset(html,'position-fields');
    assert.equal(/\bhidden\b/.test(grade.attrs),!grades,fixture.sport+' grade visibility');
    assert.equal(/\bdisabled\b/.test(grade.attrs),!grades,fixture.sport+' grade disabled');
    assert.equal(/<select[^>]*\bdisabled\b/.test(grade.body),!grades,fixture.sport+' grade control disabled');
    assert.equal(/\bhidden\b/.test(position.attrs),!positions,fixture.sport+' position visibility');
    assert.equal(/\bdisabled\b/.test(position.attrs),!positions,fixture.sport+' position disabled');
    assert.equal((position.body.match(/<select[^>]*\bdisabled\b/g)||[]).length,positions?0:2);
    if(!grades)assert.doesNotMatch(grade.body,new RegExp(`value="${fixture.grade}" selected`));
    if(!positions)assert.doesNotMatch(position.body,/value="(?:GK|MF|FW|DF)" selected/);
  }
  u.sportsForm();assert.doesNotMatch(fieldset(context.captured.html,'grade-fields').attrs,/disabled/);
});

test('switching sports clears unrelated values and keeps hidden controls disabled',()=>{
  const {u,listeners}=app(),f=makeForm('BADMINTON');
  u.syncSportFields(f);assert.equal(f.controls.grade.value,'A');assert.equal(f.controls.primary_position.value,'');assert.equal(f.controls.primary_position.disabled,true);
  for(const sport of ['FUTSAL','RUNNING','TENNIS','BADMINTON']){
    f.controls.sport.value=sport;f.controls.grade.value='C';f.controls.primary_position.value='GK';f.controls.secondary_position.value='MF';
    const target={matches(selector){return selector==='[data-form="sport-profile"] [name="sport"]';},closest(){return f;}};
    for(const listener of listeners.change)listener({target});
    assert.equal(f.controls.grade.value,'');assert.equal(f.controls.primary_position.value,'');assert.equal(f.controls.secondary_position.value,'');
    assert.equal(f.controls.grade.disabled,!['BADMINTON','TENNIS'].includes(sport));
    assert.equal(f.controls.primary_position.disabled,sport!=='FUTSAL');assert.equal(f.controls.secondary_position.disabled,sport!=='FUTSAL');
    assert.equal(f.groups['grade-fields'].hidden,f.controls.grade.disabled);assert.equal(f.groups['position-fields'].hidden,f.controls.primary_position.disabled);
  }
});

test('actual submit handler sends only the allowed sport fields',async()=>{
  const {context,u,listeners}=app();
  for(const fixture of fixtures.sports){
    const f=makeForm(fixture.sport);u.syncSportFields(f);if(['BADMINTON','TENNIS'].includes(fixture.sport))f.controls.grade.value=fixture.grade;if(fixture.sport==='FUTSAL'){f.controls.primary_position.value='GK';f.controls.secondary_position.value='MF';}
    const expected={sport:fixture.sport};if(['BADMINTON','TENNIS'].includes(fixture.sport))expected.grade=fixture.grade;else if(fixture.sport==='FUTSAL'){expected.primary_position='GK';expected.secondary_position='MF';}
    for(const listener of listeners.submit)await listener({target:f,preventDefault(){}});
    assert.deepEqual(plain(context.calls.at(-1)),{path:'/api/profile/sports',body:expected});
    assert.deepEqual(plain(u.sportProfilePayload({...fixture})),expected,'Defensive payload normalization');
  }
});

test('profile cards and club history show only relevant grade or position details',()=>{
  const {u}=app();
  for(const p of fixtures.sports){const html=u.sportProfileCard(p),graded=['BADMINTON','TENNIS'].includes(p.sport);
    assert.equal(html.includes('class="grade"'),graded,p.sport);assert.equal(html.includes('주 골키퍼'),p.sport==='FUTSAL');
    if(!graded)assert.doesNotMatch(html,/급수|미설정|[A-E]조/);
    if(p.sport!=='FUTSAL')assert.doesNotMatch(html,/골키퍼|미드필더|공격수|수비수|선호 포지션/);
    const history=u.historySportDetail({sport:p.sport,club_id:1,skill_grade:'B'},[],fixtures.sports);
    assert.equal(history.includes('클럽 급수'),graded);assert.equal(history.includes('골키퍼'),p.sport==='FUTSAL');
    if(!graded&&p.sport!=='FUTSAL')assert.equal(history,'');
  }
});

test('club member table offers official grades only for badminton and tennis',()=>{
  const {u}=app();
  for(const {sport} of fixtures.sports){u.S.club={club:{sport},members:[fixtures.member],membership:{status:'ACTIVE'},staff:true,owner:true};const html=u.clubMembers();const graded=['BADMINTON','TENNIS'].includes(sport);
    assert.equal(html.includes('<th>클럽 급수</th>'),graded);assert.equal(html.includes('data-action="skill"'),graded);
    assert.equal(html.includes('<th>주 · 보조 포지션</th>'),sport==='FUTSAL');assert.equal(html.includes('골키퍼'),sport==='FUTSAL');
    assert.ok(html.includes('&lt;script&gt;'));assert.doesNotMatch(html,/<script>/);
    if(!graded&&sport!=='FUTSAL')assert.doesNotMatch(html,/급수|미설정|포지션/);
  }
});

test('allocation controls and explanations match the event sport',async()=>{
  const {context,u}=app();
  for(const {sport} of fixtures.sports){u.S.event=fixtures.event(sport);u.autoAssignmentForm();const {html,title}=context.captured,graded=['BADMINTON','TENNIS'].includes(sport);
    assert.equal(/<select name="mode"/.test(html),graded);assert.equal(/type="hidden" name="mode" value="BALANCED"/.test(html),!graded);
    if(graded){assert.match(title,/급수/);assert.match(html,/비슷한 급수/);}else{assert.doesNotMatch(title+html,/급수|실력 균형/);assert.equal(html.includes('선호 포지션'),sport==='FUTSAL');}
    const page=await u.eventPage(1);assert.ok(page.includes(u.allocationDescription(sport)));if(!graded)assert.doesNotMatch(page,/클럽 급수와|종목별 포지션/);
  }
});

test('complete profile route renders with mixed legacy sport fixtures',async()=>{
  const {u}=app();const html=await u.profilePage();assert.match(html,/나의 운동 종목/);assert.match(html,/선호 포지션 · 주 골키퍼 · 보조 미드필더/);assert.doesNotMatch(html,/undefined|NaN/);
});


test('form text limits match server validation across membership, reports, posts and profiles',async()=>{
  const {context,u,listeners}=app();u.S.club={club:{join_policy:'APPROVAL'},staff:true};
  const limits=(name)=>{const tag=context.captured.html.match(new RegExp(`<(?:(?:input)|(?:textarea))\\b[^>]*\\bname="${name}"[^>]*>`));assert.ok(tag,'Missing form control '+name);return {max:Number(tag[0].match(/maxlength="(\d+)"/)?.[1]),min:Number(tag[0].match(/minlength="(\d+)"/)?.[1]||0)};};
  u.joinClub();assert.equal(limits('message').max,500);
  u.reportForm('CLUB',1);assert.deepEqual(limits('reason'),{min:5,max:1000});
  u.reasonForm('조치','admin-action',{});assert.deepEqual(limits('reason'),{min:3,max:1000});
  u.reasonForm('재확인','registration-action',{});assert.deepEqual(limits('reason'),{min:3,max:500});
  u.attendanceForm({dataset:{id:'2'}});assert.equal(limits('note').max,500);
  u.showAuth(true);assert.deepEqual(limits('name'),{min:2,max:60});assert.equal(limits('region').max,100);assert.equal(limits('email').max,190);
  for(const action of ['edit-profile','create-post']){const b={dataset:{action},disabled:false};for(const listener of listeners.click)await listener({target:{closest(){return b;}},preventDefault(){}});if(action==='edit-profile'){assert.deepEqual(limits('name'),{min:2,max:60});assert.equal(limits('region').max,100);assert.equal(limits('bio').max,1000);}else{assert.equal(limits('title').max,150);assert.equal(limits('body').max,20000);}}
  u.clubForm();assert.equal(limits('bank_account').max,100);assert.equal(limits('bank_holder').max,60);
});


test('club address replaces visible coordinates and stays consistent with place selection and schedule defaults',()=>{
  const {context,u,listeners}=app();
  const address='서울특별시 송파구 올림픽로 424',club={id:1,name:'우리 클럽',sport:'BADMINTON',venue:'체육관',address,description:'소개',region:'서울',visibility:'PUBLIC',join_policy:'OPEN',latitude:37.5,longitude:127.1};
  u.S.club={club,events:[],posts:[],staff:true};
  for(const edit of [false,true]){u.clubForm(edit);const html=context.captured.html;assert.doesNotMatch(html,/위도|경도|좌표/);assert.match(html,/<input type="hidden" name="latitude"/);assert.match(html,/<input type="hidden" name="longitude"/);const input=html.match(/<input[^>]*name="address"[^>]*>/)[0];assert.match(input,/required/);assert.match(input,/maxlength="200"/);assert.doesNotMatch(html.match(/<input[^>]*name="venue"[^>]*>/)[0],/required/);assert.ok(html.indexOf('name="address"')>html.indexOf('name="description"'));assert.match(html,/<label class="field full"><span>운동 장소 주소/);}
  u.eventForm();assert.ok(context.captured.html.includes(`name="location" type="text" value="${address}"`));u.recurrenceForm();assert.ok(context.captured.html.includes(`name="location" type="text" value="${address}"`));
  const overview=u.clubOverview();assert.ok(overview.includes(address));assert.ok(overview.includes('https://map.kakao.com/link/search/'+encodeURIComponent(address)));
  const values={venue:{value:''},address:{value:''},latitude:{value:''},longitude:{value:''}},results={hidden:false};
  const f={dataset:{form:'edit-club'},querySelector(selector){return selector==='#venue-results'?results:values[selector.match(/"([^"]+)"/)[1]];}};
  u.S.placeResults=[{place_name:'실내 체육관',road_address_name:address,address_name:'지번 주소',x:'127.2',y:'37.6'}];u.selectPlace({dataset:{index:'0'},closest(){return f;}});
  assert.equal(values.venue.value,'실내 체육관');assert.equal(values.address.value,address);assert.equal(values.latitude.value,37.6);assert.equal(values.longitude.value,127.2);assert.equal(results.hidden,true);
  for(const listener of listeners.input)listener({target:{matches(selector){return selector==='[name="address"]';},closest(){return f;}}});assert.equal(values.latitude.value,'');assert.equal(values.longitude.value,'');assert.equal(values.address.value,address);
});

function availabilityForm(kind='edit-profile',values={name:'테스트 닉네임'},types={name:'nickname'},excludeId='1'){
  const controls={},messages={},attrs={};const submit={disabled:false},error={hidden:true,textContent:'',scrollIntoView(){}};
  const f={dataset:{form:kind},controls,isConnected:true,reportValidity(){return true;},closest(){return f;},querySelectorAll(selector){return selector==='[data-availability]'?Object.values(controls).filter(c=>c.dataset?.availability):[];},querySelector(selector){if(selector==='[type="submit"]')return submit;if(selector==='.form-error')return error;const key=selector.match(/\[name="([^"]+)"\]/)?.[1];return key?controls[key]:null;},error,submit};
  for(const [key,value] of Object.entries(values)){
    const message={hidden:true,textContent:'',className:''};messages[key]=message;const field={querySelector(selector){return selector==='[data-availability-message]'?message:null;}};attrs[key]={};
    controls[key]={name:key,value,disabled:false,dataset:types[key]?{availability:types[key],excludeId}:undefined,reportValidity(){return true;},setAttribute(k,v){attrs[key][k]=v;},removeAttribute(k){delete attrs[key][k];},closest(selector){return selector==='.availability-field'?field:f;},matches(selector){return selector==='[data-availability]'&&!!types[key];}};
  }
  return {f,controls,messages,attrs};
}
function setApi(context,fn){context.apiStub=fn;vm.runInContext('api=(path,body,options)=>apiStub(path,body,options);',context);}

test('registration, profile and club forms expose the correct availability controls and edit exclusions',async()=>{
  const {context,u,listeners}=app();u.showAuth(true);let html=context.captured.html;assert.equal((html.match(/data-action="check-availability"/g)||[]).length,2);assert.match(html,/data-availability="email"/);assert.match(html,/data-availability="nickname"/);assert.match(html,/>닉네임<\/label>/);assert.doesNotMatch(html,/>이름<\/label>/);
  u.showAuth(false);assert.doesNotMatch(context.captured.html,/check-availability/);
  u.S.club={club:{id:42,name:'기존 클럽'},staff:true};u.clubForm();assert.match(context.captured.html,/data-availability="club" data-exclude-id=""/);u.clubForm(true);assert.match(context.captured.html,/data-availability="club" data-exclude-id="42"/);
  const b={dataset:{action:'edit-profile'},disabled:false};for(const listener of listeners.click)await listener({target:{closest(){return b;}},preventDefault(){}});html=context.captured.html;assert.match(html,/data-availability="nickname" data-exclude-id="1"/);assert.match(html,/>닉네임<\/label>/);
});

test('availability requests encode values, pass authorized edit exclusions, normalize and cache results',async()=>{
  const {context,u,listeners}=app(),calls=[];setApi(context,async(path)=>{calls.push(path);return {available:true,message:'사용할 수 있습니다.',normalized:'정리된 값'};});
  for(const [type,key,exclude] of [['email','email',''],['nickname','name','7'],['club','name','42']]){
    const {controls,messages}=availabilityForm('edit-profile',{[key]:' 값 & 공백 '},{[key]:type},exclude),input=controls[key];
    await u.checkAvailability(input);const url=new URL(calls.at(-1),'http://localhost');assert.equal(url.pathname,'/api/availability');assert.equal(url.searchParams.get('type'),type);assert.equal(url.searchParams.get('value'),' 값 & 공백 ');assert.equal(url.searchParams.get('excludeId'),exclude||null);assert.equal(input.value,'정리된 값');assert.equal(messages[key].hidden,false);assert.match(messages[key].className,/success/);
    const count=calls.length;await u.checkAvailability(input);assert.equal(calls.length,count,'Unchanged available input is cached');input.value='수정한 값';for(const listener of listeners.input)listener({target:input});assert.equal(messages[key].hidden,true);await u.checkAvailability(input);assert.equal(calls.length,count+1);
  }
});

test('unchecked profile nickname is automatically checked and normalized before the actual save request',async()=>{
  const {context,listeners}=app(),calls=[],{f}=availabilityForm('edit-profile',{name:'  새 닉네임  ',region:'서울',bio:'함께 운동해요'},{name:'nickname'},'1');
  setApi(context,async(path,body)=>{calls.push({path,body});return path.startsWith('/api/availability?')?{available:true,message:'사용할 수 있습니다.',normalized:'새 닉네임'}:{ok:true};});
  for(const listener of listeners.submit)await listener({target:f,preventDefault(){}});
  assert.equal(new URL(calls[0].path,'http://localhost').searchParams.get('excludeId'),'1');assert.deepEqual(plain(calls[1]),{path:'/api/profile',body:{name:'새 닉네임',region:'서울',bio:'함께 운동해요'}});assert.equal(f.error.hidden,true);
});

test('a duplicate result blocks submit inline and the check button can request a fresh result',async()=>{
  const {context,u,listeners}=app(),calls=[],{f,controls,messages}=availabilityForm();setApi(context,async(path,body)=>{calls.push({path,body});return {available:false,message:'이미 사용 중인 닉네임입니다.',normalized:controls.name.value};});
  await u.checkAvailability(controls.name);assert.match(messages.name.className,/error/);assert.equal(messages.name.hidden,false);
  for(const listener of listeners.submit)await listener({target:f,preventDefault(){}});assert.equal(calls.length,1);assert.equal(f.error.hidden,false);assert.match(f.error.textContent,/이미 사용 중/);assert.equal(f.submit.disabled,false);
  const b={dataset:{action:'check-availability',field:'name'},closest(){return f;}};for(const listener of listeners.click)await listener({target:{closest(){return b;}},preventDefault(){}});assert.equal(calls.length,2);assert.ok(calls.every(c=>c.path.startsWith('/api/availability?')));
});

test('an availability response for an edited input cannot restore an obsolete success message',async()=>{
  const {context,u,listeners}=app(),{controls,messages}=availabilityForm();let complete;setApi(context,()=>new Promise(resolve=>{complete=resolve;}));const pending=u.checkAvailability(controls.name);controls.name.value='다른 닉네임';for(const listener of listeners.input)listener({target:controls.name});complete({available:true,message:'사용할 수 있습니다.',normalized:'이전 닉네임'});assert.equal((await pending).stale,true);assert.equal(controls.name.value,'다른 닉네임');assert.equal(messages.name.hidden,true);
});

test('notifications use bell SVGs and top account provides an explicit mobile-visible logout action',async()=>{
  const {context,u,listeners}=app();u.chrome();const header=context.document.querySelector('#top-account').innerHTML;assert.match(header,/top-account-user/);assert.match(header,/테스트 회원/);assert.match(header,/data-action="logout"[^>]*>로그아웃<\/button>/);const style=fs.readFileSync(css,'utf8');assert.match(style,/\.top-account-user \.logout-button\{display:inline-flex/);assert.match(style,/\.topbar \.top-account-user \.account strong\{display:block/);
  const index=fs.readFileSync(path.resolve(path.dirname(script),'index.html'),'utf8');assert.equal((index.match(/data-icon="bell"/g)||[]).length,3);assert.doesNotMatch(index,/notifications[^>]*>♧/);assert.match(u.bellIcon(),/aria-hidden="true"/);
  setApi(context,async(path)=>path==='/api/notifications'?[{id:1,title:'새 소식',body:'참석 확정',type:'ATTENDANCE',is_read:false,link:'#/events/1',created_at:'2026-11-16T09:00:00'}]:[]);const html=await u.notificationPage();assert.match(html,/data-icon="bell"/);assert.doesNotMatch(html,/♧/);
  const calls=[];setApi(context,async(path,body)=>{calls.push({path,body});return {};});vm.runInContext('csrf=async()=>{};',context);const b={dataset:{action:'logout'}};for(const listener of listeners.click)await listener({target:{closest(){return b;}},preventDefault(){}});assert.deepEqual(plain(calls),[{path:'/api/auth/logout',body:{}}]);
});

const guideFirst=['guide','registrations','rotation'],rotationFirst=['rotation','guide','registrations'];
const sectionOrder=container=>container.children.map(node=>node.dataset.eventSection);
const htmlSectionOrder=html=>[...html.matchAll(/data-event-section="(guide|registrations|rotation)"/g)].map(match=>match[1]);
function openedEvent(options={}){
  const starts=Date.parse(options.starts_at||fixtures.eventStart),h=app({now:starts-1000}),detail=fixtures.timedEvent(options);
  h.u.S.event=detail;h.context.location.hash=`#/events/${detail.event.id}`;h.container=h.mountSections(detail.event.id);h.starts=starts;return h;
}

test('OPEN section priority changes exactly at the scheduled start, without changing completed or cancelled priorities',()=>{
  const {u}=app(),starts=Date.parse(fixtures.eventStart);
  for(const status of ['OPEN','COMPLETED','CANCELLED'])for(const offset of [-1,0,1]){
    const expected=status==='OPEN'&&offset>=0?rotationFirst:guideFirst;
    assert.deepEqual(plain(u.eventSectionOrder(fixtures.timedEvent({status}).event,starts+offset)),expected,`${status} at ${offset}ms`);
  }
  assert.deepEqual(plain(u.eventSectionOrder({status:'OPEN',starts_at:'invalid'},starts)),guideFirst);
});

test('actual event HTML puts the right section first for members and staff before, at and after the start',async()=>{
  const {u,clock}=app(),starts=Date.parse(fixtures.eventStart);
  for(const staff of [false,true])for(const status of ['OPEN','COMPLETED','CANCELLED'])for(const offset of [-1,0,1]){
    clock.set(starts+offset);u.S.event=fixtures.timedEvent({status,staff});
    const html=await u.eventPage(1),expected=status==='OPEN'&&offset>=0?rotationFirst:guideFirst;
    assert.deepEqual(htmlSectionOrder(html),expected,`${staff?'staff':'member'} ${status} at ${offset}ms`);
    assert.match(html,/data-event-sections="1"/);assert.ok(html.includes(`data-event-priority="${expected[0]}"`));
  }
});

test('an open event left on screen automatically moves existing section nodes after the start without refetching',async()=>{
  const {u,context,container,clock,starts}=openedEvent(),original=[...container.children];u.S.round=3;
  u.bindView();assert.deepEqual(sectionOrder(container),guideFirst);assert.equal(clock.pending().length,1);
  await clock.advanceTo(starts+20);
  assert.deepEqual(sectionOrder(container),rotationFirst);assert.equal(container.dataset.eventPriority,'rotation');
  assert.ok(container.children.every(node=>original.includes(node)),'Existing sections must be moved, not replaced');
  assert.equal(u.S.round,3);assert.equal(context.calls.length,0);assert.equal(context.document.querySelector('#content').htmlWrites,0);assert.equal(clock.pending().length,0);
});

test('completed and cancelled events keep the original order and do not schedule a start transition',async()=>{
  for(const status of ['COMPLETED','CANCELLED']){
    const {u,container,clock,starts}=openedEvent({status});u.startEventOrderTimer();assert.equal(clock.pending().length,0);
    await clock.advanceTo(starts+60000);assert.deepEqual(sectionOrder(container),guideFirst);
  }
});

test('visibility and window focus recheck time when a backgrounded browser delayed the start timer',async()=>{
  for(const signal of ['visibilitychange','focus']){
    const {u,context,container,clock,starts,emit}=openedEvent();u.startEventOrderTimer();clock.set(starts+120000);
    if(signal==='visibilitychange'){
      context.document.hidden=true;await emit(signal);assert.deepEqual(sectionOrder(container),guideFirst);
      context.document.hidden=false;await emit(signal);
    }else await emit(signal,{},'window');
    assert.deepEqual(sectionOrder(container),rotationFirst);assert.equal(clock.pending().length,0);assert.equal(context.calls.length,0);
  }
});

test('leaving an event route cancels its timer and a previously queued callback cannot change the new page',async()=>{
  const {u,context,container,clock,starts}=openedEvent();u.startEventOrderTimer();const oldCallback=clock.pending()[0].fn;
  context.location.hash='#/profile';await u.route();const content=context.document.querySelector('#content'),html=content.innerHTML,calls=context.calls.length;
  assert.equal(clock.pending().length,0);assert.match(html,/나의 운동 프로필/);
  clock.set(starts+20);await oldCallback();
  assert.equal(content.innerHTML,html);assert.equal(context.calls.length,calls);assert.deepEqual(sectionOrder(container),guideFirst);
});

test('an old event callback cannot reorder another event or cancel its independent start timer',async()=>{
  const h=openedEvent(),{u,context,clock,starts}=h;u.startEventOrderTimer();const oldCallback=clock.pending()[0].fn,oldContainer=h.container;
  const secondStarts=starts+60000;u.S.event=fixtures.timedEvent({id:2,starts_at:new Date(secondStarts).toISOString()});u.S.render++;
  context.location.hash='#/events/2';const second=h.mountSections(2);u.startEventOrderTimer();
  clock.set(starts+20);await oldCallback();assert.deepEqual(sectionOrder(second),guideFirst);assert.deepEqual(sectionOrder(oldContainer),guideFirst);assert.equal(clock.pending().length,1);
  await clock.advanceTo(secondStarts+20);assert.deepEqual(sectionOrder(second),rotationFirst);assert.equal(context.calls.length,0);
});

test('a start transition preserves an open modal draft and applies the new order only after closing it',async()=>{
  const {u,context,container,clock,starts,element}=openedEvent(),dialog=context.document.querySelector('#modal'),content=context.document.querySelector('#modal-content');
  const form=element(),draft={value:'작성 중인 입금자명',selectionStart:4};form.controls={payer_name:draft};content.appendChild(form);dialog.open=true;u.S.modal={userId:7};
  const writes=content.htmlWrites;u.startEventOrderTimer();await clock.advanceTo(starts+20);
  assert.deepEqual(sectionOrder(container),guideFirst);assert.equal(dialog.open,true);assert.equal(content.children[0],form);assert.equal(form.controls.payer_name,draft);assert.equal(draft.value,'작성 중인 입금자명');assert.equal(draft.selectionStart,4);assert.equal(content.htmlWrites,writes);assert.equal(context.calls.length,0);
  dialog.close();await Promise.resolve();
  assert.deepEqual(sectionOrder(container),rotationFirst);assert.equal(content.children[0],form);assert.equal(draft.value,'작성 중인 입금자명');assert.equal(content.htmlWrites,writes);
});

test('typing in an inline form defers section moves until focus leaves and preserves the edited value',async()=>{
  const {u,context,container,clock,starts,emit,element}=openedEvent(),form=element(),draft={value:'저장하지 않은 메모',selectionStart:6,closest(){return form;}};
  form.controls={note:draft};container.children[0].appendChild(form);context.document.activeElement=draft;
  u.startEventOrderTimer();await clock.advanceTo(starts+20);assert.deepEqual(sectionOrder(container),guideFirst);assert.equal(draft.value,'저장하지 않은 메모');
  context.document.activeElement=null;await emit('focusout',{target:draft});await clock.advanceBy(0);
  assert.deepEqual(sectionOrder(container),rotationFirst);assert.equal(form.controls.note,draft);assert.equal(draft.value,'저장하지 않은 메모');assert.equal(draft.selectionStart,6);assert.equal(context.calls.length,0);
});

test('late event responses cannot replace a newer event or a different route after navigation',async()=>{
  const first=app({now:Date.parse(fixtures.eventStart)}),resolvers={};
  setApi(first.context,path=>new Promise(resolve=>{resolvers[path]=resolve;}));
  const older=first.u.eventPage(1),newer=first.u.eventPage(2);
  resolvers['/api/events/2'](fixtures.timedEvent({id:2}));assert.match(await newer,/data-event-sections="2"/);
  resolvers['/api/events/1'](fixtures.timedEvent({id:1}));assert.equal(await older,'');assert.equal(first.u.S.event.event.id,2);

  const second=app(),preserved=fixtures.timedEvent({id:2});second.u.S.event=preserved;let finish;
  setApi(second.context,path=>path.startsWith('/api/events/')?new Promise(resolve=>{finish=resolve;}):Promise.resolve(path==='/api/profile'?fixtures.profile:[]));
  const pending=second.u.eventPage(1);second.context.location.hash='#/profile';await second.u.route();
  const profileHtml=second.context.document.querySelector('#content').innerHTML;finish(fixtures.timedEvent({id:1}));
  assert.equal(await pending,'');assert.equal(second.u.S.event,preserved);assert.equal(second.context.document.querySelector('#content').innerHTML,profileHtml);
});

function manualMoveForm(resource,position){
  const controls={resource_label:{name:'resource_label',value:resource,disabled:false}};
  if(position!==undefined)controls.position={name:'position',value:position,disabled:false};
  const error={hidden:true,textContent:'',scrollIntoView(){}},submit={disabled:false};
  const positions={hidden:false,disabled:false,querySelector(selector){return selector==='[name="position"]'?controls.position:null;}};
  const f={dataset:{form:'manual-assignment'},controls,isConnected:true,error,submit,positions,reportValidity(){return true;},closest(){return f;},querySelectorAll(){return [];},querySelector(selector){if(selector==='.form-error')return error;if(selector==='[type="submit"]')return submit;if(selector==='#assignment-position-fields')return controls.position?positions:null;const name=selector.match(/\[name="([^"]+)"\]/)?.[1];return f.controls[name]||null;}};
  controls.resource_label.closest=()=>f;controls.resource_label.matches=selector=>selector==='[data-form="manual-assignment"] [name="resource_label"]';return f;
}
async function submitForm(h,form){for(const listener of h.listeners.submit)await listener({target:form,preventDefault(){}});}
async function clickAction(h,data){const b={dataset:data,disabled:false};for(const listener of h.listeners.click)await listener({target:{closest(){return b;}},preventDefault(){}});}

test('the move dialog asks only for a destination and optional futsal position, without category, team or group inputs',()=>{
  for(const sport of ['BADMINTON','FUTSAL']){
    const {u,context}=app();u.S.event=fixtures.assignedEvent({sport});u.S.round=1;u.assignmentForm(5);
    const html=context.captured.html;assert.doesNotMatch(html,/name="(?:category|side|group_label)"/);assert.match(html,/<select name="resource_label"/);
    for(const label of [`1번 ${sport==='FUTSAL'?'구장':'코트'}`,`2번 ${sport==='FUTSAL'?'구장':'코트'}`,`3번 ${sport==='FUTSAL'?'구장':'코트'}`,'휴식 구역'])assert.ok(html.includes(`value="${label}"`));
    assert.deepEqual(plain(context.captured.state),{userId:5,round:1,eventId:1});
    if(sport==='FUTSAL'){const pos=fieldset(html,'assignment-position-fields');assert.match(pos.attrs,/hidden/);assert.match(pos.attrs,/disabled/);assert.match(pos.body,/<select[^>]+disabled/);assert.match(pos.body,/자동 선택/);u.assignmentForm(1);const playing=fieldset(context.captured.html,'assignment-position-fields');assert.doesNotMatch(playing.attrs,/hidden|disabled/);assert.doesNotMatch(playing.body,/<select[^>]+disabled/);assert.match(playing.body,/value="GK" selected/);}
    else assert.doesNotMatch(html,/name="position"/);
  }
});

test('actual move submits send only the destination and automatic placement request for game, lesson and rest moves',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent();u.S.round=1;
  for(const [userId,destination] of [[5,'1번 코트'],[6,'2번 코트'],[1,'휴식 구역']]){
    u.assignmentForm(userId);const f=manualMoveForm(destination);
    // Older cached controls must not override the server's derived category or team.
    for(const [name,value] of Object.entries({category:'LESSON',side:'B',group_label:'이전 그룹'}))f.controls[name]={name,value};
    await submitForm(h,f);
    assert.deepEqual(plain(context.calls.at(-1)),{path:'/api/events/1/assignments',body:{resource_label:destination,user_id:userId,round_no:1,auto_place:true}});
    assert.equal(f.error.hidden,true);assert.equal(f.submit.disabled,false);
  }
});

test('changing a futsal move to rest clears and disables the position, then reenables it for a court',async()=>{
  const h=app(),{u,context,listeners}=h;u.S.event=fixtures.assignedEvent({sport:'FUTSAL'});u.S.round=1;u.assignmentForm(1);
  const f=manualMoveForm('1번 구장','GK');f.controls.resource_label.value='휴식 구역';
  for(const listener of listeners.change)listener({target:f.controls.resource_label});
  assert.equal(f.positions.hidden,true);assert.equal(f.positions.disabled,true);assert.equal(f.controls.position.disabled,true);assert.equal(f.controls.position.value,'');
  await submitForm(h,f);assert.deepEqual(plain(context.calls.at(-1).body),{resource_label:'휴식 구역',user_id:1,round_no:1,auto_place:true});
  f.controls.resource_label.value='3번 구장';for(const listener of listeners.change)listener({target:f.controls.resource_label});
  assert.equal(f.positions.hidden,false);assert.equal(f.positions.disabled,false);assert.equal(f.controls.position.disabled,false);assert.equal(f.controls.position.value,'');
});

test('futsal move submits an explicit position only for a court and keeps blank positions available for server selection',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent({sport:'FUTSAL'});u.S.round=1;
  for(const [destination,position,extra] of [['3번 구장','FW',{position:'FW'}],['3번 구장','',{}],['휴식 구역','GK',{}]]){
    u.assignmentForm(5);await submitForm(h,manualMoveForm(destination,position));
    assert.deepEqual(plain(context.calls.at(-1).body),{resource_label:destination,user_id:5,round_no:1,auto_place:true,...extra});
  }
});

test('resting members appear in an escaped aside list below the pre-exercise notice and never as court cards',async()=>{
  const {u}=app();u.S.event=fixtures.assignedEvent();u.S.round=1;
  const courts=u.assignmentView(),rest=u.restAssignmentsPanel(),page=await u.eventPage(1);
  assert.doesNotMatch(courts,/class="court rest"|휴식 구역|휴식 &lt;script&gt;|레슨 휴식/);assert.match(courts,/1번 코트/);assert.match(courts,/2번 코트/);
  assert.match(rest,/data-rest-panel/);assert.match(rest,/<ul class="rest-roster">/);assert.match(rest,/휴식 &lt;script&gt;/);assert.match(rest,/레슨 휴식/);assert.doesNotMatch(rest,/<script>/);assert.match(rest,/2명/);
  assert.ok(page.indexOf('data-rest-panel')>page.indexOf('운동 전 확인해 주세요'));assert.ok(page.indexOf('data-rest-panel')>page.indexOf('<aside>'));assert.ok(page.indexOf('data-rest-panel')<page.indexOf('</aside>'));
});

test('the basketball round action updates both court and rest views and a rest-list move uses the selected round',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent({sport:'BASKETBALL'});u.S.round=1;context.location.hash='#/events/1';
  await clickAction(h,{action:'round',round:'2'});assert.equal(u.S.round,2);
  const rest=u.restAssignmentsPanel(),html=context.document.querySelector('#content').innerHTML;
  assert.match(rest,/2라운드/);assert.match(rest,/경기 하나/);assert.match(rest,/레슨 회원/);assert.doesNotMatch(rest,/휴식 &lt;script&gt;|레슨 휴식/);assert.ok(html.includes(rest));
  assert.doesNotMatch(u.assignmentView(),/경기 하나|레슨 회원/);assert.match(u.assignmentView(),/휴식 &lt;script&gt;/);
  await clickAction(h,{action:'manual-assignment',id:'1'});assert.deepEqual(plain(context.captured.state),{userId:1,round:2,eventId:1});
});

test('unassigned, no-rest and all-rest basketball rounds have useful empty states while keeping round controls',()=>{
  const {u}=app();u.S.event=fixtures.assignedEvent({sport:'BASKETBALL'});u.S.event.assignments=[];assert.match(u.restAssignmentsPanel(),/배정 전|라운드가 배정되면/);assert.doesNotMatch(u.restAssignmentsPanel(),/<li>/);
  u.S.event=fixtures.assignedEvent({sport:'BASKETBALL'});u.S.event.assignments=u.S.event.assignments.filter(a=>a.category!=='REST');u.S.round=1;assert.match(u.restAssignmentsPanel(),/이 라운드에는 휴식 인원이 없습니다/);assert.match(u.restAssignmentsPanel(),/0명/);
  u.S.event=fixtures.assignedEvent({sport:'BASKETBALL'});u.S.event.assignments=u.S.event.assignments.filter(a=>a.category==='REST');u.S.round=1;
  const courts=u.assignmentView();assert.match(courts,/data-round="1"/);assert.match(courts,/data-round="2"/);assert.doesNotMatch(courts,/class="court /);assert.match(u.restAssignmentsPanel(),/2명/);
});

test('rest and court move actions are available only to staff on an OPEN event',()=>{
  const {u}=app();
  for(const staff of [false,true])for(const status of ['OPEN','COMPLETED','CANCELLED']){
    u.S.event=fixtures.assignedEvent({staff,status});u.S.round=1;const allowed=staff&&status==='OPEN';
    assert.equal(u.assignmentView().includes('data-action="manual-assignment"'),allowed);assert.equal(u.restAssignmentsPanel().includes('data-action="manual-assignment"'),allowed);
    assert.ok(u.restAssignmentsPanel().includes('휴식 &lt;script&gt;'));
  }
});

test('a server placement rejection stays inline without losing the destination, and stale-event forms cannot submit',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent();u.S.round=1;u.assignmentForm(5);
  const f=manualMoveForm('1번 코트'),calls=[];context.document.querySelector('#modal').open=true;
  setApi(context,async(path,body)=>{calls.push({path,body});throw new Error('이 코트·구장의 정원이 찼습니다.');});
  await submitForm(h,f);assert.equal(calls.length,1);assert.equal(f.error.hidden,false);assert.match(f.error.textContent,/정원이 찼습니다/);assert.equal(f.controls.resource_label.value,'1번 코트');assert.equal(f.submit.disabled,false);assert.equal(context.document.querySelector('#modal').open,true);
  u.S.event.event.id=2;await submitForm(h,f);assert.equal(calls.length,1);assert.match(f.error.textContent,/운동 화면이 변경/);assert.equal(f.controls.resource_label.value,'1번 코트');
});

test('bulk attendance selects only confirmed paid-or-free unchecked participants and submits selected IDs',async()=>{
  const h=app(),{u,context,listeners}=h;u.S.event=fixtures.event('BADMINTON');
  u.S.event.registrations=[
    {user_id:1,name:'유료 <회원>',status:'CONFIRMED',payment_status:'CONFIRMED',amount:5000,attendance:'UNCHECKED'},
    {user_id:2,name:'무료 회원',status:'CONFIRMED',payment_status:'UNPAID',amount:0,attendance:'UNCHECKED'},
    {user_id:3,status:'CONFIRMED',payment_status:'UNPAID',amount:5000,attendance:'UNCHECKED'},
    {user_id:4,status:'CONFIRMED',payment_status:'REQUESTED',amount:5000,attendance:'UNCHECKED'},
    {user_id:5,status:'CONFIRMED',payment_status:'CONFIRMED',amount:5000,attendance:'PRESENT'},
    {user_id:6,status:'CONFIRMED',payment_status:'CONFIRMED',amount:5000,attendance:'NOSHOW'},
    {user_id:7,status:'WAITLIST',payment_status:'CONFIRMED',amount:5000,attendance:'UNCHECKED'},
    {user_id:8,status:'CANCELLED',payment_status:'CONFIRMED',amount:5000,attendance:'UNCHECKED'}
  ];
  assert.deepEqual(plain(u.attendanceCandidates().map(r=>r.user_id)),[1,2]);const table=u.staffRegistrationTable();assert.equal((table.match(/data-attendance-select=/g)||[]).length,2);assert.match(table,/data-attendance-all/);assert.match(table,/입금 확인 완료 또는 무료/);
  const all={checked:true,matches:s=>s==='[data-attendance-all]'};for(const listener of listeners.change)listener({target:all});assert.deepEqual(plain(u.attendanceSelectedIds()),[1,2]);
  const one={checked:false,dataset:{attendanceSelect:'2'},matches:s=>s==='[data-attendance-select]'};for(const listener of listeners.change)listener({target:one});assert.deepEqual(plain(u.attendanceSelectedIds()),[1]);
  u.bulkAttendanceForm();assert.deepEqual(plain(context.captured.state),{eventId:1,userIds:[1]});assert.match(context.captured.html,/유료 &lt;회원&gt;/);assert.doesNotMatch(context.captured.html,/<회원>/);
  const f=manualMoveForm('');f.dataset.form='bulk-attendance';f.controls={};setApi(context,async(path,body)=>{context.calls.push({path,body});return {updated:1,skipped:0};});await submitForm(h,f);assert.deepEqual(plain(context.calls.at(-1)),{path:'/api/events/1/attendance/bulk',body:{user_ids:[1],attendance:'PRESENT'}});
  assert.match(table,/data-action="bulk-attendance-all"/);assert.match(table,/대상 2명 모두 출석/);await clickAction(h,{action:'bulk-attendance-all'});assert.deepEqual(plain(u.attendanceSelectedIds()),[1,2]);assert.deepEqual(plain(context.captured.state),{eventId:1,userIds:[1,2]});
});

test('start exercise button appears after attendance and moves to the court page',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.event('BADMINTON');u.S.event.event.status='OPEN';
  u.S.event.registrations=[{user_id:1,status:'CONFIRMED',payment_status:'CONFIRMED',amount:5000,attendance:'UNCHECKED'}];
  let table=u.staffRegistrationTable();assert.match(table,/data-action="start-exercise"[^>]*disabled/);assert.match(table,/출석한 회원이 있어야/);
  const before=context.location.hash;await clickAction(h,{action:'start-exercise'});assert.equal(context.location.hash,before);
  u.S.event.registrations[0].attendance='PRESENT';table=u.staffRegistrationTable();
  assert.match(table,/운동 시작 → 코트 배정/);assert.doesNotMatch(table,/data-action="start-exercise"[^>]*disabled/);assert.match(table,/출석 1명 · 출석 처리 완료/);
  await clickAction(h,{action:'start-exercise'});assert.equal(context.location.hash,`/events/${u.S.event.event.id}/court`);
  u.S.event.event.status='COMPLETED';assert.doesNotMatch(u.staffRegistrationTable(),/start-exercise/);
});

test('court attendance marks the member present and sends them to the rest area',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.event('BADMINTON');u.S.event.event.status='OPEN';u.S.event.staff=true;u.S.event.assignments=[];
  u.S.event.registrations=[{user_id:7,status:'CONFIRMED',payment_status:'CONFIRMED',amount:0,attendance:'UNCHECKED'}];
  setApi(context,async(path,body)=>{context.calls.push({path,body});return path.startsWith('/api/events/')&&!body?u.S.event:{ok:true};});
  vm.runInContext('route=async(o)=>{routeArgs.push(o);};',Object.assign(context,{routeArgs:[]}));
  await u.courtPresent(7);const id=u.S.event.event.id;
  assert.deepEqual(plain(context.calls.slice(-2)),[{path:`/api/events/${id}/registrations/7`,body:{action:'ATTENDANCE',attendance:'PRESENT',note:''}},{path:`/api/events/${id}/assignments`,body:{resource_label:'휴식 구역',user_id:7,round_no:1,auto_place:true}}]);
  assert.deepEqual(plain(context.routeArgs),[{keepScroll:true}]);
});

test('opening the inbox marks unread notifications as read and clears the count',async()=>{
  const h=app(),{u,context}=h;const list=[{id:2,title:'노쇼로 기록되었습니다',body:'지난주 정기 운동',type:'ATTENDANCE_NOSHOW',is_read:false,link:'#/events/5',created_at:'2026-11-19T23:00:00'},{id:1,title:'예전 알림',body:'읽은 알림',type:'ATTENDANCE',is_read:true,link:'#/events/1',created_at:'2026-11-10T09:00:00'}];
  setApi(context,async(path,body)=>{context.calls.push({path,body});return path==='/api/notifications'?list:{ok:true};});
  const html=await u.notificationPage();
  assert.ok(context.calls.some(c=>c.path==='/api/notifications/read'));
  assert.equal(u.S.notifications.filter(n=>!n.is_read).length,0);
  assert.match(html,/노쇼로 기록되었습니다 <span class="badge lime">NEW/);  // 이번에 연 화면에서는 어떤 게 새 알림이었는지 보여줌
  context.calls.length=0;list.forEach(n=>n.is_read=true);await u.notificationPage();assert.ok(!context.calls.some(c=>c.path==='/api/notifications/read'));  // 새 알림이 없으면 다시 보내지 않음
});

test('gym operator page asks for business approval before gyms can be listed',()=>{
  const {u}=app();
  u.S.gymOperator={application:null,gyms:[],rentals:[]};let html=u.gymManageHtml();assert.match(html,/data-form="gym-operator-apply"/);assert.match(html,/사업자등록번호/);assert.doesNotMatch(html,/data-action="gym-form"/);
  u.S.gymOperator={application:{id:3,status:'PENDING',business_name:'센터',business_number:'1058170004',representative:'대표',phone:'02-000-0000'},gyms:[],rentals:[]};html=u.gymManageHtml();assert.match(html,/승인 대기/);assert.match(html,/105-81-70004/);assert.doesNotMatch(html,/data-action="gym-form"/);assert.doesNotMatch(html,/data-form="gym-operator-apply"/);
  u.S.gymOperator.application.status='REJECTED';u.S.gymOperator.application.review_reason='상호 불일치';html=u.gymManageHtml();assert.match(html,/상호 불일치/);assert.match(html,/다시 신청하기/);
  u.S.gymOperator.application.status='APPROVED';u.S.gymOperator.gyms=[{id:1,name:'<체육관>',region:'서울',sports:'BADMINTON',courts:4,hourly_fee:20000,open_hour:6,close_hour:23,active:true}];
  u.S.gymOperator.rentals=[{id:9,gym_id:1,gym_name:'체육관',user_name:'회원',user_email:'a@b.c',starts_at:'2099-01-01T19:00:00',ends_at:'2099-01-01T21:00:00',courts:2,hourly_fee:20000,total_fee:80000,status:'REQUESTED'}];
  html=u.gymManageHtml();assert.match(html,/data-action="gym-form"/);assert.match(html,/&lt;체육관&gt;/);assert.match(html,/20,000원/);assert.match(html,/data-decision="APPROVE"/);assert.match(html,/대기 1건/);
  assert.match(u.rentalTotalText(20000,2,3),/120,000원/);
});

test('gemini advice renders as short item lines with 만원 prices, total and an over-budget warning',()=>{
  const {u}=app();
  assert.equal(u.manwon(200000),'20만원');assert.equal(u.manwon(85000),'8.5만원');assert.equal(u.manwon(5000),'5,000원');
  const html=u.adviceHtml({items:[{category:'라켓',name:'<b>입문 라켓</b>',condition:'USED',price_min:40000,price_max:60000,reason:'가벼움',search_url:'https://search.shopping.naver.com/search/all?query=x'},{category:'신발',name:'배드민턴화',condition:'NEW',price_min:70000,price_max:90000,reason:'접지',search_url:'javascript:alert(1)'}],tips:['줄 상태 확인'],total_min:110000,total_max:150000,budget:100000,over_budget:true});
  assert.match(html,/4~6만원/);assert.match(html,/11~15만원/);assert.match(html,/예산 10만원/);assert.match(html,/예산을 넘을 수 있어요/);assert.match(html,/중고/);
  assert.match(html,/&lt;b&gt;입문 라켓/);assert.doesNotMatch(html,/javascript:/);assert.equal((html.match(/검색 ↗/g)||[]).length,1);
  assert.equal(u.adviceHtml(null),'');
});

test('only a sole active owner sees club deletion and the confirmation posts the exact club name',async()=>{
  const h=app(),{u,context}=h;setApi(context,async(path,body,options)=>{context.calls.push(options?.method?{path,body,method:options.method}:{path,body});return path.endsWith('/transfers')||path.endsWith('/audit')?[]:{ok:true};});
  u.S.club={club:{id:8,name:'마지막 <클럽>'},owner:true,staff:true,stats:{members:1},can_delete:true};assert.equal(u.canDeleteClub(),true);let page=await u.clubSettings();assert.match(page,/data-action="delete-club"/);assert.doesNotMatch(page,/data-action="leave-club"/);
  await clickAction(h,{action:'delete-club'});assert.deepEqual(plain(context.captured.state),{clubId:8,clubName:'마지막 <클럽>'});assert.match(context.captured.html,/마지막 &lt;클럽&gt;/);
  vm.runInContext('bootstrap=async()=>{};',context);const f=manualMoveForm('');f.dataset.form='delete-club';f.controls={reason:{name:'reason',value:'운영 종료'}};await submitForm(h,f);assert.deepEqual(plain(context.calls.at(-1)),{path:'/api/clubs/8',body:{confirm_name:'마지막 <클럽>',reason:'운영 종료'},method:'DELETE'});
  u.S.club={club:{id:8,name:'여러 회원'},owner:true,staff:true,stats:{members:2},can_delete:false};assert.equal(u.canDeleteClub(),false);page=await u.clubSettings();assert.doesNotMatch(page,/data-action="delete-club"/);assert.match(page,/관리자를 양도/);u.S.club.owner=false;assert.equal(u.canDeleteClub(),false);
});

test('only basketball shows round controls while other sports use a single assignment',()=>{
  const {u,context}=app();for(const {sport} of fixtures.sports){u.S.event=fixtures.assignedEvent({sport});u.S.round=2;const court=u.assignmentView(),basket=sport==='BASKETBALL';assert.equal(court.includes('round-tabs'),basket);assert.equal(u.S.round,basket?2:1);u.autoAssignmentForm();const html=context.captured.html;assert.equal(/name="rounds" type="number"/.test(html),basket);assert.equal(/type="hidden" name="rounds" value="1"/.test(html),!basket);assert.equal(u.allocationTitle(sport),basket?'코트 · 팀 · 로테이션':'코트 · 인원 배정');if(!basket)assert.doesNotMatch(u.restAssignmentsPanel(),/라운드/);}
});

test('space settings display custom capacities and disabled spaces are excluded from move destinations',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent({sport:'FUTSAL'});u.S.event.spaces=[{space_no:1,label:'작은 구장',capacity:8},{space_no:2,label:'A & B 구장',capacity:14},{space_no:3,label:'미사용 구장',capacity:0}];const panel=u.eventSpacesPanel();assert.match(panel,/코트 · 구장 인원 설정/);assert.match(panel,/0명은 사용하지 않는/);assert.match(panel,/value="8"/);assert.match(panel,/value="14"/);assert.match(panel,/A &amp; B/);u.assignmentForm(5);assert.match(context.captured.html,/value="작은 구장"/);assert.match(context.captured.html,/value="A &amp; B 구장"/);assert.doesNotMatch(context.captured.html,/미사용 구장/);
  const f=manualMoveForm('');f.dataset.form='event-spaces';f.controls={};const base=f.querySelectorAll;f.querySelectorAll=selector=>selector==='[data-space-row]'?u.S.event.spaces.map(space=>({dataset:{spaceNo:String(space.space_no)},querySelector:q=>({value:q==='[data-space-label]'?space.label:String(space.capacity)})})):base(selector);await submitForm(h,f);assert.deepEqual(plain(context.calls.at(-1)),{path:'/api/events/1/spaces',body:{spaces:plain(u.S.event.spaces)}});
  const page=await u.eventPage(1);assert.match(page,/event-venue-link/);assert.ok(page.indexOf('코트 · 구장 인원 설정')>page.indexOf('data-rest-panel'));assert.match(page,/<details class="panel space-settings">/);assert.ok(page.indexOf('data-next-up-panel')<page.indexOf('운동 전 확인해 주세요'));
});

test('futsal creation defaults to one field and exposes an editable initial capacity',()=>{
  const {u,context}=app();u.S.club={club:{sport:'FUTSAL',address:'서울 운동장'}};u.eventForm();let html=context.captured.html;assert.match(html,/name="courts" type="number" value="1"/);assert.match(html,/name="court_capacity" type="number" value="10"/);u.recurrenceForm();html=context.captured.html;assert.match(html,/name="courts" type="number" value="1"/);
});

const realProduct={id:1,name:'테스트 라켓 <script>',sport:'BADMINTON',level:'BEGINNER',price:59000,stock:3,description:'등록 설명 <img>',merchant:'판매처',affiliate_url:'https://shop.example.test/item/1',affiliate:true,demo:false,active:true,updated_at:'2026-11-18T10:20:00',source:'ADMIN'};
const demoProduct={...realProduct,id:2,name:'(시연) 입문 라켓',demo:true,source:'DEMO',affiliate_url:'https://shop.example.test/hidden-demo'};

test('equipment page is public and shows only Gemini advice, never a registered-product list',async()=>{
  const {u,context}=app();u.S.boot.me=null;setApi(context,async(path)=>{context.calls.push({path});return {products:[{id:1,name:'등록 라켓'}],geminiConfigured:false};});const html=await u.equipmentPage();
  assert.deepEqual(plain(context.calls),[{path:'/api/equipment'}]);assert.match(html,/AI 미연결/);assert.doesNotMatch(html,/등록 라켓|equipment-results|product-card|로그인이 필요/);
  u.S.equipmentCatalog={geminiConfigured:true};assert.match(u.equipmentPageHtml(),/Gemini 연결/);assert.match(u.equipmentPageHtml(),/예산 \(만원, 선택\)/);
  const index=fs.readFileSync(path.resolve(path.dirname(script),'index.html'),'utf8');assert.equal((index.match(/href="#\/equipment"/g)||[]).length,2);
});
test('equipment chat sends the budget in won and renders the Gemini advice card',async()=>{
  const h=app(),{u,context}=h;u.S.boot.me=null;u.S.equipmentCatalog={geminiConfigured:true};const f=manualMoveForm('');f.dataset.form='equipment-recommend';f.controls=Object.fromEntries(Object.entries({sport:'BADMINTON',level:'BEGINNER',budget:'8',message:'가벼운 라켓을 찾습니다.'}).map(([name,value])=>[name,{name,value}]));
  setApi(context,async(path,body)=>{context.calls.push({path,body});return {answer:'가벼운 <라켓> 조합이에요.',mode:'GEMINI',geminiConfigured:true,advice:{items:[{category:'라켓',name:'입문 라켓',condition:'NEW',price_min:50000,price_max:70000,reason:'가벼움',search_url:'https://search.shopping.naver.com/search/all?query=a'}],tips:[],total_min:50000,total_max:70000,budget:80000,over_budget:false}};});await submitForm(h,f);
  assert.deepEqual(plain(context.calls[0]),{path:'/api/equipment/recommend',body:{message:'가벼운 라켓을 찾습니다.',sport:'BADMINTON',level:'BEGINNER',budget:80000}});
  const dialogue=context.document.querySelector('#equipment-dialogue').innerHTML;assert.match(dialogue,/Gemini 추천/);assert.match(dialogue,/가벼운 &lt;라켓&gt;/);assert.match(dialogue,/5~7만원/);assert.match(dialogue,/예산 8만원/);assert.equal(f.controls.message.value,'');
});
test('admin product create and edit forms preserve types, demo link rules and endpoint contracts',async()=>{
  const h=app(),{u,context,listeners}=h;u.S.adminProducts=[realProduct,demoProduct];u.productForm(1);assert.equal(context.captured.state.productId,1);assert.match(context.captured.html,/name="stock" type="number"[^>]*max="100000"/);assert.match(context.captured.html,/maxlength="1000"/);u.productForm(2);assert.match(context.captured.html,/name="affiliate_url"[^>]*disabled/);
  const f=manualMoveForm('');f.dataset.form='admin-product';f.controls=Object.fromEntries(Object.entries({name:'새 상품',sport:'FUTSAL',level:'ALL',price:'70000',stock:'5',description:'설명',merchant:'판매처',affiliate_url:'https://example.test/item',active:'on',demo:'on'}).map(([name,value])=>[name,{name,value}]));const demoToggle={checked:true,matches:s=>s==='[data-form="admin-product"] [name="demo"]',closest:()=>f};for(const listener of listeners.change)listener({target:demoToggle});assert.equal(f.controls.affiliate_url.disabled,true);assert.equal(f.controls.affiliate_url.value,'');setApi(context,async(path,body)=>{context.calls.push({path,body});return {id:2};});await submitForm(h,f);assert.deepEqual(plain(context.calls.at(-1)),{path:'/api/admin/products/2',body:{name:'새 상품',sport:'FUTSAL',level:'ALL',price:70000,stock:5,description:'설명',merchant:'판매처',affiliate_url:'',active:true,demo:true}});
  u.productForm();f.controls.demo.value='';f.controls.demo.disabled=true;f.controls.affiliate_url.disabled=false;f.controls.affiliate_url.value='https://example.test/item';await submitForm(h,f);assert.equal(context.calls.at(-1).path,'/api/admin/products');assert.equal(context.calls.at(-1).body.demo,false);
});

test('administrator dashboard loads products and review metadata while AI review remains manual and configuration-aware',async()=>{
  const h=app(),{u,context}=h;u.S.boot.me.platform_admin=true;const calls=[];setApi(context,async(path,body)=>{calls.push({path,body});if(path==='/api/admin')return {reports:[{id:7,target_type:'POST',target_id:3,reason:'광고 신고',status:'OPEN',created_at:'2026-11-18T12:00:00'}],posts:[],clubs:[],users:[],audit:[]};if(path==='/api/admin/products')return {products:[demoProduct],geminiConfigured:false};if(path==='/api/admin/report-reviews')return {reviews:[{report_id:7,category:'AD_SPAM',summary:'광고 링크 <확인>',method:'RULES',model:'',reviewed_at:'2026-11-18T12:01:00'}],geminiConfigured:false};return {};});const html=await u.adminPage();assert.deepEqual(calls.map(c=>c.path).sort(),['/api/admin','/api/admin/products','/api/admin/report-reviews','/api/admin/gym-operators'].sort());assert.match(html,/장비 상품 관리/);assert.match(html,/광고 · 스팸/);assert.match(html,/광고 링크 &lt;확인&gt;/);assert.match(html,/규칙 기반 검토/);assert.match(html,/AI 준비 중/);assert.match(html,/data-action="review-report"[^>]*disabled/);assert.match(html,/삭제·제재 여부는 운영자가 직접 결정/);assert.ok(calls.every(c=>c.body===undefined));
  u.S.adminGeminiConfigured=true;u.S.adminReviews=[{report_id:7,category:'OTHER',summary:'수동 확인 필요',method:'GEMINI',model:'gemini-test',error_message:'모델 응답을 받지 못했습니다.'}];const review=u.reportReviewHtml({id:7});assert.match(review,/Gemini · gemini-test/);assert.match(review,/모델 응답을 받지 못했습니다/);assert.doesNotMatch(review,/data-action="review-report"[^>]*disabled/);
});

test('requesting an AI report review never invokes delete or suspend actions and model failures stay visible',async()=>{
  const h=app(),{context}=h,calls=[];setApi(context,async(path,body)=>{calls.push({path,body});if(path.endsWith('/review'))throw new Error('Gemini 응답 오류입니다. 다시 시도해 주세요.');return {};});await clickAction(h,{action:'review-report',id:'7'});assert.deepEqual(plain(calls),[{path:'/api/admin/reports/7/review',body:{}}]);assert.match(context.document.querySelector('#report-review-error-7').textContent,/Gemini 응답 오류/);
});


test('switching a new event to futsal applies one-field defaults while keeping the capacity editable',()=>{
  const {listeners}=app(),controls={sport:{value:'FUTSAL'},courts:{value:'3'},court_capacity:{value:'4'}},f={querySelector(selector){return controls[selector.match(/"([^"]+)"/)[1]];}};const target={matches:selector=>selector==='[data-form="create-event"] [name="sport"], [data-form="create-recurrence"] [name="sport"]',closest:()=>f};for(const listener of listeners.change)listener({target});assert.equal(controls.courts.value,'1');assert.equal(controls.court_capacity.value,'10');controls.court_capacity.value='14';assert.equal(controls.court_capacity.value,'14');
});

test('next-up queue lists rest-area members in move order, is a move destination and never shows on courts',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent({sport:'FUTSAL'});u.S.round=1;
  const a=u.S.event.assignments;a.forEach((row,i)=>row.id=i+1);const five=a.find(r=>r.round_no===1&&r.user_id===5),six=a.find(r=>r.round_no===1&&r.user_id===6);
  five.resource_label='다음 투입';five.group_label='다음 투입';five.id=99;six.resource_label='다음 투입';six.group_label='다음 투입';six.id=50;
  const queue=u.nextUpPanel(),rest=u.restAssignmentsPanel(),courts=u.assignmentView();
  assert.match(queue,/data-next-up-panel/);assert.match(queue,/2명/);assert.ok(queue.indexOf('레슨 휴식')<queue.indexOf('휴식 &lt;script&gt;'));assert.doesNotMatch(queue,/<script>/);assert.match(queue,/data-action="manual-assignment" data-id="5"/);
  assert.match(rest,/0명/);assert.doesNotMatch(rest,/레슨 휴식/);assert.doesNotMatch(courts,/다음 투입/);
  u.assignmentForm(5);assert.match(context.captured.html,/value="다음 투입"/);assert.match(context.captured.html,/id="assignment-position-fields" class="profile-fields" hidden disabled/);
  const f=manualMoveForm('1번 구장','GK');f.controls.resource_label.value='다음 투입';
  setApi(context,async(path,body)=>{context.calls.push({path,body});return {ok:true};});await submitForm(h,f);
  assert.deepEqual(plain(context.calls.at(-1).body),{resource_label:'다음 투입',user_id:5,round_no:1,auto_place:true});
  u.S.event.staff=false;assert.doesNotMatch(u.nextUpPanel(),/data-action/);
});

test('court page lets staff place checked-in members by tapping, swaps two seats and auto-assigns only present members',async()=>{
  const h=app(),{u,context}=h;u.S.event=fixtures.assignedEvent({sport:'FUTSAL'});u.S.round=1;u.S.event.assignments.forEach((a,i)=>a.id=i+1);
  u.S.event.event.starts_at='2000-01-01T10:00:00';
  u.S.event.registrations.forEach(r=>{if(r.status==='CONFIRMED')r.attendance=[1,2,3,5].includes(r.user_id)?'PRESENT':'UNCHECKED';});
  u.S.event.assignments=u.S.event.assignments.filter(a=>!(a.round_no===1&&a.user_id===5));
  let page=await u.courtPage(1);
  assert.match(page,/1번 구장/);assert.match(page,/출석 · 미배정/);assert.match(page,/data-court-player="5"/);assert.match(page,/휴식 &lt;script&gt;/);assert.doesNotMatch(page,/<script>/);
  assert.match(page,/아직 출석 전/);assert.match(page,/data-action="court-present" data-id="4"/);assert.match(page,/data-action="court-drop" data-target="다음 투입"/);assert.match(page,/data-action="court-drop" data-target="1번 구장"/);
  assert.match(page,/출석자 자동 배정/);assert.doesNotMatch(page,/round-tabs/);
  const calls=[];setApi(context,async(path,body)=>{calls.push({path,body});return path==='/api/events/1'?u.S.event:{ok:true};});
  await u.courtPick(5);assert.equal(u.S.courtPick.userId,5);await u.courtDrop('1번 구장');
  assert.deepEqual(plain(calls.filter(c=>c.body)),[{path:'/api/events/1/assignments',body:{resource_label:'1번 구장',user_id:5,round_no:1,auto_place:true}}]);assert.equal(u.S.courtPick,null);
  calls.length=0;await u.courtPick(6);await u.courtPick(1);
  assert.deepEqual(plain(calls.filter(c=>c.body).map(c=>[c.body.user_id,c.body.resource_label])),[[1,'휴식 구역'],[6,'1번 구장'],[1,'휴식 구역']]);
  await assert.rejects(u.courtDrop('2번 구장'),/먼저 옮길 회원/);
  u.autoAssignmentForm(true);assert.match(context.captured.html,/오늘 출석 처리된 회원만/);assert.deepEqual(plain(context.captured.state),{presentOnly:true});
  const f=manualMoveForm('');f.dataset.form='auto-assign';f.controls={rounds:{name:'rounds',value:'1'},mode:{name:'mode',value:'BALANCED'}};setApi(context,async(path,body)=>{calls.push({path,body});return {};});await submitForm(h,f);
  assert.deepEqual(plain(calls.at(-1)),{path:'/api/events/1/assign',body:{rounds:1,mode:'BALANCED',present_only:true}});
  const ev=u.S.event;ev.staff=false;setApi(context,async()=>ev);page=await u.courtPage(1);assert.doesNotMatch(page,/data-action="court-/);assert.doesNotMatch(page,/아직 출석 전/);
});

test('event page shows a large court entry once started and a small preview link before',()=>{
  const {u}=app();const v={id:3,status:'OPEN',starts_at:'2000-01-01T10:00:00'};
  assert.match(u.courtEntryHtml(v,true),/class="court-entry" href="#\/events\/3\/court"/);assert.match(u.courtEntryHtml(v,true),/출석한 회원을 코트에/);
  assert.match(u.courtEntryHtml({...v,starts_at:'2099-01-01T10:00:00'},true),/미리 배정/);assert.equal(u.courtEntryHtml({...v,status:'CANCELLED'},true),'');
});

test('club composition shows member total and gender ratio without names and works before joining',()=>{
  const {u}=app();
  const html=u.compositionHtml({members:10,male:6,female:3,unknown:1});
  assert.match(html,/10명/);assert.match(html,/남성 6명 · 60%/);assert.match(html,/여성 3명 · 30%/);assert.match(html,/미입력 1명/);
  assert.match(u.compositionHtml({members:0,male:0,female:0}),/아직 활동 중인 멤버가 없어요/);
  u.S.boot={...u.S.boot,me:null};u.S.club={club:{id:1,sport:'BADMINTON',board_policy:'STAFF'},membership:null,staff:false,members:[],composition:{members:4,male:2,female:2,unknown:0}};
  const members=u.clubMembers();assert.match(members,/멤버 구성/);assert.match(members,/남성 2명 · 50%/);assert.match(members,/가입 후 볼 수 있어요/);
  assert.match(u.clubCard({id:1,sport:'BADMINTON',region:'서울',name:'A',member_count:5,male_count:3,female_count:2}),/남 3 · 여 2/);
});

test('club board is managed by staff: members cannot write unless staff opens it',()=>{
  const {u}=app();u.S.boot={...u.S.boot,me:{id:2}};
  const detail=(staff,policy)=>({club:{id:1,board_policy:policy},membership:{status:'ACTIVE',role:staff?'STAFF':'MEMBER'},staff,posts:[]});
  u.S.club=detail(false,'STAFF');let html=u.clubBoard();assert.doesNotMatch(html,/data-action="create-post"/);assert.match(html,/운영진이 관리해요/);
  u.S.club=detail(false,'MEMBERS');html=u.clubBoard();assert.match(html,/data-action="create-post"/);assert.doesNotMatch(html,/data-action="board-policy"/);
  u.S.club=detail(true,'STAFF');html=u.clubBoard();assert.match(html,/data-action="create-post"/);assert.match(html,/data-action="board-policy" data-policy="MEMBERS"/);
});

test('post attachments render escaped download links and the post form uploads the chosen file after saving',async()=>{
  const h=app(),{u,context}=h;
  const html=u.attachmentsHtml([{id:4,original_name:'<대진표>.pdf',size_bytes:2048},{id:5,original_name:'사진.png',size_bytes:3*1048576}]);
  assert.match(html,/href="\/api\/attachments\/4" download/);assert.match(html,/&lt;대진표&gt;\.pdf/);assert.doesNotMatch(html,/<대진표>/);
  assert.match(html,/2KB/);assert.match(html,/3\.0MB/);assert.equal(u.attachmentsHtml([]),'');
  assert.match(u.fileField(),/type="file"/);assert.match(u.fileField(),/accept="[^"]*\.pdf/);
  const calls=[];setApi(context,async(path,body,options)=>{calls.push({path,body,method:options?.method||'POST'});return {id:31};});
  vm.runInContext('upload=async(path,file)=>{apiStub.uploads.push({path,name:file.name});return {id:1};};refreshed=async message=>{apiStub.toasts.push(message);};',context);
  context.apiStub.uploads=[];context.apiStub.toasts=[];
  u.S.club={club:{id:8},staff:true};
  const f=manualMoveForm('');f.dataset.form='create-post';const file={name:'대진표.pdf',size:1200};
  f.controls={type:{name:'type',value:'GENERAL'},title:{name:'title',value:'정기전'},body:{name:'body',value:'결과'},file:{name:'file',value:file}};
  const base=f.querySelector;f.querySelector=selector=>selector==='input[type=file]'?{files:[file]}:base(selector);
  await submitForm(h,f);
  assert.deepEqual(plain(calls),[{path:'/api/clubs/8/posts',body:{type:'GENERAL',title:'정기전',body:'결과'},method:'POST'}]);
  assert.deepEqual(plain(context.apiStub.uploads),[{path:'/api/posts/31/attachments',name:'대진표.pdf'}]);
  assert.deepEqual(plain(context.apiStub.toasts),['이야기와 첨부파일을 등록했습니다.']);
  // 5MB 를 넘으면 글도 올리지 않고 바로 안내
  calls.length=0;file.size=5*1024*1024+1;await submitForm(h,f);assert.equal(calls.length,0);assert.match(f.error.textContent,/5MB/);
});
