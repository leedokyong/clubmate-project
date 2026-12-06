'use strict';
// Legacy unrelated values are intentional: the UI must hide and discard them.
const sports = [
  {sport:'BADMINTON',grade:'A',primary_position:'GK',secondary_position:'MF'},
  {sport:'TENNIS',grade:'B',primary_position:'FW',secondary_position:'DF'},
  {sport:'FUTSAL',grade:'C',primary_position:'GK',secondary_position:'MF'},
  {sport:'RUNNING',grade:'D',primary_position:'FW',secondary_position:'DF'},
  {sport:'BASKETBALL',grade:'E',primary_position:'GK',secondary_position:'MF'},
  {sport:'VOLLEYBALL',grade:'A',primary_position:'FW',secondary_position:'DF'},
  {sport:'OTHER',grade:'B',primary_position:'GK',secondary_position:'MF'}
];
const user = {id:1,name:'테스트 회원',email:'member@example.test',region:'서울',bio:'운동을 함께해요',platform_admin:false};
const member = {user_id:2,user_name:'이름 <script>',role:'MEMBER',status:'ACTIVE',skill_grade:'A',primary_position:'GK',secondary_position:'MF'};
const profile = {user,sports,memberships:[{club_id:1,club_name:'운동 클럽',sport:'FUTSAL',status:'ACTIVE',role:'MEMBER',skill_grade:'B',joined_at:'2026-11-16T09:00:00'}],history:[{club_id:1,club_name:'운동 클럽',sport:'FUTSAL',status:'ACTIVE',role:'MEMBER',joined_at:'2026-11-16T09:00:00'}],attendance:[],stats:{clubs:1,attended:0,noShows:0}};
function event(sport){return {event:{id:1,club_id:1,title:'정기 운동',sport,status:'OPEN',starts_at:'2099-12-01T20:00:00',ends_at:'2099-12-01T22:00:00',cancel_until:'2099-12-01T14:00:00',promotion_until:'2099-12-01T18:00:00',fee:0,lesson_fee:0,capacity:20,courts:2,court_capacity:sport==='FUTSAL'?10:4,location:'서울 체육관'},registrations:[],assignments:[],mine:null,staff:true};}
const eventStart='2030-06-18T20:00:00';
function timedEvent({id=1,status='OPEN',starts_at=eventStart,staff=true}={}){const detail=event('BADMINTON');detail.event={...detail.event,id,status,starts_at,ends_at:'2030-06-18T22:00:00'};detail.staff=staff;return detail;}
function assignedEvent({sport='BADMINTON',status='OPEN',staff=true}={}){
  const detail=event(sport);detail.event={...detail.event,status,courts:3};detail.staff=staff;
  const people=[[1,'경기 하나'],[2,'경기 둘'],[3,'경기 셋'],[4,'레슨 회원'],[5,'휴식 <script>'],[6,'레슨 휴식']];
  detail.registrations=people.map(([user_id,name])=>({user_id,name,status:'CONFIRMED',attendance:'UNCHECKED',lesson:[4,6].includes(user_id),amount:0,payment_status:'UNPAID'}));
  detail.registrations.push({user_id:7,name:'대기 회원',status:'WAITLIST',attendance:'UNCHECKED',lesson:false},{user_id:8,name:'취소 회원',status:'CANCELLED',attendance:'UNCHECKED',lesson:false});
  const court=n=>`${n}번 ${sport==='FUTSAL'?'구장':'코트'}`;
  const place=(round_no,user_id,category,resource_label,side='')=>({round_no,user_id,category,resource_label,side,group_label:category==='GAME'?'경기':category==='LESSON'?'레슨':'휴식',position:sport==='FUTSAL'&&category==='GAME'?(user_id===1?'GK':'MF'):'',name:people.find(([id])=>id===user_id)[1]});
  detail.assignments=[place(1,1,'GAME',court(1),'A'),place(1,2,'GAME',court(1),'A'),place(1,3,'GAME',court(1),'B'),place(1,4,'LESSON',court(2)),place(1,5,'REST','휴식 구역'),place(1,6,'REST','휴식 구역'),place(2,1,'REST','휴식 구역'),place(2,2,'GAME',court(1),'A'),place(2,3,'GAME',court(1),'B'),place(2,4,'REST','휴식 구역'),place(2,5,'GAME',court(1),'B'),place(2,6,'LESSON',court(2))];
  return detail;
}
module.exports = {sports,user,member,profile,event,eventStart,timedEvent,assignedEvent};
