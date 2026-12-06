package kr.clubmate.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.sql.*;
import java.time.*;
import java.util.*;

@Component
public class Db {
    private final JdbcTemplate jdbc;
    public Db(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<Map<String,Object>> all(String sql,Object...args) {
        return jdbc.query(sql,(rs,n)-> {
            Map<String,Object> row=new LinkedHashMap<>();
            var meta=rs.getMetaData();
            for(int i=1;i<=meta.getColumnCount();i++) {
                Object v=rs.getObject(i);
                if(v instanceof Timestamp t) v=t.toLocalDateTime().toString();
                else if(v instanceof java.sql.Date d) v=d.toLocalDate().toString();
                else if(v instanceof Time t) v=t.toLocalTime().toString();
                row.put(meta.getColumnLabel(i).toLowerCase(Locale.ROOT),v);
            }
            return row;
        },args);
    }
    public Map<String,Object> maybe(String sql,Object...args) { var rows=all(sql,args); return rows.isEmpty()?null:rows.getFirst(); }
    public Map<String,Object> one(String sql,Object...args) {
        var row=maybe(sql,args);
        if(row==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"요청한 정보를 찾을 수 없습니다.");
        return row;
    }
    public int update(String sql,Object...args) { return jdbc.update(sql,args); }
    public long insert(String sql,Object...args) {
        var holder=new GeneratedKeyHolder();
        jdbc.update(c->{ var p=c.prepareStatement(sql,new String[]{"id"}); for(int i=0;i<args.length;i++) p.setObject(i+1,args[i]); return p; },holder);
        return Objects.requireNonNull(holder.getKey()).longValue();
    }
    public static long id(Map<String,Object> row,String key) { Object v=row.get(key); return v==null?0:((Number)v).longValue(); }
    public static String str(Map<String,Object> row,String key) { return Objects.toString(row.get(key),""); }
    public static LocalDateTime time(Map<String,Object> row,String key) { Object v=row.get(key); return v==null?null:LocalDateTime.parse(v.toString().replace(' ','T')); }
    public static boolean flag(Map<String,Object> row,String key) { Object v=row.get(key); return Boolean.TRUE.equals(v)||(v instanceof Number n&&n.intValue()!=0); }
}
