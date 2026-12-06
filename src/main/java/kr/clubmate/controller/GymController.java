package kr.clubmate.controller;

import kr.clubmate.service.*;

import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class GymController {
    private final GymService gyms;
    public GymController(GymService gyms){this.gyms=gyms;}
    // 누구나 보는 체육관 목록 · 상세
    @GetMapping("/gyms") List<Map<String,Object>> list(@RequestParam(required=false) String region,@RequestParam(required=false) String sport){return gyms.list(region,sport);}
    @GetMapping("/gyms/{id}") Map<String,Object> detail(@PathVariable long id){return gyms.detail(id);}
    // 회원: 대관 신청 · 내 신청 · 취소
    @PostMapping("/gyms/{id}/rentals") Map<String,Object> rent(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.requestRental(id,body);}
    @GetMapping("/gym-rentals/mine") List<Map<String,Object>> mine(){return gyms.myRentals();}
    @PostMapping("/gym-rentals/{id}/cancel") Map<String,Object> cancel(@PathVariable long id){return gyms.cancel(id);}
    // 체육관 운영자: 사업자 신청 → (승인 후) 체육관 · 대여료 등록, 대관 승인/거절
    @GetMapping("/gym-operator") Map<String,Object> operator(){return gyms.operatorHome();}
    @PostMapping("/gym-operator/apply") Map<String,Object> apply(@RequestBody Map<String,Object> body){return gyms.apply(body);}
    @PostMapping("/gym-operator/gyms") Map<String,Object> create(@RequestBody Map<String,Object> body){return gyms.saveGym(null,body);}
    @PostMapping("/gym-operator/gyms/{id}") Map<String,Object> update(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.saveGym(id,body);}
    @PostMapping("/gym-operator/rentals/{id}") Map<String,Object> decide(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.decide(id,body);}
    // 전체 관리자: 운영자 승인 · 반려 · 정지
    @GetMapping("/admin/gym-operators") List<Map<String,Object>> applications(){return gyms.applications();}
    @PostMapping("/admin/gym-operators/{id}") Map<String,Object> review(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.review(id,body);}
}
