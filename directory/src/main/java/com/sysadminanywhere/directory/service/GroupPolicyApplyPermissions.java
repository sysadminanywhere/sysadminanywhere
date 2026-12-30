package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.ApplyPermissions;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.ApplyPermissions.Rule;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.ApplyPermissions.Status;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.EffectiveApply;
import org.apache.directory.api.ldap.codec.api.LdapApiServiceFactory;
import org.apache.directory.api.ldap.codec.controls.OpaqueControlFactory;
import org.apache.directory.api.ldap.model.message.controls.OpaqueControl;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

final class GroupPolicyApplyPermissions {
    private static final int SELF_RELATIVE = 0x8000;
    private static final int DACL_PRESENT = 0x0004;
    private static final int INHERIT_ONLY = 0x08;
    private static final int INHERITED = 0x10;
    private static final int CONTROL_ACCESS = 0x100;
    private static final int GENERIC_ALL = 0x10000000;
    private static final byte[] APPLY_GROUP_POLICY = HexFormat.of().parseHex("8ffdacedb3ffd111b41d00a0c968f939");
    private static final String SD_FLAGS_OID = "1.2.840.113556.1.4.801";

    private GroupPolicyApplyPermissions() {
    }

    static void registerControl() {
        var codec = LdapApiServiceFactory.getSingleton();
        codec.registerRequestControl(new OpaqueControlFactory(codec, SD_FLAGS_OID));
    }

    static OpaqueControl daclOnly() {
        var control = new OpaqueControl(SD_FLAGS_OID, true);
        control.setEncodedValue(new byte[]{0x30, 0x03, 0x02, 0x01, 0x04});
        return control;
    }

    static EffectiveApply effective(ApplyPermissions permissions, Set<String> tokenSids) {
        if (tokenSids.isEmpty()) return EffectiveApply.UNAVAILABLE;
        if (permissions.status() == Status.NO_DACL) return EffectiveApply.ALLOWED;
        if (permissions.status() != Status.AVAILABLE) return EffectiveApply.UNAVAILABLE;

        for (Rule rule : permissions.rules()) {
            if (tokenSids.contains(rule.sid())) {
                return rule.allowed() ? EffectiveApply.ALLOWED : EffectiveApply.DENIED;
            }
            if (requiresLogonContext(rule.sid())) return EffectiveApply.UNAVAILABLE;
        }
        return EffectiveApply.DENIED;
    }

    private static boolean requiresLogonContext(String sid) {
        return switch (sid) {
            case "S-1-3-4", "S-1-5-1", "S-1-5-2", "S-1-5-3", "S-1-5-4",
                    "S-1-5-6", "S-1-5-13", "S-1-5-14", "S-1-5-15",
                    "S-1-5-64-10", "S-1-5-64-14", "S-1-5-64-21" -> true;
            default -> sid.startsWith("S-1-5-5-") || sid.startsWith("S-1-18-");
        };
    }

    static String decodeSid(byte[] bytes) {
        return readSid(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN), 0, bytes.length);
    }

    static ApplyPermissions read(byte[] descriptor) {
        if (descriptor == null) return empty(Status.UNAVAILABLE);
        if (descriptor.length < 20 || descriptor[0] != 1) return empty(Status.INVALID);
        var buffer = ByteBuffer.wrap(descriptor).order(ByteOrder.LITTLE_ENDIAN);
        int flags = Short.toUnsignedInt(buffer.getShort(2));
        if ((flags & SELF_RELATIVE) == 0) return empty(Status.INVALID);
        int acl = buffer.getInt(16);
        if ((flags & DACL_PRESENT) == 0 || acl == 0) return empty(Status.NO_DACL);
        if (acl < 20 || acl > buffer.limit() - 8) return empty(Status.INVALID);
        int revision = buffer.get(acl);
        if (revision != 2 && revision != 4) return empty(Status.INVALID);
        int aclSize = Short.toUnsignedInt(buffer.getShort(acl + 2));
        if (aclSize < 8 || aclSize > buffer.limit() - acl) return empty(Status.INVALID);
        int end = acl + aclSize;
        int count = Short.toUnsignedInt(buffer.getShort(acl + 4));
        int position = acl + 8;
        boolean partial = false;
        var rules = new ArrayList<Rule>();

        for (int i = 0; i < count; i++) {
            if (position > end - 4) return empty(Status.INVALID);
            int type = Byte.toUnsignedInt(buffer.get(position));
            int aceFlags = Byte.toUnsignedInt(buffer.get(position + 1));
            int size = Short.toUnsignedInt(buffer.getShort(position + 2));
            if (size < 4 || size > end - position) return empty(Status.INVALID);
            int next = position + size;
            if ((aceFlags & INHERIT_ONLY) == 0) {
                if (type == 0 || type == 1 || type == 5 || type == 6) {
                    if (size < 8) return empty(Status.INVALID);
                    int sidOffset = matchingSidOffset(buffer, position, next, type == 5 || type == 6);
                    if (sidOffset < 0) return empty(Status.INVALID);
                    if (sidOffset != 0) {
                        String sid = readSid(buffer, sidOffset, next);
                        if (sid == null) return empty(Status.INVALID);
                        rules.add(new Rule(sid, type == 0 || type == 5, (aceFlags & INHERITED) != 0));
                    }
                } else {
                    partial = true;
                }
            }
            position = next;
        }
        return new ApplyPermissions(partial ? Status.PARTIAL : Status.AVAILABLE, List.copyOf(rules));
    }

    private static int matchingSidOffset(ByteBuffer buffer, int start, int end, boolean objectAce) {
        if ((buffer.getInt(start + 4) & (CONTROL_ACCESS | GENERIC_ALL)) == 0) return 0;
        if (!objectAce) return start + 8;
        if (end - start < 12) return -1;
        int objectFlags = buffer.getInt(start + 8);
        int offset = start + 12;
        if ((objectFlags & 1) != 0) {
            if (offset > end - 16) return -1;
            if (!Arrays.equals(buffer.array(), offset, offset + 16,
                    APPLY_GROUP_POLICY, 0, APPLY_GROUP_POLICY.length)) return 0;
            offset += 16;
        }
        if ((objectFlags & 2) != 0) offset += 16;
        return offset;
    }

    private static String readSid(ByteBuffer buffer, int offset, int end) {
        if (offset > end - 8 || buffer.get(offset) != 1) return null;
        int count = Byte.toUnsignedInt(buffer.get(offset + 1));
        if (count > 15 || count * 4 > end - offset - 8) return null;
        long authority = 0;
        for (int i = 2; i < 8; i++) authority = (authority << 8) | Byte.toUnsignedInt(buffer.get(offset + i));
        var sid = new StringBuilder("S-1-").append(authority);
        for (int i = 0; i < count; i++) sid.append('-').append(Integer.toUnsignedLong(buffer.getInt(offset + 8 + i * 4)));
        return sid.toString();
    }

    private static ApplyPermissions empty(Status status) {
        return new ApplyPermissions(status, List.of());
    }
}
