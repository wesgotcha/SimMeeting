package com.simmeeting.service;

import com.simmeeting.exception.StorageException;
import com.simmeeting.exception.ValidationException;
import com.simmeeting.model.Role;
import com.simmeeting.util.JsonUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * 角色查询服务：使用 List 保持展示顺序，使用 Map 提供 O(1) 编号查找。
 */
public class RoleService {
    private final List<Role> roles;
    private final Map<String, Role> byId;

    public RoleService() {
        this(RoleCatalog.roles());
    }

    public RoleService(List<Role> roles) {
        this.roles = List.copyOf(roles);
        this.byId = RoleCatalog.roleMap();
    }

    public List<Role> list() {
        return roles;
    }

    public Map<String, Role> byId() {
        return byId;
    }

    public Optional<Role> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byId.get(id.trim().toUpperCase(Locale.ROOT)));
    }

    public Role requireById(String id) throws ValidationException {
        return findById(id).orElseThrow(() -> new ValidationException(
                "角色编号无效：" + id + "。请输入 R01-R07 之间的编号（例如 R03）。"));
    }

    /**
     * 支持 /switch R03、/switch 3、/switch 王工、/switch 架构师 等写法。
     */
    public Optional<Role> resolve(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        String q = query.trim();
        String upper = q.toUpperCase(Locale.ROOT);
        if (byId.containsKey(upper)) {
            return Optional.of(byId.get(upper));
        }
        if (q.matches("\\d{1,2}")) {
            String id = String.format("R%02d", Integer.parseInt(q));
            return Optional.ofNullable(byId.get(id));
        }
        for (Role role : roles) {
            if (role.getName().equals(q) || role.getTitle().equals(q)
                    || role.getDisplayName().equalsIgnoreCase(q)
                    || role.getShortLabel().equals(q)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }

    public Role requireResolved(String query) throws ValidationException {
        return resolve(query).orElseThrow(() -> new ValidationException(
                "未找到角色“" + (query == null ? "" : query.trim())
                        + "”。请输入编号 R01-R07（或 1-7），例如 /switch R03。"));
    }

    /**
     * 将内置角色快照写入 data/roles.json，满足“保存角色”的持久化要求。
     */
    public void writeSnapshot(Path rolesFile) throws StorageException {
        try {
            Path parent = rolesFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(rolesFile, JsonUtil.GSON.toJson(roles) + System.lineSeparator(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new StorageException("无法写入角色数据文件：" + rolesFile
                    + "。请检查 data 目录的写权限后重启程序。", e);
        }
    }
}
