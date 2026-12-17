package kr.clubmate;

import kr.clubmate.repository.*;

import com.jayway.jsonpath.JsonPath;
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
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 게시글 첨부파일(업로드 · 다운로드), @Valid 입력 검사, PUT · DELETE 주소를 확인합니다. */
@SpringBootTest @ActiveProfiles("test") @Transactional
class BoardAndRestTests {
    @Autowired Db db; @Autowired WebApplicationContext context;
    MockMvc mvc; long owner, member, staff, outsider, club, otherClub;

    @BeforeEach void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner = seedUser("owner@board.test"); member = seedUser("member@board.test"); staff = seedUser("staff@board.test"); outsider = seedUser("outsider@board.test");
        club = db.insert("INSERT INTO clubs(name,sport,region,join_policy) VALUES('첨부클럽','BADMINTON','서울','OPEN')");
        otherClub = db.insert("INSERT INTO clubs(name,sport,region,join_policy) VALUES('다른클럽','BADMINTON','서울','OPEN')");
        membership(club, owner, "OWNER"); membership(club, member, "MEMBER"); membership(club, staff, "STAFF"); membership(otherClub, outsider, "OWNER");
    }
    long seedUser(String email) { return db.insert("INSERT INTO app_users(name,email,password_hash) VALUES(?,?,'unused')", email.substring(0, email.indexOf('@')), email); }
    void membership(long clubId, long userId, String role) {
        db.insert("INSERT INTO memberships(club_id,user_id,role,status) VALUES(?,?,?,'ACTIVE')", clubId, userId, role);
        db.insert("INSERT INTO membership_periods(club_id,user_id,role,joined_at) VALUES(?,?,?,?)", clubId, userId, role, LocalDateTime.now());
    }
    long newPost(String email) throws Exception {
        String body = mvc.perform(post("/api/clubs/" + club + "/posts").with(user(email)).with(csrf()).contentType("application/json")
                .content("{\"type\":\"GENERAL\",\"title\":\"정기전 결과\",\"body\":\"첨부 확인\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }
    MockMultipartFile file(String name, byte[] bytes) { return new MockMultipartFile("file", name, "application/octet-stream", bytes); }

    @Test void authorUploadsAndOnlyClubMembersDownloadWithTheOriginalName() throws Exception {
        long post = newPost("staff@board.test");
        byte[] pdf = "%PDF-1.4 대진표".getBytes(StandardCharsets.UTF_8);
        // 글쓴이도 운영진도 아닌 회원은 남의 글에 파일을 붙일 수 없음
        mvc.perform(multipart("/api/posts/" + post + "/attachments").file(file("대진표.pdf", pdf)).with(user("member@board.test")).with(csrf())).andExpect(status().isForbidden());
        String uploaded = mvc.perform(multipart("/api/posts/" + post + "/attachments").file(file("C:\\fakepath\\대진표.pdf", pdf)).with(user("staff@board.test")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.original_name").value("대진표.pdf")).andReturn().getResponse().getContentAsString();
        long attachment = ((Number) JsonPath.read(uploaded, "$.id")).longValue();
        // 글 상세에 첨부 목록이 보이고, 저장 이름(stored_name)은 밖으로 나가지 않음
        String detail = mvc.perform(get("/api/posts/" + post).with(user("member@board.test"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.attachments[0].original_name").value("대진표.pdf")).andReturn().getResponse().getContentAsString();
        assertFalse(detail.contains("stored_name"));
        // 같은 클럽 회원은 원래 이름으로 내려받음
        var response = mvc.perform(get("/api/attachments/" + attachment).with(user("member@board.test"))).andExpect(status().isOk()).andReturn().getResponse();
        assertArrayEquals(pdf, response.getContentAsByteArray());
        assertTrue(response.getHeader("Content-Disposition").startsWith("attachment;"));
        assertTrue(response.getHeader("Content-Disposition").contains("filename*=UTF-8''%EB%8C%80%EC%A7%84%ED%91%9C.pdf"));
        // 다른 클럽 사람은 받을 수 없음
        mvc.perform(get("/api/attachments/" + attachment).with(user("outsider@board.test"))).andExpect(status().isForbidden());
        // 글을 지우면(DELETE) 첨부파일도 받을 수 없음
        mvc.perform(delete("/api/posts/" + post).with(user("staff@board.test")).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/attachments/" + attachment).with(user("member@board.test"))).andExpect(status().is4xxClientError());
    }

    @Test void rejectsDangerousEmptyOversizedAndTooManyFiles() throws Exception {
        long post = newPost("staff@board.test");
        String url = "/api/posts/" + post + "/attachments";
        mvc.perform(multipart(url).file(file("page.html", "<script>".getBytes())).with(user("staff@board.test")).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(multipart(url).file(file("setup.exe", new byte[]{1})).with(user("staff@board.test")).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(multipart(url).file(file("빈파일.txt", new byte[0])).with(user("staff@board.test")).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("첨부할 파일을 선택해 주세요."));
        mvc.perform(multipart(url).file(file("큰파일.zip", new byte[5 * 1024 * 1024 + 1])).with(user("staff@board.test")).with(csrf()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("첨부파일은 5MB 이하만 올릴 수 있습니다."));
        for (int i = 1; i <= 3; i++)
            mvc.perform(multipart(url).file(file("사진" + i + ".png", new byte[]{1, 2, 3})).with(user("staff@board.test")).with(csrf())).andExpect(status().isOk());
        mvc.perform(multipart(url).file(file("사진4.png", new byte[]{1})).with(user("staff@board.test")).with(csrf())).andExpect(status().isBadRequest());
        assertEquals(3, Db.id(db.one("SELECT COUNT(*) AS n FROM post_attachments WHERE post_id=?", post), "n"));
    }

    @Test void validAnnotationsReturnKoreanMessages() throws Exception {
        mvc.perform(post("/api/clubs/" + club + "/posts").with(user("staff@board.test")).with(csrf()).contentType("application/json").content("{\"title\":\" \",\"body\":\"내용\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("제목을 입력해 주세요."));
        mvc.perform(post("/api/clubs/" + club + "/posts").with(user("staff@board.test")).with(csrf()).contentType("application/json").content("{\"type\":\"ANNOUNCE\",\"title\":\"제목\",\"body\":\"내용\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("글 종류를 다시 선택해 주세요."));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType("application/json").content("{\"name\":\"새회원\",\"email\":\"new@board.test\",\"password\":\"short\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("비밀번호는 10~72자로 입력해 주세요."));
        mvc.perform(post("/api/reports").with(user("member@board.test")).with(csrf()).contentType("application/json").content("{\"target_type\":\"CLUB\",\"target_id\":" + club + ",\"reason\":\"짧음\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("신고 사유는 5~1000자로 입력해 주세요."));
        mvc.perform(post("/api/clubs").with(user("member@board.test")).with(csrf()).contentType("application/json").content("{\"name\":\"새클럽\",\"region\":\"서울\",\"address\":\"서울 어딘가\",\"latitude\":120}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("위도·경도 범위를 확인해 주세요."));
        assertEquals(0, Db.id(db.one("SELECT COUNT(*) AS n FROM reports"), "n"));
    }

    @Test void updatesUsePutAndRemovalsUseDelete() throws Exception {
        // 예전 주소(POST …/settings, …/delete)는 더 이상 없음
        mvc.perform(post("/api/clubs/" + club + "/settings").with(user("owner@board.test")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().is4xxClientError());
        long post = newPost("staff@board.test");
        String comment = mvc.perform(post("/api/posts/" + post + "/comments").with(user("member@board.test")).with(csrf()).contentType("application/json").content("{\"body\":\"참석합니다\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long commentId = ((Number) JsonPath.read(comment, "$.id")).longValue();
        mvc.perform(delete("/api/comments/" + commentId).with(user("member@board.test")).with(csrf())).andExpect(status().isOk());
        assertTrue(Db.flag(db.one("SELECT deleted FROM comments WHERE id=?", commentId), "deleted"));
        mvc.perform(put("/api/notifications/read").with(user("member@board.test")).with(csrf())).andExpect(status().isOk());
        // 회원 탈퇴는 DELETE /clubs/{id}/membership
        mvc.perform(delete("/api/clubs/" + club + "/membership").with(user("member@board.test")).with(csrf())).andExpect(status().isOk());
        assertEquals("LEFT", db.one("SELECT status FROM memberships WHERE club_id=? AND user_id=?", club, member).get("status"));
    }
}
