package com.sysadminanywhere.client.directory;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.DeleteExchange;
import org.springframework.web.service.annotation.PutExchange;

import java.util.List;

public interface LdapCatalogClient {
    @GetExchange("/api/{provider}/users")
    DirectorySearchResult users(@PathVariable String provider, @RequestParam String query);

    @GetExchange("/api/{provider}/groups")
    DirectorySearchResult groups(@PathVariable String provider, @RequestParam String query);

    @GetExchange("/api/{provider}/groups/members")
    List<String> members(@PathVariable String provider, @RequestParam String group);

    @PutExchange("/api/freeipa/users/status")
    void setDisabled(@RequestParam String username, @RequestParam boolean disabled);

    @PutExchange("/api/freeipa/groups/members")
    void addMember(@RequestParam String group, @RequestParam String member, @RequestParam boolean nestedGroup);

    @DeleteExchange("/api/freeipa/groups/members")
    void removeMember(@RequestParam String group, @RequestParam String memberDn);
}
