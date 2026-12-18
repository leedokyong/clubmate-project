package kr.clubmate.controller;

import kr.clubmate.domain.BusinessLicense;
import kr.clubmate.service.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;

import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class GymController {
    private final GymService gyms; private final GymDocumentService documents;
    public GymController(GymService gyms,GymDocumentService documents){this.gyms=gyms;this.documents=documents;}
    // 누구나 보는 체육관 목록 · 상세
    @GetMapping("/gyms") List<Map<String,Object>> list(@RequestParam(required=false) String region,@RequestParam(required=false) String sport){return gyms.list(region,sport);}
    @GetMapping("/gyms/{id}") Map<String,Object> detail(@PathVariable long id){return gyms.detail(id);}
    // 회원: 대관 신청 · 내 신청 · 취소
    @PostMapping("/gyms/{id}/rentals") Map<String,Object> rent(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.requestRental(id,body);}
    @GetMapping("/gym-rentals/mine") List<Map<String,Object>> mine(){return gyms.myRentals();}
    @DeleteMapping("/gym-rentals/{id}") Map<String,Object> cancel(@PathVariable long id){return gyms.cancel(id);}
    // 체육관 운영자: 사업자 신청 → (승인 후) 체육관 · 대여료 등록, 대관 승인/거절
    @GetMapping("/gym-operator") Map<String,Object> operator(){return gyms.operatorHome();}
    @PostMapping("/gym-operator/apply") Map<String,Object> apply(@RequestBody Map<String,Object> body){return gyms.apply(body);}
    // 사업자등록증 업로드(multipart) · 보기/다운로드
    @PostMapping(value="/gym-operator/license",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String,Object> uploadLicense(@RequestParam("file") MultipartFile file){return documents.upload(file);}
    @GetMapping("/gym-operators/{id}/license")
    ResponseEntity<Resource> license(@PathVariable long id,@RequestParam(defaultValue="false") boolean download){
        BusinessLicense file=documents.download(id);
        // 기본은 브라우저에서 바로 보기(inline), ?download=true 면 원래 파일 이름으로 내려받기(attachment)
        ContentDisposition disposition=(download?ContentDisposition.attachment():ContentDisposition.inline()).filename(file.originalName(),StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType())).contentLength(file.size())
                .header(HttpHeaders.CONTENT_DISPOSITION,disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL,"private, no-store")
                .body(new FileSystemResource(file.path()));
    }
    @PostMapping("/gym-operator/gyms") Map<String,Object> create(@RequestBody Map<String,Object> body){return gyms.saveGym(null,body);}
    @PutMapping("/gym-operator/gyms/{id}") Map<String,Object> update(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.saveGym(id,body);}
    @PutMapping("/gym-operator/rentals/{id}") Map<String,Object> decide(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.decide(id,body);}
    // 전체 관리자: 운영자 승인 · 반려 · 정지
    @GetMapping("/admin/gym-operators") List<Map<String,Object>> applications(){return gyms.applications();}
    @PutMapping("/admin/gym-operators/{id}") Map<String,Object> review(@PathVariable long id,@RequestBody Map<String,Object> body){return gyms.review(id,body);}
}
