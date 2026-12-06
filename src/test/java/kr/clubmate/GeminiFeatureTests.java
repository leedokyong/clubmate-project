package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;
import kr.clubmate.ai.*;

import org.junit.jupiter.api.*;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Fake provider responses only; prices, inventory and review persistence use a real test database. */
class GeminiFeatureTests {
    TestDatabases database; Db db; DataSourceTransactionManager transactions;
    FakeGateway gemini; EquipmentService equipment; ReportReviewService reports;
    long admin,member; Clock clock=Clock.system(ZoneId.of("Asia/Seoul"));
    @BeforeEach void setup(){
        database=TestDatabases.open();db=database.db();transactions=new DataSourceTransactionManager(database.dataSource());
        admin=db.insert("INSERT INTO app_users(name,email,password_hash,platform_admin) VALUES('AI 관리자','ai-admin@test.local','unused',TRUE)");
        member=db.insert("INSERT INTO app_users(name,email,password_hash) VALUES('장비 회원','equipment-member@test.local','unused')");
        configured(false);login(admin);
    }
    @AfterEach void close(){SecurityContextHolder.clearContext();database.close();}
    void configured(boolean enabled){
        gemini=new FakeGateway(enabled);Access access=new Access(db);Activity activity=new Activity(db,clock);
        ProxyFactory proxy=new ProxyFactory(new EquipmentService(db,access,gemini,activity,clock));proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions,new AnnotationTransactionAttributeSource()));equipment=(EquipmentService)proxy.getProxy();
        reports=new ReportReviewService(db,access,gemini,activity,clock,transactions);
    }
    void login(long user){String email=Db.str(db.one("SELECT email FROM app_users WHERE id=?",user),"email");SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(email,"",List.of()));}
    long product(String name,int price,int stock){return db.insert("INSERT INTO equipment_products(name,sport,level,price,stock,description,merchant,affiliate_url) VALUES(?,'BADMINTON','BEGINNER',?,?,'입문용 등록 라켓','테스트 스포츠','https://sports.example.test/racket')",name,price,stock);}
    Map<String,Object> request(){return Map.of("message","배드민턴 입문 장비 추천","sport","BADMINTON","budget",100000,"level","BEGINNER");}
    Map<String,Object> suggestion(long id,String reason){return Map.of("product_id",id,"reason",reason);}
    @SuppressWarnings("unchecked") List<Map<String,Object>> products(Map<String,Object> result){return (List<Map<String,Object>>)result.get("products");}
    @SuppressWarnings("unchecked") Map<String,Object> review(Map<String,Object> result){return (Map<String,Object>)result.get("review");}
    int count(String sql,Object...args){return ((Number)db.one(sql,args).get("n")).intValue();}

    Map<String,Object> advice(Object... items){return Map.of("summary","입문용 조합이에요.","items",List.of(items),"tips",List.of("실내 전용화를 신으세요"));}
    Map<String,Object> item(String category,String name,String condition,int min,int max,String reason){return Map.of("category",category,"name",name,"condition",condition,"price_min",min,"price_max",max,"reason",reason);}
    @SuppressWarnings("unchecked") List<Map<String,Object>> items(Map<String,Object> answer){return (List<Map<String,Object>>)((Map<String,Object>)answer.get("advice")).get("items");}

    @Test void missingProviderKeyExplainsInsteadOfFallingBackToRegisteredProducts(){
        product("등록 라켓",45000,3);var answer=equipment.recommend(request());
        assertEquals("UNAVAILABLE",answer.get("mode"));assertEquals(0,gemini.calls);assertNull(answer.get("advice"));assertFalse(answer.containsKey("products"));
        assertTrue(answer.get("answer").toString().contains("Gemini"));
    }
    @Test void registeredOrAdvertisedProductsAreNeverSentToGeminiOrReturned(){
        product("광고 라켓",50000,4);configured(true);gemini.result=advice(item("라켓","입문 라켓","NEW",50000,70000,"가벼움"));
        var answer=equipment.recommend(request());
        assertEquals("GEMINI",answer.get("mode"));assertFalse(gemini.data.containsKey("products"));assertFalse(answer.containsKey("products"));
        assertFalse(answer.toString().contains("광고 라켓"));assertEquals(100000L,gemini.data.get("budget_won"));
    }
    @SuppressWarnings("unchecked") @Test void geminiAdviceIsShortStructuredAndCannotInjectLinks(){
        configured(true);
        gemini.result=Map.of("summary","입문용 라켓과 실내화 조합이에요. 자세한 건 https://evil.example.test 참고",
            "items",List.of(item("라켓","3U 헤드라이트 입문용 라켓","USED",40000,60000,"가벼워서 스윙이 쉬워요 www.evil.example.test"),
                item("신발","<script>배드민턴화</script>","NEW",90000,70000,"미끄럼 방지"),item("","빈 품목","NEW",1,2,"x")),
            "tips",List.of("중고는 줄 상태를 확인하세요"));
        var answer=equipment.recommend(request());var advice=(Map<String,Object>)answer.get("advice");var rows=items(answer);
        assertEquals(2,rows.size());                                                // 빈 품목은 버림
        assertFalse(answer.get("answer").toString().contains("http"));              // 요약 속 링크 제거
        assertFalse(rows.getFirst().get("reason").toString().contains("www."));
        assertFalse(rows.get(1).get("name").toString().contains("<"));             // 태그 문자 제거
        assertEquals(70000L,rows.get(1).get("price_min"));assertEquals(90000L,rows.get(1).get("price_max"));  // 뒤바뀐 범위 정리
        assertTrue(rows.getFirst().get("search_url").toString().startsWith("https://search.shopping.naver.com/search/all?query="));
        assertEquals(110000L,advice.get("total_min"));assertEquals(true,advice.get("over_budget"));   // 예산 10만원 초과 → 화면 경고
    }
    @Test void budgetAndSportAreOptionalAndInferredFromTheSentence(){
        configured(true);gemini.result=advice(item("신발","배드민턴화","EITHER",50000,80000,"접지"));
        var answer=equipment.recommend(Map.of("message","배드민턴 신발 20만원 안에서 추천해줘"));
        assertEquals("BADMINTON",gemini.data.get("sport"));assertEquals(200000L,gemini.data.get("budget_won"));assertEquals("GEMINI",answer.get("mode"));
        equipment.recommend(Map.of("message","운동 시작하려는데 뭐부터 사야 해?"));
        assertNull(gemini.data.get("budget_won"));assertEquals(false,((Map<?,?>)equipment.recommend(Map.of("message","뭐 사야 해?")).get("advice")).get("over_budget"));
    }
    @Test void unusableAnswerOrProviderFailureShowsARetryMessageWithoutLeakingErrors(){
        configured(true);gemini.result=Map.of("summary","요약만 있음","items",List.of());
        var empty=equipment.recommend(request());assertEquals("UNAVAILABLE",empty.get("mode"));assertNull(empty.get("advice"));
        gemini.fail=true;var failed=equipment.recommend(request());assertEquals("UNAVAILABLE",failed.get("mode"));assertFalse(failed.toString().contains("test-only-key"));
    }
    @Test void productAdministrationRequiresPlatformAdminAndRejectsPrivateOrExecutableLinks(){
        Map<String,Object> input=new HashMap<>(Map.of("name","관리 상품","sport","BADMINTON","level","ALL","price",10000,"stock",2,"affiliate_url","https://sports.example.test/product"));
        login(member);assertEquals(403,assertThrows(ResponseStatusException.class,()->equipment.save(null,input)).getStatusCode().value());assertThrows(ResponseStatusException.class,()->equipment.adminProducts());
        login(admin);
        for(String url:List.of("javascript:alert(1)","http://localhost/product","http://127.0.0.1/product","http://10.0.0.1/product","https://user:secret@sports.example.test/product")){
            input.put("affiliate_url",url);assertThrows(ResponseStatusException.class,()->equipment.save(null,input));
        }
        assertEquals(0,count("SELECT COUNT(*) n FROM equipment_products"));input.put("affiliate_url","https://sports.example.test/product");equipment.save(null,input);assertEquals(1,count("SELECT COUNT(*) n FROM equipment_products"));assertEquals(1,count("SELECT COUNT(*) n FROM audit_logs WHERE action='EQUIPMENT_SAVED'"));
    }
    @Test void demonstrationProductsNeverExposePurchaseLinks(){
        var input=new HashMap<String,Object>(Map.of("name","시연용 라켓","sport","BADMINTON","price",10000,"stock",2,"demo",true,"affiliate_url","https://sports.example.test/buy"));
        equipment.save(null,input);var catalog=products(equipment.catalog("BADMINTON",100000L));assertEquals(1,catalog.size());assertEquals("",catalog.getFirst().get("affiliate_url"));assertEquals(false,catalog.getFirst().get("affiliate"));assertEquals("DEMO",catalog.getFirst().get("source"));
    }
    @SuppressWarnings("unchecked") @Test void reportRulesAreAdminOnlyAndNeverModerateContentAutomatically(){
        long report=reportedPost("반복 광고 홍보","광고 도배가 반복됩니다");login(member);assertThrows(ResponseStatusException.class,()->reports.list());login(admin);
        var rows=(List<Map<String,Object>>)reports.list().get("reviews");assertEquals(1,rows.size());assertEquals("AD_SPAM",rows.getFirst().get("category"));assertEquals("RULES",rows.getFirst().get("method"));assertEquals(0,gemini.calls);assertEquals(0,count("SELECT COUNT(*) n FROM report_reviews"));assertOpenReportAndPost(report);
    }
    @Test void providerReportReviewSavesOnlyAdviceAndScrubsPersonalData(){
        long report=reportedPost("광고 연락 user@example.test 또는 010-1234-5678 https://ads.example.test","외부 광고 신고");configured(true);gemini.result=Map.of("category","AD_SPAM","summary","외부 광고 유도 내용으로 운영진 검토가 필요합니다.");
        var result=review(reports.review(report));assertEquals("GEMINI",result.get("method"));assertEquals("AD_SPAM",result.get("category"));assertFalse(result.containsKey("source_fingerprint"));
        assertFalse(gemini.data.toString().contains("user@example.test"));assertFalse(gemini.data.toString().contains("010-1234-5678"));assertFalse(gemini.data.toString().contains("https://ads.example.test"));
        assertEquals(1,count("SELECT COUNT(*) n FROM report_reviews WHERE report_id=?",report));assertEquals(1,count("SELECT COUNT(*) n FROM audit_logs WHERE action='REPORT_REVIEWED'"));assertOpenReportAndPost(report);
    }
    @Test void invalidProviderReportLabelsFallBackToRulesWithoutDeletingOrResolvingAnything(){
        long report=reportedPost("선입금 사기 의심 안내","사기 의심 신고");configured(true);gemini.result=Map.of("category","DELETE_AND_BAN","summary","즉시 삭제하세요");
        var result=review(reports.review(report));assertEquals("RULES",result.get("method"));assertEquals("FRAUD_SUSPECT",result.get("category"));assertFalse(Db.str(result,"error_message").isBlank());assertOpenReportAndPost(report);
    }
    @Test void changedReportSourceDuringProviderCallCannotSaveAStaleReview(){
        long report=reportedPost("기존 신고 내용","검토 요청 사유");long post=Db.id(db.one("SELECT target_id FROM reports WHERE id=?",report),"target_id");configured(true);gemini.result=Map.of("category","OTHER","summary","운영진 확인이 필요합니다.");
        gemini.beforeResponse=()->db.update("UPDATE posts SET body='검토 중 수정된 새로운 본문' WHERE id=?",post);
        assertEquals(409,assertThrows(ResponseStatusException.class,()->reports.review(report)).getStatusCode().value());assertEquals(0,count("SELECT COUNT(*) n FROM report_reviews"));assertEquals(0,count("SELECT COUNT(*) n FROM audit_logs WHERE action='REPORT_REVIEWED'"));assertOpenReportAndPost(report);
    }

    long reportedPost(String body,String reason){
        long club=db.insert("INSERT INTO clubs(name,sport,region) VALUES('검토용 클럽','BADMINTON','서울')");
        long post=db.insert("INSERT INTO posts(club_id,user_id,title,body) VALUES(?,?,'신고 대상 게시글',?)",club,member,body);
        return db.insert("INSERT INTO reports(reporter_id,target_type,target_id,reason) VALUES(?,'POST',?,?)",member,post,reason);
    }
    void assertOpenReportAndPost(long report){
        assertEquals("OPEN",db.one("SELECT status FROM reports WHERE id=?",report).get("status"));long post=Db.id(db.one("SELECT target_id FROM reports WHERE id=?",report),"target_id");assertFalse(Db.flag(db.one("SELECT deleted FROM posts WHERE id=?",post),"deleted"));
    }
    static class FakeGateway extends GeminiGateway {
        Map<String,Object> result=Map.of("recommendations",List.of()),data=Map.of();Runnable beforeResponse=()->{};int calls;boolean fail;
        FakeGateway(boolean configured){super(configured?"test-only-key":"","gemini-test",URI.create("https://example.invalid/models/"),HttpClient.newHttpClient());}
        @Override public Map<String,Object> generate(String instructions,Map<String,Object> data,Map<String,Object> schema){calls++;this.data=data;beforeResponse.run();if(fail)throw new Unavailable();return result;}
    }
}
