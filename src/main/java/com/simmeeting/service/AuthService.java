package com.simmeeting.service;

import com.simmeeting.exception.AuthException;
import com.simmeeting.exception.StorageException;
import com.simmeeting.exception.ValidationException;
import com.simmeeting.model.User;
import com.simmeeting.repository.UserRepository;
import com.simmeeting.util.Ids;
import com.simmeeting.util.TimeUtil;

import java.util.Optional;

/**
 * 注册、登录与演示账号初始化。密码只以加盐哈希形式保存。
 */
public class AuthService {
    public static final String DEMO_USERNAME = "demo";
    public static final String DEMO_PASSWORD = "Java@2026";

    private final UserRepository userRepository;

    public AuthService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public void ensureDemoAccount() throws StorageException {
        Optional<User> demo = userRepository.findByUsername(DEMO_USERNAME);
        if (demo.isEmpty()) {
            userRepository.save(newUser(DEMO_USERNAME, DEMO_PASSWORD));
        }
    }

    public User register(String rawUsername, String password) throws ValidationException, AuthException, StorageException {
        String username = PasswordHasher.validateUsername(rawUsername);
        PasswordHasher.validatePassword(password);
        if (userRepository.findByUsername(username).isPresent()) {
            throw new AuthException("用户名“" + username + "”已被注册。请更换用户名，或直接登录已有账号。");
        }
        User user = newUser(username, password);
        userRepository.save(user);
        return user;
    }

    public User login(String rawUsername, String rawPassword) throws AuthException, StorageException {
        String username = rawUsername == null ? "" : rawUsername.trim();
        String password = rawPassword == null ? "" : rawPassword;
        if (username.isEmpty() || password.isEmpty()) {
            throw new AuthException("用户名和密码不能为空。请完整填写后重试；首次使用可点击“注册”。");
        }
        Optional<User> found = userRepository.findByUsername(username);
        if (found.isEmpty() || !PasswordHasher.verify(password, found.get().getSalt(), found.get().getPasswordHash())) {
            throw new AuthException("用户名或密码错误。请检查后重试；没有账号可点击“注册”，或使用演示账号 demo / Java@2026。");
        }
        return found.get();
    }

    private static User newUser(String username, String password) {
        String salt = PasswordHasher.newSalt();
        String hash = PasswordHasher.hash(password, salt);
        return new User(Ids.newId(), username, hash, salt, TimeUtil.nowText());
    }
}
