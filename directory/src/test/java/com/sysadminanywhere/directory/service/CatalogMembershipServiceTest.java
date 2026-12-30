package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.directory.service.CatalogMembershipService.Group;
import org.junit.jupiter.api.Test;

import javax.naming.ldap.LdapName;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CatalogMembershipServiceTest {
    @Test
    void countsGroupsWithoutVisibleMembersAgainstTheSameRowLimit() throws Exception {
        var graph = new java.util.LinkedHashMap<LdapName, Group>();
        var staff = new LdapName("cn=staff,dc=test");
        var users = java.util.stream.IntStream.range(0, 50_000).mapToObj(i -> "user" + i).toList();
        graph.put(staff, new Group("staff", staff, true, users));
        var full = CatalogMembershipService.expand(graph);
        assertFalse(full.partial());
        assertEquals(100_000, full.rows().size());

        var empty = new LdapName("cn=empty,dc=test");
        graph.put(empty, new Group("empty", empty, true, List.of()));
        var overflow = CatalogMembershipService.expand(graph);
        assertTrue(overflow.partial());
        assertTrue(overflow.rows().isEmpty());
    }

    @Test
    void walksCyclesOnceAndKeepsDirectGroupsSeparateFromEffectiveUsers() throws Exception {
        var a = new LdapName("cn=a,dc=test");
        var b = new LdapName("cn=b,dc=test");
        var c = new LdapName("cn=c,dc=test");
        var graph = Map.of(a, new Group("a", a, false, List.of(b.toString(), "uid=Alice,dc=test")),
                b, new Group("b", b, false, List.of(a.toString(), c.toString(), "uid=alice,dc=test")),
                c, new Group("c", c, true, List.of("bob")));
        var report = CatalogMembershipService.expand(graph);
        assertFalse(report.partial());
        var rows = report.rows().stream().filter(r -> r.group().equals("a")).toList();
        assertEquals(4, rows.size());
        assertTrue(rows.stream().anyMatch(r -> r.type().equals("GROUP") && r.scope().equals("DIRECT")));
        assertTrue(rows.stream().anyMatch(r -> r.member().equals("bob") && r.scope().equals("EFFECTIVE")));
        assertEquals(1, rows.stream().filter(r -> r.type().equals("USER") && r.scope().equals("EFFECTIVE")).count());
    }

    @Test
    void doesNotAssertThatMissingOptionalValuesProveAnEmptyGroup() throws Exception {
        var dn = new LdapName("cn=staff,dc=test");
        var result = CatalogMembershipService.expand(Map.of(dn, new Group("staff", dn, true, List.of())));
        assertEquals("NO_VISIBLE_MEMBERS", result.rows().getFirst().type());
    }
}
