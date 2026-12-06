package kr.clubmate.common;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** One canonical spelling for writes; database-generated keys decide collation equality. */
public final class Names {
    private static final Pattern SPACE=Pattern.compile("[\\p{javaWhitespace}\\p{Z}]+");
    private Names() {}
    public static String normalizeName(Object value) {
        return SPACE.matcher(Normalizer.normalize(Objects.toString(value,""),Normalizer.Form.NFKC)).replaceAll(" ").strip();
    }
    public static String normalizeEmail(Object value) { return Objects.toString(value,"").strip().toLowerCase(Locale.ROOT); }
    public static String nickname(Object value) { return validateName(value,60,"닉네임"); }
    public static String club(Object value) { return validateName(value,100,"클럽명"); }
    private static String validateName(Object value,int max,String label) {
        String normalized=normalizeName(value);
        Access.require(normalized.length()>=2 && normalized.length()<=max,label+"은 공백을 정리한 후 2~"+max+"자로 입력해 주세요.");return normalized;
    }
    public static String email(Object value) {
        String normalized=normalizeEmail(value);
        Access.require(normalized.length()>=5 && normalized.length()<=190 && normalized.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$") && normalized.codePoints().noneMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c)),"이메일 형식을 확인해 주세요.");return normalized;
    }
    public static String normalize(String type,Object value) {
        return switch(type){case "email"->email(value);case "nickname"->nickname(value);case "club"->club(value);default->throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"중복 확인 항목을 확인해 주세요.");};
    }
    /** Existing club updates acquire their club first. Never lock an existing club after this lock. */
    public static void lock(Db db) {
        if(!TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Name changes require an active transaction");
        db.one("SELECT lock_key FROM operation_locks WHERE lock_key='GLOBAL_NAMES' FOR UPDATE");
    }
    public static boolean available(Db db,String type,String normalized,Long excludeId) {
        String table,key;
        switch(type){case "email"->{table="app_users";key="email_key";}case "nickname"->{table="app_users";key="nickname_key";}case "club"->{table="clubs";key="club_name_key";}default->throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"중복 확인 항목을 확인해 주세요.");}
        String sql="SELECT id FROM "+table+" WHERE "+key+"=LOWER(TRIM(?))";
        return excludeId==null?db.maybe(sql+" LIMIT 1",normalized)==null:db.maybe(sql+" AND id<>? LIMIT 1",normalized,excludeId)==null;
    }
    public static void requireAvailable(Db db,String type,String normalized,Long excludeId) {if(!available(db,type,normalized,excludeId))throw new Taken(type);}
    public static String availableMessage(String type){return "사용할 수 있는 "+label(type)+"입니다.";}
    private static String label(String type){return switch(type){case "email"->"이메일";case "nickname"->"닉네임";case "club"->"클럽명";default->"값";};}
    public static String takenMessage(String type){return "이미 사용 중인 "+label(type)+"입니다.";}
    public static String code(String type){return switch(type){case "email"->"EMAIL_TAKEN";case "nickname"->"NICKNAME_TAKEN";case "club"->"CLUB_NAME_TAKEN";default->throw new IllegalArgumentException("Unknown name type");};}
    public static String uniqueNickname(Db db,Object preferred) {
        String base=truncate(normalizeName(preferred),60);if(base.length()<2)base="새 운동친구";
        for(int suffix=1;suffix<Integer.MAX_VALUE;suffix++){
            String candidate=suffix==1?base:withSuffix(base,suffix,60);
            if(available(db,"nickname",candidate,null))return candidate;
        }throw new IllegalStateException("사용 가능한 닉네임을 만들 수 없습니다.");
    }
    public static String withSuffix(String base,int suffix,int max){String end=" ("+suffix+")";return truncate(base,max-end.length()).stripTrailing()+end;}
    public static String truncate(String value,int max){if(value.length()<=max)return value;int end=max;if(end>0 && Character.isHighSurrogate(value.charAt(end-1)))end--;return value.substring(0,end);}
    public static String constraintType(Throwable error) {
        for(Throwable current=error;current!=null;current=current.getCause()){
            String message=Objects.toString(current.getMessage(),"").toLowerCase(Locale.ROOT);
            if(message.contains("nickname_key"))return "nickname";
            if(message.contains("club_name_key"))return "club";
            if(message.contains("email_key") || message.contains("app_users.email") || message.replaceAll("\\s+","").contains("app_users(email") || message.contains("for key 'email'"))return "email";
        }return null;
    }
    public static final class Taken extends ResponseStatusException {
        private final String type;
        public Taken(String type){super(HttpStatus.CONFLICT,takenMessage(type));this.type=type;}
        public String code(){return Names.code(type);}
    }
}
