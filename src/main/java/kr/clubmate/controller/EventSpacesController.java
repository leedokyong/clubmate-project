package kr.clubmate.controller;

import kr.clubmate.service.*;

import org.springframework.web.bind.annotation.*;
import java.util.Map;
// 운동 코트
@RestController
@RequestMapping("/api/events/{id}/spaces")
public class EventSpacesController {
    private final EventSpacesService service;
    public EventSpacesController(EventSpacesService service) { this.service = service; }
    @GetMapping public Map<String, Object> get(@PathVariable long id) { return service.get(id); }
    @PutMapping public Map<String, Object> update(@PathVariable long id, @RequestBody Map<String, Object> body) { return service.update(id, body); }
}
