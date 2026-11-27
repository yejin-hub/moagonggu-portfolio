package com.moagonggu.backend.auth;
import com.moagonggu.backend.SecurityConfig;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class,KakaoOAuth2Config.class})
@TestPropertySource(properties={"moagonggu.oauth.kakao.client-id=","moagonggu.oauth.kakao.client-secret=",
    "moagonggu.oauth.naver.client-id=","moagonggu.oauth.naver.client-secret="})
class AuthWithoutCredentialsTests {
    @Autowired MockMvc mvc;
    @MockitoBean CurrentUserResolver users;
    @Test void missingCredentialsFailClosed() throws Exception {
        mvc.perform(get("/oauth2/authorization/kakao")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/oauth2/authorization/naver")).andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/auth/me")).andExpect(status().isOk());
    }
}
