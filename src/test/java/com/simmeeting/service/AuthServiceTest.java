package com.simmeeting.service;

import com.simmeeting.exception.AuthException;
import com.simmeeting.exception.ValidationException;
import com.simmeeting.model.User;
import com.simmeeting.repository.JsonUserRepository;
import com.simmeeting.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthServiceTest {
    @TempDir
    Path tempDir;

    private Path usersFile;
    private UserRepository repository;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        usersFile = tempDir.resolve("data").resolve("users.json");
        repository = new JsonUserRepository(usersFile);
        authService = new AuthService(repository);
    }

    @Test
    void demoAccountIsSeededAndCanLogin() throws Exception {
        authService.ensureDemoAccount();
        User user = authService.login("demo", "Java@2026");
        assertEquals("demo", user.getUsername());
        assertTrue(user.getPasswordHash().length() > 20);
        assertTrue(user.getSalt().length() > 10);
        assertFalse(Files.readString(usersFile).contains("Java@2026"), "用户文件不得包含明文密码");
    }

    @Test
    void passwordIsSaltedAndHashedDeterministically() {
        String salt1 = PasswordHasher.newSalt();
        String salt2 = PasswordHasher.newSalt();
        assertNotEquals(salt1, salt2);
        String h1 = PasswordHasher.hash("Java@2026", salt1);
        String h2 = PasswordHasher.hash("Java@2026", salt2);
        assertNotEquals(h1, h2, "相同密码使用不同盐应得到不同哈希");
        assertTrue(PasswordHasher.verify("Java@2026", salt1, h1));
        assertFalse(PasswordHasher.verify("Java@2027", salt1, h1));
        assertFalse(PasswordHasher.verify("Java@2026", salt2, h1));
    }

    @Test
    void registerValidatesUsernameAndPasswordRules() {
        ValidationException tooShort = assertThrows(ValidationException.class, () -> authService.register("alice", "Ab1"));
        assertTrue(tooShort.getDisplayMessage().contains("8 位"));
        ValidationException noDigit = assertThrows(ValidationException.class, () -> authService.register("alice", "abcdefgh"));
        assertTrue(noDigit.getDisplayMessage().contains("字母和数字"));
        ValidationException noLetter = assertThrows(ValidationException.class, () -> authService.register("alice", "12345678"));
        assertTrue(noLetter.getDisplayMessage().contains("字母和数字"));
        ValidationException badName = assertThrows(ValidationException.class, () -> authService.register("a", "Java2026"));
        assertTrue(badName.getDisplayMessage().contains("用户名"));
        ValidationException emptyName = assertThrows(ValidationException.class, () -> authService.register("  ", "Java2026"));
        assertTrue(emptyName.getDisplayMessage().contains("不能为空"));
    }

    @Test
    void registerLoginAndDuplicateUsername() throws Exception {
        User created = authService.register("Alice_01", "Team2026x");
        assertEquals("Alice_01", created.getUsername());
        assertThrows(AuthException.class, () -> authService.register("alice_01", "Another2026"),
                "用户名唯一性应忽略大小写");
        User logged = authService.login("alice_01", "Team2026x");
        assertEquals(created.getId(), logged.getId());
    }

    @Test
    void wrongPasswordAndUnknownUserGiveActionableMessage() throws Exception {
        authService.ensureDemoAccount();
        AuthException wrong = assertThrows(AuthException.class, () -> authService.login("demo", "WrongPass1"));
        assertTrue(wrong.getDisplayMessage().contains("用户名或密码错误"));
        assertTrue(wrong.getDisplayMessage().contains("注册"));
        AuthException unknown = assertThrows(AuthException.class, () -> authService.login("nobody", "Java@2026"));
        assertTrue(unknown.getDisplayMessage().contains("用户名或密码错误"));
        AuthException empty = assertThrows(AuthException.class, () -> authService.login("", ""));
        assertTrue(empty.getDisplayMessage().contains("不能为空"));
    }

    @Test
    void registeredUserSurvivesRepositoryReload() throws Exception {
        authService.ensureDemoAccount();
        authService.register("bob_02", "Campus2026");
        AuthService reloaded = new AuthService(new JsonUserRepository(usersFile));
        assertEquals("bob_02", reloaded.login("bob_02", "Campus2026").getUsername());
        assertEquals("demo", reloaded.login("demo", AuthService.DEMO_PASSWORD).getUsername());
    }
}
