#!/bin/sh
# 현재 MySQL(clubmate DB)의 테이블 구조를 database/schema.sql 로 다시 뽑습니다.
# 사용: DB_PASSWORD=비밀번호 ./database/export-schema.sh
set -e
cd "$(dirname "$0")"
USER="${DB_USERNAME:-clubmate}"; export MYSQL_PWD="${DB_PASSWORD:?DB_PASSWORD 환경 변수가 필요합니다}"
OPTS="-u$USER --skip-comments --no-tablespaces --set-gtid-purged=OFF"
{
  sed -n '1,/^SET FOREIGN_KEY_CHECKS = 0;/p' schema.sql
  echo
  mysqldump $OPTS --no-data --skip-add-drop-table --skip-set-charset --ignore-table=clubmate.flyway_schema_history clubmate 2>/dev/null \
    | grep -v '^/\*!' | sed -E 's/ AUTO_INCREMENT=[0-9]+//; s/^CREATE TABLE `/CREATE TABLE IF NOT EXISTS `/'
  echo; echo "-- 기본 데이터: 서버가 동시 처리용 잠금에 쓰는 행"
  mysqldump $OPTS --no-create-info --skip-extended-insert --insert-ignore clubmate operation_locks 2>/dev/null | grep '^INSERT'
  echo; echo "SET FOREIGN_KEY_CHECKS = 1;"
} > schema.sql.new
# 권한 경고는 숨기고, 대신 결과에 테이블이 제대로 들어갔는지 확인합니다.
[ "$(grep -c '^CREATE TABLE' schema.sql.new)" -ge 10 ] || { echo '덤프 실패: 테이블이 거의 없습니다. 접속 정보를 확인하세요.'; rm -f schema.sql.new; exit 1; }
mv schema.sql.new schema.sql
echo "database/schema.sql 을 다시 만들었습니다."
