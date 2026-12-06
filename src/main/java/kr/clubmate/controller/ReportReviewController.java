package kr.clubmate.controller;

import kr.clubmate.service.*;
import kr.clubmate.domain.*;
import kr.clubmate.ai.*;

import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class ReportReviewController {
    private final ReportReviewService service; private final Access access; private final AiRequestBudget budget=new AiRequestBudget();
    public ReportReviewController(ReportReviewService service,Access access){this.service=service;this.access=access;}
    @GetMapping("/report-reviews") public Map<String,Object> list(){return service.list();}
    @PostMapping("/reports/{id}/review") public Map<String,Object> review(@PathVariable long id){Actor actor=access.current();Access.forbidden(actor.platformAdmin(),"전체 관리자만 이용할 수 있습니다.");budget.check(Long.toString(actor.id()));return service.review(id);}
}
