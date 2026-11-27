package com.moagonggu.backend.storage;
import com.moagonggu.backend.*;
import com.moagonggu.backend.auth.*;
import com.moagonggu.backend.domain.*;
import com.moagonggu.backend.domain.enums.*;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.repository.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@WebMvcTest(ImageController.class)
@Import({SecurityConfig.class,CurrentUserResolver.class,AuthRequestLimiter.class})
class ImageApiTests {
    @Autowired MockMvc mvc;
    @MockitoBean UserRepository users;
    @MockitoBean ImageService images;
    UUID owner=UUID.randomUUID(); User user;
    MockHttpSession session() {
        var session=new MockHttpSession(); session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(new EmailAuthenticationToken(new MemberPrincipal(owner,"member")))); return session;
    }
    @BeforeEach void setup() {
        user=new User(null,"member",null,UserStatus.ACTIVE); ReflectionTestUtils.setField(user,"id",owner);
        user.changeNickname("member"); when(users.findById(owner)).thenReturn(Optional.of(user));
    }
    @Test void uploadsRequireSessionCsrfAndConfiguredNickname() throws Exception {
        var file=new MockMultipartFile("file","unsafe-name.png","image/png",new byte[]{1,2,3});
        mvc.perform(multipart("/api/images").file(file).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/images").file(file).session(session())).andExpect(status().isForbidden());
        ReflectionTestUtils.setField(user,"nicknameConfigured",false);
        mvc.perform(multipart("/api/images").file(file).session(session()).with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(images);
    }
    @Test void authenticatedOwnerIsResolvedOnServerAndSizeIsBounded() throws Exception {
        var image=new ImageUpload(UUID.randomUUID(),owner,"safe.png","https://example.com/image.png");
        when(images.upload(eq(owner),any())).thenReturn(image);
        mvc.perform(multipart("/api/images").file(new MockMultipartFile("file","../../evil.svg","image/svg+xml",new byte[]{1,2,3}))
            .param("ownerId",UUID.randomUUID().toString()).session(session()).with(csrf()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(image.getId().toString()));
        verify(images).upload(eq(owner),any());
        mvc.perform(multipart("/api/images").file(new MockMultipartFile("file",new byte[5*1024*1024+1])).session(session()).with(csrf()))
            .andExpect(status().isPayloadTooLarge());
    }
}
