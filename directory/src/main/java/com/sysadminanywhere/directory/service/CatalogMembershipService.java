package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.CatalogMembershipReport;
import com.sysadminanywhere.common.directory.dto.CatalogMembershipReport.Row;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.message.SearchRequestImpl;
import org.apache.directory.api.ldap.model.message.SearchResultEntry;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.springframework.stereotype.Service;

import javax.naming.ldap.LdapName;
import java.util.*;

@Service
public class CatalogMembershipService {
    private static final int GROUP_LIMIT = 1000;
    private static final int EDGE_LIMIT = 50000;
    private static final int ROW_LIMIT = 100000;
    private final LdapService ldap;
    private final OpenLdapProfile open;
    private final FreeIpaProfile ipa;

    public CatalogMembershipService(LdapService ldap, OpenLdapProfile open, FreeIpaProfile ipa) {
        this.ldap = ldap;
        this.open = open;
        this.ipa = ipa;
    }

    public CatalogMembershipReport report() {
        return ldap.executeAsCatalogUser(this::read);
    }

    record Group(String name, LdapName dn, boolean posix, List<String> members) {}

    private static CatalogMembershipReport incomplete() {
        return new CatalogMembershipReport(List.of(), true);
    }

    private CatalogMembershipReport read(LdapConnection connection) throws Exception {
        boolean ol = open.enabled();
        var request = new SearchRequestImpl();
        request.setBase(ol ? open.groupsDn() : ipa.groupsDn());
        request.setScope(ol && open.nested(true) ? SearchScope.SUBTREE : SearchScope.ONELEVEL);
        request.setFilter(ol ? "(|(objectClass=groupOfNames)(objectClass=groupOfUniqueNames)(objectClass=posixGroup))"
                : "(objectClass=groupOfNames)");
        request.setTimeLimit(20);
        request.setSizeLimit(GROUP_LIMIT + 1);
        request.addAttributes("cn", "objectClass", "member", "uniqueMember", "memberUid");
        var graph = new LinkedHashMap<LdapName, Group>();
        int edges = 0;
        try (var cursor = connection.search(request)) {
            while (cursor.next()) {
                if (!(cursor.get() instanceof SearchResultEntry hit) || graph.size() >= GROUP_LIMIT) return incomplete();
                var entry = hit.getEntry();
                var cn = entry.get("cn");
                String attribute = ol ? OpenLdapProfile.catalogMemberAttribute(entry) : "member";
                if (attribute == null || cn == null || cn.size() != 1 || cn.getString().isBlank()) return incomplete();
                boolean posix = "memberUid".equals(attribute);
                var members = new ArrayList<String>();
                var values = entry.get(attribute);
                if (values != null) {
                    for (var value : values) {
                        if (++edges > EDGE_LIMIT || value.getString().isBlank()) return incomplete();
                        members.add(value.getString());
                    }
                }
                if (ol && !posix && members.isEmpty()) return incomplete();
                var dn = new LdapName(entry.getDn().getName());
                if (graph.put(dn, new Group(cn.getString(), dn, posix, members)) != null) return incomplete();
            }
            if (cursor.getSearchResultDone().getLdapResult().getResultCode() != ResultCodeEnum.SUCCESS) return incomplete();
        }
        // Check every distinct referenced DN once, under the caller's ACL, after closing the search cursor.
        var base = new LdapName((ol ? open.usersDn() : ipa.usersDn()).getName());
        var checked = new HashSet<LdapName>();
        for (var group : graph.values()) {
            if (group.posix()) continue;
            for (String value : group.members()) {
                var dn = new LdapName(value);
                if (graph.containsKey(dn) || !checked.add(dn)) continue;
                if (checked.size() > 5000 || !dn.startsWith(base) || dn.size() <= base.size()
                        || !OpenLdapProfile.objectClass(connection.lookup(new Dn(value), "objectClass"),
                        ol ? open.userObjectClass() : "posixAccount")) return incomplete();
            }
        }
        return expand(graph);
    }

    static CatalogMembershipReport expand(Map<LdapName, Group> graph) throws Exception {
        var rows = new ArrayList<Row>();
        int visits = 0;
        for (Group root : graph.values()) {
            var queue = new ArrayDeque<Group>();
            var visited = new HashSet<LdapName>();
            var users = new HashSet<LdapName>();
            var logins = new HashSet<String>();
            queue.add(root);
            visited.add(root.dn());
            if (root.members().isEmpty()) {
                if (rows.size() >= ROW_LIMIT) return incomplete();
                rows.add(new Row(root.name(), root.dn().toString(), "DIRECT", "NO_VISIBLE_MEMBERS", ""));
                continue;
            }
            while (!queue.isEmpty()) {
                var group = queue.removeFirst();
                for (String value : group.members()) {
                    if (++visits > 1000000) return incomplete();
                    LdapName dn = group.posix() ? null : new LdapName(value);
                    Group nested = dn == null ? null : graph.get(dn);
                    String type = nested != null ? "GROUP" : group.posix() ? "UID" : "USER";
                    if (group == root) rows.add(new Row(root.name(), root.dn().toString(), "DIRECT", type, value));
                    if (nested != null) {
                        if (visited.add(dn)) queue.addLast(nested);
                    } else if (group.posix() ? logins.add(value) : users.add(dn)) {
                        rows.add(new Row(root.name(), root.dn().toString(), "EFFECTIVE", type, value));
                    }
                    if (rows.size() > ROW_LIMIT) return incomplete();
                }
            }
        }
        return new CatalogMembershipReport(rows, false);
    }
}
