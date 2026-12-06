package db.migration;

import kr.clubmate.common.*;

import kr.clubmate.common.Names;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import java.sql.*;
import java.util.*;

/** Keeps identities/relations intact while cleaning only colliding display names. */
public class V5__global_unique_names extends BaseJavaMigration {
    @Override public boolean canExecuteInTransaction(){return false;}
    @Override public Integer getChecksum(){return 2026111701;}
    @Override public void migrate(Context context)throws Exception {
        Connection connection=context.getConnection();
        try(Statement sql=connection.createStatement();ResultSet duplicates=sql.executeQuery("SELECT LOWER(TRIM(email)) FROM app_users GROUP BY LOWER(TRIM(email)) HAVING COUNT(*)>1")){
            if(duplicates.next())throw new IllegalStateException("정규화 기준으로 중복된 기존 이메일이 있습니다. 이메일은 자동 변경하지 않습니다. 운영자가 계정 소유를 확인한 뒤 마이그레이션을 다시 실행해 주세요.");
        }
        normalizeAndDeduplicate(connection,"app_users",60);
        normalizeAndDeduplicate(connection,"clubs",100);
        generatedUnique(connection,"app_users","nickname_key","name",120,"ux_app_users_nickname_key");
        generatedUnique(connection,"clubs","club_name_key","name",200,"ux_clubs_name_key");
        generatedUnique(connection,"app_users","email_key","email",380,"ux_app_users_email_key");
        try(PreparedStatement exists=connection.prepareStatement("SELECT lock_key FROM operation_locks WHERE lock_key='GLOBAL_NAMES'");ResultSet rows=exists.executeQuery()){
            if(!rows.next())try(Statement sql=connection.createStatement()){sql.executeUpdate("INSERT INTO operation_locks(lock_key) VALUES('GLOBAL_NAMES')");}
        }
    }
    private void normalizeAndDeduplicate(Connection connection,String table,int max)throws SQLException {
        List<Row> rows=new ArrayList<>();
        try(Statement sql=connection.createStatement();ResultSet result=sql.executeQuery("SELECT id,name FROM "+table+" ORDER BY id")){
            while(result.next())rows.add(new Row(result.getLong(1),Names.truncate(Names.normalizeName(result.getString(2)),max)));
        }
        // Normalize all rows first so later legacy spellings also reserve their canonical names.
        try(PreparedStatement update=connection.prepareStatement("UPDATE "+table+" SET name=? WHERE id=?")){
            for(Row row:rows){update.setString(1,row.name());update.setLong(2,row.id());update.executeUpdate();}
        }
        for(Row row:rows){
            if(!exists(connection,table,row.name(),row.id(),true))continue;
            for(int suffix=2;suffix<Integer.MAX_VALUE;suffix++){
                String candidate=Names.withSuffix(row.name(),suffix,max);
                if(exists(connection,table,candidate,row.id(),false))continue;
                try(PreparedStatement update=connection.prepareStatement("UPDATE "+table+" SET name=? WHERE id=?")){update.setString(1,candidate);update.setLong(2,row.id());update.executeUpdate();}break;
            }
        }
    }
    private boolean exists(Connection connection,String table,String name,long ownId,boolean earlier)throws SQLException {
        // Comparison is performed by the existing column's actual database collation.
        try(PreparedStatement query=connection.prepareStatement("SELECT id FROM "+table+" WHERE LOWER(TRIM(name))=LOWER(TRIM(?)) AND id"+(earlier?"<":"<>")+"? LIMIT 1")){
            query.setString(1,name);query.setLong(2,ownId);try(ResultSet row=query.executeQuery()){return row.next();}
        }
    }
    private void generatedUnique(Connection connection,String table,String key,String source,int length,String index)throws SQLException {
        boolean mysql=connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql");
        String collation="";
        if(mysql)try(PreparedStatement query=connection.prepareStatement("SELECT CHARACTER_SET_NAME,COLLATION_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND COLUMN_NAME=?")){
            query.setString(1,table);query.setString(2,source);try(ResultSet row=query.executeQuery()){
                if(row.next()){String charset=row.getString(1),collationName=row.getString(2);if(charset!=null&&collationName!=null&&charset.matches("[A-Za-z0-9_]+")&&collationName.matches("[A-Za-z0-9_]+"))collation=" CHARACTER SET "+charset+" COLLATE "+collationName;}
            }
        }
        if(!hasColumn(connection,table,key))try(Statement sql=connection.createStatement()){sql.execute("ALTER TABLE "+table+" ADD COLUMN "+key+" VARCHAR("+length+")"+collation+" GENERATED ALWAYS AS (LOWER(TRIM("+source+")))"+(mysql?" STORED":""));}
        if(!hasIndex(connection,table,index))try(Statement sql=connection.createStatement()){sql.execute("CREATE UNIQUE INDEX "+index+" ON "+table+"("+key+")");}
    }
    private boolean hasColumn(Connection connection,String table,String key)throws SQLException {
        try(Statement sql=connection.createStatement();ResultSet rows=sql.executeQuery("SELECT * FROM "+table+" WHERE 1=0")){ResultSetMetaData columns=rows.getMetaData();for(int i=1;i<=columns.getColumnCount();i++)if(key.equalsIgnoreCase(columns.getColumnName(i)))return true;return false;}
    }
    private boolean hasIndex(Connection connection,String table,String name)throws SQLException {
        for(String spelling:List.of(table,table.toUpperCase(Locale.ROOT)))try(ResultSet indexes=connection.getMetaData().getIndexInfo(connection.getCatalog(),null,spelling,false,false)){
            while(indexes.next())if(name.equalsIgnoreCase(indexes.getString("INDEX_NAME")))return true;
        }return false;
    }
    private record Row(long id,String name){}
}
