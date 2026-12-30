package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.Applicability;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.EffectiveApply;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.WmiFilter.Status;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GroupPolicyApplicabilityTest {
    @Test
    void doesNotInferAnApplicableSectionFromMissingVersionAndExtensions() {
        assertEquals(Applicability.UNDETERMINED,
                LdapService.evaluateSectionApplicability(true, null, null, EffectiveApply.ALLOWED, Status.MATCH));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateSectionApplicability(false, null, null, EffectiveApply.ALLOWED, Status.MATCH));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateSectionApplicability(true, null, null, EffectiveApply.DENIED, Status.MATCH));
        assertEquals(Applicability.APPLIES,
                LdapService.evaluateSectionApplicability(true, null, "[{extension}{editor}]", EffectiveApply.ALLOWED, Status.MATCH));
    }

    @Test
    void excludesEmptySectionsEvenWhenRightsAndWmiAllowThem() {
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateSectionApplicability(true, 0, null, EffectiveApply.ALLOWED, Status.MATCH));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateSectionApplicability(true, 0, " ", EffectiveApply.ALLOWED, Status.NOT_REPORTED));
        assertEquals(Applicability.APPLIES,
                LdapService.evaluateSectionApplicability(true, 0, "[{extension}{editor}]", EffectiveApply.ALLOWED, Status.MATCH));
        assertEquals(Applicability.APPLIES,
                LdapService.evaluateSectionApplicability(true, 2, null, EffectiveApply.ALLOWED, Status.MATCH));
    }

    @Test
    void requiresAnEnabledSectionAndPassingFilters() {
        assertEquals(Applicability.APPLIES,
                LdapService.evaluateApplicability(true, EffectiveApply.ALLOWED, Status.MATCH));
        assertEquals(Applicability.APPLIES,
                LdapService.evaluateApplicability(true, EffectiveApply.ALLOWED, Status.NOT_REPORTED));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateApplicability(false, EffectiveApply.ALLOWED, Status.MATCH));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateApplicability(true, EffectiveApply.DENIED, Status.MATCH));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateApplicability(true, EffectiveApply.ALLOWED, Status.NO_MATCH));
    }

    @Test
    void preservesIndeterminateResultsUntilAFilterRulesOutApplicability() {
        assertEquals(Applicability.UNDETERMINED,
                LdapService.evaluateApplicability(true, EffectiveApply.ALLOWED, Status.EVALUATION_FAILED));
        assertEquals(Applicability.UNDETERMINED,
                LdapService.evaluateApplicability(true, EffectiveApply.UNAVAILABLE, Status.MATCH));
        assertEquals(Applicability.UNDETERMINED,
                LdapService.evaluateApplicability(null, EffectiveApply.ALLOWED, Status.NOT_REPORTED));
        assertEquals(Applicability.DOES_NOT_APPLY,
                LdapService.evaluateApplicability(true, EffectiveApply.DENIED, Status.EVALUATION_FAILED));
    }
}
