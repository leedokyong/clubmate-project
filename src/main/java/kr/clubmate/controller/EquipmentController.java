package kr.clubmate.controller;

import kr.clubmate.service.*;
import kr.clubmate.ai.*;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.Map;


//운동 장비 추천
@RestController
@RequestMapping("/api")
public class EquipmentController {
    private final EquipmentService service;
    private final AiRequestBudget budget = new AiRequestBudget();
    public EquipmentController(EquipmentService service) { this.service=service; }
    @GetMapping("/equipment") public Map<String,Object> catalog(@RequestParam(required=false) String sport,@RequestParam(required=false) Long budget) { return service.catalog(sport,budget); }
    @PostMapping("/equipment/recommend") public Map<String,Object> recommend(@RequestBody Map<String,Object> body,HttpServletRequest request) { budget.check(request.getRemoteAddr());return service.recommend(body); }
    @GetMapping("/admin/products") public Map<String,Object> products() { return service.adminProducts(); }
    @PostMapping("/admin/products") public Map<String,Object> create(@RequestBody Map<String,Object> body) { return service.save(null,body); }
    @PutMapping("/admin/products/{id}") public Map<String,Object> update(@PathVariable long id,@RequestBody Map<String,Object> body) { return service.save(id,body); }
}
