package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyLinkDto;
import org.junit.jupiter.api.Test;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GroupPolicyLinksTest {
    @Test
    void preservesLinkOrderAndDecodesOptions() {
        String target = "OU=Computers,DC=example,DC=com";
        String first = "CN={E199500F-7ACC-4EFD-B3E7-CD5E4BEF28D2},CN=Policies,CN=System,DC=example,DC=com";
        String second = first.replace("E199500F", "E199500A");
        String third = first.replace("E199500F", "E199500B");

        assertEquals(List.of(
                new GroupPolicyLinkDto(first, target, 1, true, true),
                new GroupPolicyLinkDto(second, target, 2, false, false),
                new GroupPolicyLinkDto(third, target, 3, true, false)
        ), LdapService.parseGroupPolicyLinks(target,
                "[LDAP://" + first + ";2][ldap://" + second + ";1][LDAP://" + third + ";0]"));
    }

    @Test
    void reordersAndUpdatesOneLinkWithoutChangingOtherEntries() throws Exception {
        Dn first = new Dn("CN=first,CN=Policies,DC=example");
        Dn second = new Dn("CN=second,CN=Policies,DC=example");
        String initial = "[LDAP://" + first + ";4][ldap://" + second + ";0]";
        String moved = LdapService.changePolicyLinkValue(initial, first, false, 2, false, true);
        assertEquals("[ldap://" + second + ";0][LDAP://" + first + ";7]", moved);
        assertEquals("[ldap://" + second + ";0]",
                LdapService.changePolicyLinkValue(moved, first, true, 0, true, false));
        assertEquals(moved, LdapService.changePolicyLinkValue(moved, first, false, 2, false, true));
    }

    @Test
    void refusesToOverwriteUnrecognizedLinkData() throws Exception {
        Dn policy = new Dn("CN=policy,CN=Policies,DC=example");
        assertThrows(ResponseStatusException.class,
                () -> LdapService.changePolicyLinkValue("[unrecognized]", policy, false, 1, true, false));
    }

    @Test
    void updatesOptionBitsWithoutRemovingUnrelatedFlags() {
        assertEquals(6, LdapService.updateOptionBit(7, 1, false));
        assertEquals(5, LdapService.updateOptionBit(4, 1, true));
        assertEquals(4, LdapService.updateOptionBit(6, 2, false));
    }

    @Test
    void handlesEmptyLinks() {
        assertEquals(List.of(), LdapService.parseGroupPolicyLinks("DC=example,DC=com", " "));
    }
}
