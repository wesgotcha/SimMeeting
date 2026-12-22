package com.simmeeting.repository;

import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.simmeeting.exception.StorageException;
import com.simmeeting.model.User;
import com.simmeeting.util.JsonUtil;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public class JsonUserRepository implements UserRepository {
    private static final Type USER_LIST_TYPE = new TypeToken<List<User>>() {
    }.getType();

    private final Path file;

    public JsonUserRepository(Path file) {
        this.file = file;
    }

    @Override
    public synchronized List<User> findAll() throws StorageException {
        if (!Files.exists(file)) {
            return new ArrayList<>();
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                return new ArrayList<>();
            }
            List<User> users = JsonUtil.GSON.fromJson(json, USER_LIST_TYPE);
            return users == null ? new ArrayList<>() : new ArrayList<>(users);
        } catch (IOException e) {
            throw new StorageException("无法读取用户数据文件：" + file
                    + "。请检查文件读取权限，或删除损坏文件后重启（将重新生成演示账号）。", e);
        } catch (JsonParseException e) {
            throw new StorageException("用户数据文件格式损坏：" + file
                    + "。请先备份该文件，再删除它并重启程序以重新生成演示账号。", e);
        }
    }

    @Override
    public synchronized Optional<User> findByUsername(String username) throws StorageException {
        if (username == null) {
            return Optional.empty();
        }
        String target = username.trim().toLowerCase(Locale.ROOT);
        return findAll().stream()
                .filter(u -> u.getUsername() != null && u.getUsername().toLowerCase(Locale.ROOT).equals(target))
                .findFirst();
    }

    @Override
    public synchronized void save(User user) throws StorageException {
        List<User> users = findAll();
        users.removeIf(u -> equalsIgnoreCase(u.getUsername(), user.getUsername())
                || (u.getId() != null && u.getId().equals(user.getId())));
        users.add(user);
        write(users);
    }

    private static boolean equalsIgnoreCase(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    private void write(List<User> users) throws StorageException {
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String json = JsonUtil.GSON.toJson(users, USER_LIST_TYPE);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new StorageException("无法写入用户数据文件：" + file
                    + "。请检查 data 目录是否可写，或以有写权限的目录重新启动程序。", e);
        }
    }
}
