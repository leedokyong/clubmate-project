package kr.clubmate.common;

import kr.clubmate.service.*;

import java.util.*;

public final class Input {
    private Input() {}
    public static String text(Map<String,Object> body,String key,int min,int max) {
        String value=Objects.toString(body.get(key),"").trim();
        Access.require(value.length()>=min&&value.length()<=max,key+" 항목은 "+min+"~"+max+"자로 입력해 주세요."); return value;
    }
    public static String choice(Map<String,Object> body,String key,String defaultValue,String... allowed) {
        String value=Objects.toString(body.getOrDefault(key,defaultValue),defaultValue);
        Access.require(Arrays.asList(allowed).contains(value),key+" 값이 올바르지 않습니다."); return value;
    }
    public static long number(Map<String,Object> body,String key) {
        try { return Long.parseLong(Objects.toString(body.get(key),"")); }
        catch(NumberFormatException e) { throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,key+" 값을 확인해 주세요."); }
    }
    /** @Valid 로 형식 검사를 마친 DTO 값을 다듬습니다: null 은 빈 문자열, 앞뒤 공백 제거. */
    public static String clean(String value) { return value==null?"":value.trim(); }
    /** 값이 비어 있으면 기본값을 씁니다. */
    public static String or(String value,String defaultValue) { return value==null||value.isBlank()?defaultValue:value; }
    public static String sport(Map<String,Object> body) { return choice(body,"sport","BADMINTON","BADMINTON","FUTSAL","TENNIS","BASKETBALL","RUNNING","VOLLEYBALL","OTHER"); }
}
