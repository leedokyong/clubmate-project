package kr.clubmate.common;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.ConcurrencyFailureException;
import java.util.*;

@RestControllerAdvice
public class ApiErrors {
    @ExceptionHandler(Names.Taken.class)
    ResponseEntity<Map<String,String>> nameTaken(Names.Taken e) { return ResponseEntity.status(409).body(Map.of("code",e.code(),"message",Objects.toString(e.getReason(),"이미 사용 중인 이름입니다."))); }
    @ExceptionHandler(ConcurrencyFailureException.class)
    ResponseEntity<Map<String,Object>> concurrent(ConcurrencyFailureException e) {
        return ResponseEntity.status(409).body(Map.of("code","CONCURRENT_MODIFICATION","retryable",true,"message","다른 요청이 먼저 처리되고 있습니다. 최신 상태를 확인한 뒤 다시 시도해 주세요."));
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String,String>> rule(ResponseStatusException e) { return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",Objects.toString(e.getReason(),"요청을 처리할 수 없습니다."))); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String,String>> conflict(DataIntegrityViolationException e) {
        String type=Names.constraintType(e);
        if(type!=null)return ResponseEntity.status(409).body(Map.of("code",Names.code(type),"message",Names.takenMessage(type)));
        return ResponseEntity.status(409).body(Map.of("message","이미 처리된 요청이거나 저장 조건에 맞지 않습니다. 화면을 새로고침해 주세요."));
    }
    @ExceptionHandler({IllegalArgumentException.class,org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<Map<String,String>> invalid(Exception e) { return ResponseEntity.badRequest().body(Map.of("message","입력한 값과 날짜 형식을 확인해 주세요.")); }
}
