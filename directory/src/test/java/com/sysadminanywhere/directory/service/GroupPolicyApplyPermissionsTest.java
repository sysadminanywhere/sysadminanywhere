package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.ApplyPermissions;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.ApplyPermissions.Rule;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.EffectiveApply;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GroupPolicyApplyPermissionsTest {
    private static final String APPLY = "8ffdacedb3ffd111b41d00a0c968f939";
    private static final String AUTHENTICATED_USERS = "01010000000000050b000000";

    @Test
    void retainsApplicableAllowAndDenyEntriesInAclOrder() {
        var permissions = GroupPolicyApplyPermissions.read(descriptor(
                "0110140000010000" + AUTHENTICATED_USERS,
                "050028000001000001000000" + APPLY + AUTHENTICATED_USERS,
                "050828000001000001000000" + APPLY + AUTHENTICATED_USERS,
                "050028000001000001000000" + "00000000000000000000000000000000" + AUTHENTICATED_USERS));
        assertEquals(ApplyPermissions.Status.AVAILABLE, permissions.status());
        assertEquals(List.of(new Rule("S-1-5-11", false, true), new Rule("S-1-5-11", true, false)),
                permissions.rules());
    }

    @Test
    void evaluatesTheFirstApplicableEntryAcrossGroupSids() {
        var allow = new Rule("S-1-5-21-100", true, true);
        var deny = new Rule("S-1-5-21-200", false, false);
        var token = Set.of(allow.sid(), deny.sid());
        var available = ApplyPermissions.Status.AVAILABLE;

        assertEquals(EffectiveApply.DENIED, GroupPolicyApplyPermissions.effective(
                new ApplyPermissions(available, List.of(deny, allow)), token));
        assertEquals(EffectiveApply.ALLOWED, GroupPolicyApplyPermissions.effective(
                new ApplyPermissions(available, List.of(allow, deny)), token));
        assertEquals(EffectiveApply.ALLOWED, GroupPolicyApplyPermissions.effective(
                new ApplyPermissions(available, List.of(deny, allow)), Set.of(allow.sid())));
        assertEquals(EffectiveApply.DENIED, GroupPolicyApplyPermissions.effective(
                new ApplyPermissions(available, List.of()), token));
        assertEquals(EffectiveApply.UNAVAILABLE, GroupPolicyApplyPermissions.effective(
                new ApplyPermissions(ApplyPermissions.Status.PARTIAL, List.of(allow)), token));
        assertEquals(EffectiveApply.UNAVAILABLE, GroupPolicyApplyPermissions.effective(
                new ApplyPermissions(available, List.of(allow)), Set.of()));
    }

    @Test
    void distinguishesEmptyUnavailablePartialAndInvalidData() {
        assertEquals(ApplyPermissions.Status.UNAVAILABLE, GroupPolicyApplyPermissions.read(null).status());
        assertEquals(ApplyPermissions.Status.NO_DACL, GroupPolicyApplyPermissions.read(
                HexFormat.of().parseHex("0100008000000000000000000000000000000000")).status());
        assertEquals(ApplyPermissions.Status.AVAILABLE, GroupPolicyApplyPermissions.read(descriptor()).status());
        assertEquals(ApplyPermissions.Status.PARTIAL, GroupPolicyApplyPermissions.read(
                descriptor("0900140000010000" + AUTHENTICATED_USERS)).status());
        assertEquals(ApplyPermissions.Status.INVALID, GroupPolicyApplyPermissions.read(
                descriptor("0500280000010000")).status());
    }

    private static byte[] descriptor(String... aces) {
        byte[] entries = HexFormat.of().parseHex(String.join("", aces));
        return ByteBuffer.allocate(28 + entries.length).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 1).put((byte) 0).putShort((short) 0x8004)
                .putInt(0).putInt(0).putInt(0).putInt(20)
                .put((byte) 4).put((byte) 0).putShort((short) (8 + entries.length))
                .putShort((short) aces.length).putShort((short) 0).put(entries).array();
    }
}
