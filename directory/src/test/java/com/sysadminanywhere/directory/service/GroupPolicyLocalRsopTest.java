package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.Applicability;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.PolicySource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GroupPolicyLocalRsopTest {
    @Test
    void reportsTheObservedLocalPolicyWithoutAnAdLink() {
        var row = GroupPolicyLocalRsop.localPolicy("computer|APPLIES|true|2|1", false);

        assertEquals(PolicySource.LOCAL, row.source());
        assertEquals(Applicability.APPLIES, row.computerApplicability());
        assertEquals(Boolean.TRUE, row.computerEnabled());
        assertEquals(2, row.computerVersion());
        assertNull(row.link());
        assertNull(row.computerEffectiveApply());
        assertNull(row.applicability());
    }

    @Test
    void distinguishesAnExcludedLocalPolicyFromUnavailableResults() {
        assertEquals(Applicability.DOES_NOT_APPLY,
                GroupPolicyLocalRsop.localPolicy("computer|DOES_NOT_APPLY|||0", false).computerApplicability());
        assertEquals(Applicability.UNDETERMINED,
                GroupPolicyLocalRsop.localPolicy("", false).computerApplicability());
    }

    @Test
    void reportsUserAndComputerSectionsIndependently() {
        var row = GroupPolicyLocalRsop.localPolicy("computer|APPLIES|true|2|1\r\nuser|DOES_NOT_APPLY|true|0|0", true);
        assertEquals(Applicability.DOES_NOT_APPLY, row.applicability());
        assertEquals(0, row.userVersion());
        assertEquals(0, row.localUserApplications());
        assertEquals(2, GroupPolicyLocalRsop.localPolicy("user|APPLIES|true|1|2", true).localUserApplications());
        assertEquals(Boolean.TRUE, row.userEnabled());
        assertEquals(Applicability.APPLIES, row.computerApplicability());
        assertEquals(2, row.computerVersion());

        assertEquals(Applicability.UNDETERMINED,
                GroupPolicyLocalRsop.localPolicy("computer|APPLIES|true|2|1", true).applicability());
    }
}
