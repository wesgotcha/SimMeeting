package com.simmeeting.repository;

import com.simmeeting.exception.StorageException;
import com.simmeeting.model.User;

import java.util.List;
import java.util.Optional;

/**
 * Repository 模式：用户存储抽象，便于替换为数据库或其他文件格式。
 */
public interface UserRepository {
    List<User> findAll() throws StorageException;

    Optional<User> findByUsername(String username) throws StorageException;

    void save(User user) throws StorageException;
}
