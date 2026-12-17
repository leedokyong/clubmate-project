package kr.clubmate.controller;

import kr.clubmate.dto.ReportRequest;
import kr.clubmate.service.*;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** 신고 · 전체 관리자 · 알림 API. */
@RestController
@RequestMapping("/api")
public class AdminController {
    private final AdminService admin; private final Activity activity; private final Access access;
    public AdminController(AdminService admin,Activity activity,Access access) { this.admin=admin;this.activity=activity;this.access=access; }

    @PostMapping("/reports") public Map<String,Object> report(@Valid @RequestBody ReportRequest body) { return admin.report(body); }
    @GetMapping("/admin") public Map<String,Object> dashboard() { return admin.admin(); }
    @PostMapping("/admin/action") public Map<String,Object> action(@RequestBody Map<String,Object> body) { return admin.adminAction(body); }

    @GetMapping("/notifications") public List<Map<String,Object>> notifications() { return activity.list(access.current().id()); }
    @PutMapping("/notifications/read") public Map<String,Object> readAll() { activity.markAllRead(access.current().id());return Map.of("ok",true); }
}
