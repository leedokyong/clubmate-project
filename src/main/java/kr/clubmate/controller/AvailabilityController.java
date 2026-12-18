package kr.clubmate.controller;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.web.bind.annotation.*;
import java.util.Map;

//중복확인
@RestController
@RequestMapping("/api")
public class AvailabilityController {
    private final Db db;private final Access access;
    public AvailabilityController(Db db,Access access){this.db=db;this.access=access;}
    @GetMapping("/availability")
    public Map<String,Object> availability(@RequestParam String type,@RequestParam(defaultValue="") String value,@RequestParam(required=false) Long excludeId){
        String normalized=Names.normalize(type,value);
        if(excludeId!=null){
            Access.require(excludeId>0,"수정 대상을 확인해 주세요.");
            switch(type){
                case "nickname" -> Access.forbidden(access.current().id()==excludeId,"본인의 닉네임만 제외하고 확인할 수 있습니다.");
                case "club" -> access.owner(excludeId,access.current());
                case "email" -> throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"이메일 중복 확인에는 수정 대상 제외를 사용할 수 없습니다.");
                default -> throw new IllegalArgumentException("Unknown availability type");
            }
        }
        boolean available=Names.available(db,type,normalized,excludeId);
        return Map.of("available",available,"normalized",normalized,"message",available?Names.availableMessage(type):Names.takenMessage(type));
    }
}
