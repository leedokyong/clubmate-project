package kr.clubmate;

import kr.clubmate.domain.BusinessLicense;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 체육관 운영자 사업자등록증 업로드 · 보기 · 다운로드와 권한, 파일 검증을 확인합니다. */
@SpringBootTest @ActiveProfiles("test") @Transactional
class GymLicenseTests {
    @Autowired Db db; @Autowired WebApplicationContext context;
    MockMvc mvc; long owner, admin, stranger;
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R'};

    @BeforeEach void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner = db.insert("INSERT INTO app_users(name,email,password_hash) VALUES('사장','owner@license.test','x')");
        admin = db.insert("INSERT INTO app_users(name,email,password_hash,platform_admin) VALUES('관리자','admin@license.test','x',TRUE)");
        stranger = db.insert("INSERT INTO app_users(name,email,password_hash) VALUES('남','stranger@license.test','x')");
    }
    MockMultipartFile file(String name, byte[] bytes) { return new MockMultipartFile("file", name, "image/png", bytes); }
    long apply() throws Exception {
        mvc.perform(post("/api/gym-operator/apply").with(user("owner@license.test")).with(csrf()).contentType("application/json")
                .content("{\"business_name\":\"테스트 스포츠센터\",\"business_number\":\"105-81-70004\",\"representative\":\"김대표\",\"phone\":\"02-123-4567\"}")).andExpect(status().isOk());
        return Db.id(db.one("SELECT id FROM gym_operators WHERE user_id=?", owner), "id");
    }

    @Test void ownerUploadsAndOnlyOwnerOrAdminCanViewOrDownload() throws Exception {
        // 신청서가 없으면 올릴 수 없음
        mvc.perform(multipart("/api/gym-operator/license").file(file("사업자등록증.png", PNG)).with(user("owner@license.test")).with(csrf())).andExpect(status().isBadRequest());
        long op = apply();
        mvc.perform(multipart("/api/gym-operator/license").file(file("C:\\fakepath\\사업자등록증.png", PNG)).with(user("owner@license.test")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.original_name").value("사업자등록증.png"));
        // 본인 화면과 관리자 목록에 파일 이름이 보이고, 저장 이름은 밖으로 나가지 않음
        String home = mvc.perform(get("/api/gym-operator").with(user("owner@license.test"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.license.original_name").value("사업자등록증.png")).andReturn().getResponse().getContentAsString();
        assertFalse(home.contains("stored_name"));
        mvc.perform(get("/api/admin/gym-operators").with(user("admin@license.test"))).andExpect(jsonPath("$[0].license_name").value("사업자등록증.png"));
        // 관리자: 브라우저에서 바로 보기(inline), ?download=true 면 원래 이름으로 내려받기
        var view = mvc.perform(get("/api/gym-operators/" + op + "/license").with(user("admin@license.test"))).andExpect(status().isOk())
                .andExpect(content().contentType("image/png")).andReturn().getResponse();
        assertArrayEquals(PNG, view.getContentAsByteArray());
        assertTrue(view.getHeader("Content-Disposition").startsWith("inline;"));
        var down = mvc.perform(get("/api/gym-operators/" + op + "/license?download=true").with(user("owner@license.test"))).andExpect(status().isOk()).andReturn().getResponse();
        assertTrue(down.getHeader("Content-Disposition").startsWith("attachment;"));
        assertTrue(down.getHeader("Content-Disposition").contains("filename*=UTF-8''%EC%82%AC%EC%97%85%EC%9E%90%EB%93%B1%EB%A1%9D%EC%A6%9D.png"));
        // 다른 회원과 비로그인은 볼 수 없음
        mvc.perform(get("/api/gym-operators/" + op + "/license").with(user("stranger@license.test"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/gym-operators/" + op + "/license")).andExpect(status().is4xxClientError());
        // 다시 올리면 한 장으로 교체
        byte[] pdf = "%PDF-1.4 license".getBytes(StandardCharsets.UTF_8);
        mvc.perform(multipart("/api/gym-operator/license").file(file("등록증.pdf", pdf)).with(user("owner@license.test")).with(csrf())).andExpect(status().isOk());
        assertEquals(1L, Db.id(db.one("SELECT COUNT(*) n FROM gym_operator_documents WHERE operator_id=?", op), "n"));
        assertEquals("application/pdf", Db.str(db.one("SELECT content_type FROM gym_operator_documents WHERE operator_id=?", op), "content_type"));
        // 승인된 뒤에는 바꿀 수 없음
        mvc.perform(put("/api/admin/gym-operators/" + op).with(user("admin@license.test")).with(csrf()).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isOk());
        mvc.perform(multipart("/api/gym-operator/license").file(file("새것.png", PNG)).with(user("owner@license.test")).with(csrf())).andExpect(status().isBadRequest());
    }

    @Test void rejectsWrongTypesFakeContentAndApprovalWithoutLicense() throws Exception {
        long op = apply();
        String url = "/api/gym-operator/license";
        mvc.perform(multipart(url).file(file("등록증.html", "<script>".getBytes())).with(user("owner@license.test")).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(multipart(url).file(file("등록증.hwp", PNG)).with(user("owner@license.test")).with(csrf())).andExpect(status().isBadRequest());
        // 확장자만 png 로 바꾼 HTML 은 내용(매직 넘버)이 달라서 거절
        mvc.perform(multipart(url).file(file("등록증.png", "<html><script>alert(1)</script>".getBytes())).with(user("owner@license.test")).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(multipart(url).file(file("빈파일.png", new byte[0])).with(user("owner@license.test")).with(csrf())).andExpect(status().isBadRequest());
        // 서류 없이 승인 버튼을 누르면 400
        mvc.perform(put("/api/admin/gym-operators/" + op).with(user("admin@license.test")).with(csrf()).contentType("application/json").content("{\"decision\":\"APPROVE\"}")).andExpect(status().isBadRequest());
        assertEquals("PENDING", Db.str(db.one("SELECT status FROM gym_operators WHERE id=?", op), "status"));
    }

    @Test void magicNumberCheck() {
        assertTrue(BusinessLicense.contentMatches("png", PNG));
        assertTrue(BusinessLicense.contentMatches("jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}));
        assertTrue(BusinessLicense.contentMatches("webp", "RIFF\0\0\0\0WEBP".getBytes(StandardCharsets.US_ASCII)));
        assertFalse(BusinessLicense.contentMatches("pdf", PNG));
        assertFalse(BusinessLicense.contentMatches("png", new byte[]{1}));
    }
}
