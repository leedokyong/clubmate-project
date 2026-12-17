package kr.clubmate.controller;

import kr.clubmate.dto.ClubRequest;
import kr.clubmate.service.ClubService;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/**
 * 클럽 API. 컨트롤러는 주소(URL)와 JSON 입출력만 맡고, 규칙 · SQL은 {@link ClubService}가 처리합니다.
 * 조회는 GET, 새로 만들기는 POST, 고치기는 PUT, 지우기 · 탈퇴는 DELETE 를 씁니다.
 */
@RestController
@RequestMapping("/api")
public class ClubController {
    private final ClubService clubs;
    public ClubController(ClubService clubs) { this.clubs=clubs; }

    @GetMapping("/bootstrap") public Map<String,Object> bootstrap() { return clubs.bootstrap(); }
    @GetMapping("/clubs") public List<Map<String,Object>> list(@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="") String sport,@RequestParam(defaultValue="") String region) { return clubs.clubs(search,sport,region); }
    @GetMapping("/clubs/{id}") public Map<String,Object> detail(@PathVariable long id) { return clubs.club(id); }
    @PostMapping("/clubs") public Map<String,Object> create(@Valid @RequestBody ClubRequest body) { return clubs.create(body); }
    @PutMapping("/clubs/{id}") public Map<String,Object> update(@PathVariable long id,@RequestBody Map<String,Object> body) { return clubs.settings(id,body); }
    @DeleteMapping("/clubs/{id}") public Map<String,Object> delete(@PathVariable long id,@RequestBody Map<String,Object> body) { return clubs.deleteClub(id,body); }
    @PutMapping("/clubs/{id}/board-policy") public Map<String,Object> boardPolicy(@PathVariable long id,@RequestBody Map<String,Object> body) { return clubs.boardPolicy(id,body); }

    @PostMapping("/clubs/{id}/join") public Map<String,Object> join(@PathVariable long id,@RequestBody Map<String,Object> body) { return clubs.join(id,body); }
    @DeleteMapping("/clubs/{id}/membership") public Map<String,Object> leave(@PathVariable long id) { return clubs.leave(id); }
    @PutMapping("/clubs/{id}/members/{userId}") public Map<String,Object> member(@PathVariable long id,@PathVariable long userId,@RequestBody Map<String,Object> body) { return clubs.memberAction(id,userId,body); }

    @GetMapping("/clubs/{id}/transfers") public List<Map<String,Object>> transfers(@PathVariable long id) { return clubs.transfers(id); }
    @PostMapping("/clubs/{id}/transfers") public Map<String,Object> transfer(@PathVariable long id,@RequestBody Map<String,Object> body) { return clubs.transfer(id,body); }
    @PutMapping("/clubs/{id}/transfers/{requestId}") public Map<String,Object> answerTransfer(@PathVariable long id,@PathVariable long requestId,@RequestBody Map<String,Object> body) { return clubs.acceptTransfer(id,requestId,body); }

    @GetMapping("/clubs/{id}/audit") public List<Map<String,Object>> audit(@PathVariable long id) { return clubs.audit(id); }
}
