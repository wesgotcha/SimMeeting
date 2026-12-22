package com.simmeeting.service;

import com.simmeeting.exception.ValidationException;
import com.simmeeting.model.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleCatalogTest {
    @Test
    void catalogContainsSevenDistinctCompleteRoles() {
        List<Role> roles = RoleCatalog.roles();
        assertEquals(7, roles.size());
        Set<String> ids = new HashSet<>();
        Set<String> names = new HashSet<>();
        Set<String> v2Voices = new HashSet<>();
        Set<String> v3Voices = new HashSet<>();
        Set<String> v1Voices = new HashSet<>();
        for (Role role : roles) {
            assertTrue(ids.add(role.getId()), "角色编号必须唯一");
            assertTrue(names.add(role.getName()), "角色姓名必须唯一");
            assertTrue(role.getId().matches("R0[1-7]"));
            assertFalse(role.getTitle().isBlank());
            assertFalse(role.getGoal().isBlank());
            assertFalse(role.getSpeakingStyle().isBlank());
            assertFalse(role.getBlindSpot().isBlank());
            assertTrue(role.getConcerns().size() >= 3, role.getName() + " 应有关注点");
            assertTrue(role.getTypicalPhrases().size() >= 2, role.getName() + " 应有典型表达");
            assertTrue(role.getV3VoiceId().startsWith("multi_"));
            assertTrue(role.getV2VoiceId().endsWith("_uranus_bigtts"));
            assertTrue(role.getColorHex().startsWith("#"));
            assertTrue(v2Voices.add(role.getV2VoiceId()), "7 个角色应映射不同 TTS 2.0 音色");
            assertTrue(v3Voices.add(role.getV3VoiceId()), "7 个角色应映射不同 TTS 3.0 音色");
            assertTrue(v1Voices.add(role.getV1VoiceId()), "7 个角色应映射不同 TTS V1 音色");
        }
        assertEquals(7, v2Voices.size());
        assertEquals(7, v3Voices.size());
        assertEquals(7, v1Voices.size());
    }

    @Test
    void roleFieldsMatchSpecificationTable() {
        Role r01 = RoleCatalog.roles().get(0);
        assertEquals("R01", r01.getId());
        assertEquals("张岚", r01.getName());
        assertEquals("产品负责人", r01.getTitle());
        assertTrue(r01.getConcerns().contains("验收标准"));

        Role r03 = RoleCatalog.roles().get(2);
        assertEquals("王工", r03.getName());
        assertEquals("架构师", r03.getTitle());
        assertTrue(r03.getSpeakingStyle().contains("约束"));

        Role r06 = RoleCatalog.roles().get(5);
        assertEquals("孙悦", r06.getName());
        assertEquals("测试工程师", r06.getTitle());
        assertTrue(r06.getSpeakingStyle().contains("预期结果"));

        Role r07 = RoleCatalog.roles().get(6);
        assertEquals("何总", r07.getName());
        assertEquals("客户代表", r07.getTitle());
    }

    @Test
    void roleServiceResolvesBySeveralForms() throws Exception {
        RoleService service = new RoleService();
        assertEquals("R03", service.resolve("R03").map(Role::getId).orElseThrow());
        assertEquals("R03", service.resolve("r03").map(Role::getId).orElseThrow());
        assertEquals("R03", service.resolve("3").map(Role::getId).orElseThrow());
        assertEquals("R03", service.resolve("王工").map(Role::getId).orElseThrow());
        assertEquals("R03", service.resolve("架构师").map(Role::getId).orElseThrow());
        assertEquals("R03", service.requireResolved("王工").getId());
        Optional<Role> missing = service.resolve("R99");
        assertTrue(missing.isEmpty());
        ValidationException e = assertThrows(ValidationException.class, () -> service.requireById("R99"));
        assertTrue(e.getDisplayMessage().contains("R01-R07"));
    }

    @Test
    void rolesAreImmutableToCallers() {
        Role role = new Role("R99", "测试", "岗位", "目标", List.of("A"), "风格", "盲区",
                List.of("口头禅"), "#000000", "v2", "v3", "v1");
        assertEquals(List.of("A"), role.getConcerns());
        assertThrows(UnsupportedOperationException.class, () -> role.getConcerns().add("B"));
        assertThrows(UnsupportedOperationException.class, () -> RoleCatalog.roles().add(role));
    }
}
