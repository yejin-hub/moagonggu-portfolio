package com.moagonggu.backend.repository;

import com.moagonggu.backend.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically=true,flushAutomatically=true)
    @org.springframework.data.jpa.repository.Query("update User u set u.displayName=:name,u.nicknameConfigured=true where u.id=:id and u.nicknameConfigured=false and u.status=com.moagonggu.backend.domain.enums.UserStatus.ACTIVE")
    int configureNickname(@org.springframework.data.repository.query.Param("id") UUID id,@org.springframework.data.repository.query.Param("name") String name);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.id = :id")
    java.util.Optional<User> lockById(@org.springframework.data.repository.query.Param("id") UUID id);
    boolean existsByEmailIgnoreCase(String email);
    java.util.Optional<User> findByEmailIgnoreCaseAndPasswordHashIsNotNull(String email);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where lower(u.email) = lower(:email) and u.passwordHash is not null")
    java.util.Optional<User> lockByEmail(@org.springframework.data.repository.query.Param("email") String email);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select u from User u where u.verificationHash = :hash")
    java.util.Optional<User> lockByVerificationHash(@org.springframework.data.repository.query.Param("hash") String hash);
}
