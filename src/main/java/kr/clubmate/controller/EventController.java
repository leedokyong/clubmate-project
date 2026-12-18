package kr.clubmate.controller;

import kr.clubmate.service.*;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.YearMonth;
import java.time.Clock;
import java.util.*;
// 운동 관련된 모든 요청
@RestController
@RequestMapping("/api")
public class EventController {
    private final EventService events;
    private final FinanceExport export;
    private final Clock clock;
    public EventController(EventService events, FinanceExport export, Clock clock) { this.events=events;this.export=export;this.clock=clock; }
    @GetMapping("/events") public Object list(@RequestParam(required=false) Long clubId) { return events.list(clubId); }
    @GetMapping("/events/{id}") public Object detail(@PathVariable long id) { return events.detail(id); }
    @PostMapping("/clubs/{id}/events") public Object create(@PathVariable long id,@RequestBody Map<String,Object> input) { return events.create(id,input); }
    @PutMapping("/events/{id}") public Object update(@PathVariable long id,@RequestBody Map<String,Object> input) { events.update(id,input);return Map.of("ok",true); }
    @PostMapping("/events/{id}/join") public Object join(@PathVariable long id,@RequestBody Map<String,Object> input) { return events.join(id,input); }
    @DeleteMapping("/events/{id}/join") public Object cancel(@PathVariable long id) { events.cancel(id);return Map.of("ok",true); }
    @PostMapping("/events/{id}/report-payment") public Object report(@PathVariable long id,@RequestBody Map<String,Object> input) { events.reportPayment(id,input);return Map.of("ok",true); }
    @PutMapping("/events/{id}/registrations/{userId}") public Object registration(@PathVariable long id,@PathVariable long userId,@RequestBody Map<String,Object> input) { events.registrationAction(id,userId,input);return Map.of("ok",true); }
    @PostMapping("/events/{id}/attendance/bulk") public Object bulkAttendance(@PathVariable long id,@RequestBody Map<String,Object> input) { return events.bulkAttendance(id,input); }
    @PostMapping("/events/{id}/close") public Object close(@PathVariable long id,@RequestBody Map<String,Object> input) { events.close(id,input);return Map.of("ok",true); }
    @GetMapping("/clubs/{id}/recurrences") public Object recurrences(@PathVariable long id) { return events.recurrences(id); }
    @PostMapping("/clubs/{id}/recurrences") public Object recurrence(@PathVariable long id,@RequestBody Map<String,Object> input) { return events.createRecurrence(id,input); }
    @PutMapping("/clubs/{id}/recurrences/{ruleId}") public Object toggle(@PathVariable long id,@PathVariable long ruleId,@RequestBody Map<String,Object> input) { events.toggleRecurrence(id,ruleId,input);return Map.of("ok",true); }
    @GetMapping("/clubs/{id}/finance") public Object finance(@PathVariable long id,@RequestParam(required=false) String month,@RequestParam(defaultValue="payment") String basis) { return events.finance(id,month==null?YearMonth.now(clock).toString():month,basis); }
    // 엑셀 형식 바이트로 서비스를 만들어줌
    @GetMapping("/clubs/{id}/finance.xlsx") public ResponseEntity<byte[]> financeExcel(@PathVariable long id,@RequestParam(required=false) String month,@RequestParam(defaultValue="payment") String basis) {
        String selected=month==null?YearMonth.now(clock).toString():month;
        byte[] bytes=export.workbook(events.finance(id,selected,basis));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"clubmate-"+selected+"-"+basis+".xlsx\"").header(HttpHeaders.CACHE_CONTROL,"no-store").body(bytes);
    }
}
