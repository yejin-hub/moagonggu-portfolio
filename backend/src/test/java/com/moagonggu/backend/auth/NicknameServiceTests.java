package com.moagonggu.backend.auth;
import com.moagonggu.backend.groupbuy.CurrentUserResolver;
import com.moagonggu.backend.repository.UserRepository;
import com.moagonggu.backend.domain.User;
import com.moagonggu.backend.domain.enums.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class NicknameServiceTests {
    @Test void losingConcurrentConditionalUpdateCannotOverwriteNickname() {
        var resolver=mock(CurrentUserResolver.class); var repository=mock(UserRepository.class);
        var service=new NicknameService(resolver,repository);
        var user=new User(null,"suggested",null,UserStatus.ACTIVE); UUID id=UUID.randomUUID(); ReflectionTestUtils.setField(user,"id",id);
        when(resolver.requireUser(null)).thenReturn(user);
        when(repository.configureNickname(id,"confirmed")).thenReturn(0);
        var exception=assertThrows(org.springframework.web.server.ResponseStatusException.class,() -> service.update(null,"confirmed"));
        assertEquals(409,exception.getStatusCode().value()); assertEquals("suggested",user.getDisplayName());
        verify(repository).configureNickname(id,"confirmed");
    }
}
