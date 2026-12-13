package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.LoopbackMode;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.PolicySource;
import com.sysadminanywhere.common.directory.dto.GroupPolicyLinkDto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GroupPolicyLoopbackTest {
    private final GroupPolicyLinkDto userLink = new GroupPolicyLinkDto("CN=User", "OU=Users", 1, true, false);
    private final GroupPolicyLinkDto computerLink = new GroupPolicyLinkDto("CN=Computer", "OU=Computers", 1, true, false);
    private final GroupPolicyLinkDto domainLink = new GroupPolicyLinkDto("CN=Domain", "DC=example", 1, true, false);
    private final GroupPolicyLinkDto enforcedLink = new GroupPolicyLinkDto("CN=Enforced", "DC=example", 2, true, true);

    @Test
    void showsProcessingOrderForSelectedComputerAndInheritanceOrderForTargetAlone() {
        var site = new GroupPolicyLinkDto("CN=Site", "CN=Site,CN=Sites", 1, true, false);
        var input = List.of(computerLink, domainLink, enforcedLink, site);

        assertEquals(input, LdapService.reportTargetLinks(input, false).stream()
                .map(LdapService.ScopedPolicyLink::link).toList());
        assertEquals(List.of(site, domainLink, computerLink, enforcedLink),
                LdapService.reportTargetLinks(input, true).stream()
                        .map(LdapService.ScopedPolicyLink::link).toList());
    }

    @Test
    void mergeAppendsTheComputerPassInProcessingOrder() {
        var result = LdapService.loopbackLinks(LoopbackMode.MERGE,
                List.of(userLink, domainLink), List.of(computerLink, domainLink, enforcedLink));

        assertEquals(List.of(domainLink, userLink, domainLink, computerLink, enforcedLink),
                result.stream().map(LdapService.ScopedPolicyLink::link).toList());
        assertEquals(List.of(PolicySource.USER, PolicySource.USER, PolicySource.COMPUTER,
                        PolicySource.COMPUTER, PolicySource.COMPUTER),
                result.stream().map(LdapService.ScopedPolicyLink::source).toList());
    }

    @Test
    void matchesGpmcLinksToPoliciesRegardlessOfDnCase() {
        String policy = "CN={752B45E2-3626-4F21-8896-422D0CF140FC},CN=Policies,CN=System,DC=example,DC=com";
        String link = "cn={752b45e2-3626-4f21-8896-422d0cf140fc},cn=policies,cn=system,DC=example,DC=com";

        var key = LdapService.policyDnKey(policy);
        assertNotNull(key);
        assertEquals(key, LdapService.policyDnKey(link));
    }

    @Test
    void replaceOnlyIncludesTheComputerPass() {
        var result = LdapService.loopbackLinks(LoopbackMode.REPLACE, List.of(userLink), List.of(computerLink));

        assertEquals(List.of(new LdapService.ScopedPolicyLink(computerLink, PolicySource.COMPUTER)), result);
    }
}
