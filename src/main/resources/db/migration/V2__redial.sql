-- 몇 번째 전화인지. 문자는 항상 1이다
alter table notification add column call_round integer not null default 1;
