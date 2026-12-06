package kr.clubmate.controller;

import kr.clubmate.service.*;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class MatchController {
    private final MatchService service;
    public MatchController(MatchService service) { this.service = service; }

    @GetMapping("/profile")
    public Map<String, Object> profile() { return service.profile(); }

    @PostMapping("/profile")
    public Map<String, Object> updateProfile(@RequestBody Map<String, Object> body) {
        service.updateProfile(body); return Map.of();
    }

    @PostMapping("/profile/sports")
    public Map<String, Object> updateSport(@RequestBody Map<String, Object> body) {
        service.updateSport(body); return Map.of();
    }

    @PostMapping("/clubs/{id}/members/{userId}/skill")
    public Map<String, Object> updateGrade(@PathVariable long id, @PathVariable long userId, @RequestBody Map<String, Object> body) {
        service.updateOfficialGrade(id, userId, body); return Map.of();
    }

    @PostMapping("/events/{id}/assign")
    public Map<String, Object> generate(@PathVariable long id, @RequestBody Map<String, Object> body) {
        return service.generate(id, body);
    }

    @PostMapping("/events/{id}/assignments")
    public Map<String, Object> adjust(@PathVariable long id, @RequestBody Map<String, Object> body) {
        service.adjust(id, body); return Map.of();
    }
}
