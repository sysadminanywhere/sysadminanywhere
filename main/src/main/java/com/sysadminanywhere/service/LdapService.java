package com.sysadminanywhere.service;

import com.sysadminanywhere.common.PageResponse;

import com.sysadminanywhere.client.directory.LdapServiceClient;
import com.sysadminanywhere.common.directory.dto.AuditDto;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.SearchDto;
import com.sysadminanywhere.common.directory.dto.BulkGroupMembershipDto;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.common.directory.dto.BulkMoveDto;
import com.sysadminanywhere.common.directory.dto.ChangeJournalDto;
import com.sysadminanywhere.common.directory.dto.DomainHealthDto;
import com.sysadminanywhere.common.directory.model.Container;
import com.sysadminanywhere.common.directory.model.Containers;
import com.sysadminanywhere.common.directory.model.UserAccountControls;
import com.sysadminanywhere.domain.SearchScope;
import com.sysadminanywhere.model.Entry;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitRequest;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitDescription;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitLocation;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LdapService {

    private final LdapServiceClient ldapServiceClient;

    private EntryDto rootDse;

    private final String ContainerMicrosoft = "B:32:F4BE92A4C777485E878E9421D53087DB:";                 //NOSONAR CN=Microsoft,CN=Program Data,DC=example,DC=com
    private final String ContainerProgramData = "B:32:09460C08AE1E4A4EA0F64AEE7DAA1E5A:";               //NOSONAR CN=Program Data,DC=example,DC=com
    private final String ContainerForeignSecurityPrincipals = "B:32:22B70C67D56E4EFB91E9300FCA3DC1AA:"; //NOSONAR CN=ForeignSecurityPrincipals,DC=example,DC=com
    private final String ContainerDeletedObjects = "B:32:18E2EA80684F11D2B9AA00C04F79F805:";            //NOSONAR CN=Deleted Objects,DC=example,DC=com
    private final String ContainerInfrastructure = "B:32:2FBAC1870ADE11D297C400C04FD8D5CD:";            //NOSONAR CN=Infrastructure,DC=example,DC=com
    private final String ContainerLostAndFound = "B:32:AB8153B7768811D1ADED00C04FD8D5CD:";              //NOSONAR CN=LostAndFound,DC=example,DC=com
    private final String ContainerSystem = "B:32:AB1D30F3768811D1ADED00C04FD8D5CD:";                    //NOSONAR CN=System,DC=example,DC=com
    private final String ContainerDomainControllers = "B:32:A361B2FFFFD211D1AA4B00C04FD7D83A:";         //NOSONAR OU=Domain Controllers,DC=example,DC=com
    private final String ContainerComputers = "B:32:AA312825768811D1ADED00C04FD8D5CD:";                 //NOSONAR CN=Computers,DC=example,DC=com
    private final String ContainerUsers = "B:32:A9D1CA15768811D1ADED00C04FD8D5CD:";                     //NOSONAR CN=Users,DC=example,DC=com
    private final String ContainerNTDSQuotas = "B:32:6227F0AF1FC2410D8E3BB10615BB5B0F:";                //NOSONAR CN=NTDS Quotas,DC=example,DC=com

    @SneakyThrows
    public LdapService(LdapServiceClient ldapServiceClient) {
        this.ldapServiceClient = ldapServiceClient;
    }

    @SneakyThrows
    public String getBaseDn() {
        if (getRootDse() != null)
            return getRootDse().getAttributes().get("rootdomainnamingcontext").toString();
        else
            return "";
    }

    public String getDefaultNamingContext() {
        return getBaseDn();
    }

    public String getDomainName() {
        if (!getDefaultNamingContext().isEmpty())
            return getDefaultNamingContext().toUpperCase().replace("DC=", "").replace(",", ".").toLowerCase();
        else
            return "";
    }

    public EntryDto getRootDse() {
        try {
            if (rootDse == null) {
                rootDse = ldapServiceClient.getRootDse().getBody();
            }
            return rootDse;
        } catch (Exception e) {
            log.error("Error : {}", e.getMessage());
        }
        return null;
    }

    @Cacheable(value = "maxPwdAge")
    public long getMaxPwdAge() {
        var search = new SearchDto(getBaseDn(), "(objectClass=domain)", SearchScope.OBJECT.ordinal(), "maxPwdAge");
        return maxPwdAge(ldapServiceClient.getSearch(search).getBody());
    }

    public long getMaxPwdAgeDays() {
        return passwordAgeDays(getMaxPwdAge());
    }

    static long maxPwdAge(List<EntryDto> entries) {
        return Objects.requireNonNull(entries, "Directory returned no password policy response")
                .stream().map(entry -> getDirectoryAttribute(entry, "maxPwdAge"))
                .filter(Objects::nonNull).findFirst().map(Long::parseLong).orElse(0L);
    }

    static long passwordAgeDays(long intervals) {
        return Math.abs(intervals / 10_000_000L) / 86_400L;
    }

    static String getDirectoryAttribute(EntryDto entry, String name) {
        if (entry == null || entry.getAttributes() == null) return null;
        return entry.getAttributes().entrySet().stream().filter(item -> item.getKey().equalsIgnoreCase(name))
                .map(item -> Objects.toString(item.getValue(), null)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    public List<EntryDto> search(String filter) {
        return search(getBaseDn(), filter, SearchScope.SUBTREE, null);
    }

    public List<EntryDto> searchWithAttributes(String filter, String... attributes) {
        try {
            return ldapServiceClient.getSearch(new SearchDto(getBaseDn(), filter, SearchScope.SUBTREE.ordinal(), attributes)).getBody();
        } catch (Exception e) {
            return null;
        }
    }

    @SneakyThrows
    public List<EntryDto> search(String filter, SearchScope searchScope) {
        return search(getBaseDn(), filter, searchScope, null);
    }

    @SneakyThrows
    public List<EntryDto> search(String dn, String filter, SearchScope searchScope) {
        return search(dn, filter, searchScope, null);
    }

    @SneakyThrows
    public List<EntryDto> search(String dn, String filter, SearchScope searchScope, Sort sort) {
        try {
            return ldapServiceClient.getSearch(new SearchDto(dn, filter, searchScope.ordinal())).getBody();
        } catch (Exception e) {
            return null;
        }
    }

    public Page<Entry> search(int page, int size, String sort, String dn, String filter, SearchScope searchScope) {
        try {
            List<EntryDto> dtos = ldapServiceClient.getSearch(new SearchDto(dn, filter, searchScope.ordinal(),
                    "cn", "distinguishedname", "objectclass", "description", "showinadvancedviewonly", "useraccountcontrol")).getBody();

            List<Entry> list = new ArrayList<>();
            for (EntryDto dto : dtos) {
                if(!dto.getAttributes().containsKey("showinadvancedviewonly"))
                    list.add(convertToEntity(dto));
            }
            int start = page * size;
            int end = Math.min((start + size), list.size());

            if (start > list.size()) {
                return new PageImpl<>(Collections.emptyList(), PageRequest.of(page, size), list.size());
            }

            List<Entry> pageContent = list.subList(start, end);
            return new PageImpl<>(pageContent, PageRequest.of(page, size), list.size());
        } catch (Exception e) {
            return new PageImpl<>(new ArrayList<>(), PageRequest.of(page, size), 0);
        }
    }

    private Entry convertToEntity(EntryDto dto) {
        return Entry.builder()
                .cn(dto.getAttributes().get("cn").toString())
                .distinguishedName(dto.getAttributes().get("distinguishedname") != null
                        ? dto.getAttributes().get("distinguishedname").toString() : null)
                .type(getType(dto.getAttributes().get("objectclass")))
                .description(dto.getAttributes().get("description") != null ? dto.getAttributes().get("description").toString() : "")
                .disabled(isDisabled(dto))
                .build();
    }

    private boolean isDisabled(EntryDto dto) {
        Object objectClass = dto.getAttributes().get("objectclass");
        String type = getType(objectClass);
        Object accountControl = dto.getAttributes().get("useraccountcontrol");
        if (accountControl == null || !(type.equalsIgnoreCase("user") || type.equalsIgnoreCase("computer"))) {
            return false;
        }
        try {
            return (Integer.parseInt(accountControl.toString()) & UserAccountControls.ACCOUNTDISABLE.getValue()) != 0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private String getType(Object object) {
        if (object instanceof ArrayList<?> arrayList) {
            return arrayList.get(arrayList.size() - 1).toString();
        } else {
            return object.toString();
        }
    }

    public String getComputersContainer() {
        String result = getWellKnownObjects().stream().filter(c -> c.startsWith(ContainerComputers)).collect(Collectors.toList()).get(0);
        return result.replace(ContainerComputers, "");
    }

    public String getUsersContainer() {
        String result = getWellKnownObjects().stream().filter(c -> c.startsWith(ContainerUsers)).collect(Collectors.toList()).get(0);
        return result.replace(ContainerUsers, "");
    }

    public List<String> getWellKnownObjects() {
        List<String> list = new ArrayList<>();

        List<EntryDto> result = search("(objectclass=domain)", SearchScope.OBJECT);
        Optional<EntryDto> entry = result.stream().findFirst();

        if (entry.isPresent()) {
            Object attr = entry.get().getAttributes().get("wellknownobjects");
            if (attr instanceof List) {
                List<Object> lst = (List<Object>) attr;
                for (Object v : lst) {
                    list.add(v.toString());
                }
            }
        }

        return list;
    }

    public Boolean login(String userName, String password) {
        return false;
    }

    @CacheEvict(value = "containers", allEntries = true)
    public void createOrganizationalUnit(AdOrganizationalUnitRequest request) {
        ldapServiceClient.createOrganizationalUnit(request);
    }

    public void updateOrganizationalUnitDescription(String distinguishedName, String description) {
        ldapServiceClient.updateOrganizationalUnitDescription(distinguishedName,
                new AdOrganizationalUnitDescription(description));
    }

    @CacheEvict(value = "containers", allEntries = true)
    public String relocateOrganizationalUnit(String distinguishedName, AdOrganizationalUnitLocation location) {
        return ldapServiceClient.relocateOrganizationalUnit(distinguishedName, location);
    }

    @CacheEvict(value = "containers", allEntries = true)
    public void deleteEmptyOrganizationalUnit(String distinguishedName) {
        ldapServiceClient.deleteEmptyOrganizationalUnit(distinguishedName);
    }

    @Cacheable(value = "containers")
    public Containers getContainers() {
        Containers containers = new Containers();

        List<EntryDto> list = search("(objectclass=*)", SearchScope.ONELEVEL);
        for (EntryDto entry : list) {
            if (entry.getAttributes().get("name") != null
                    && (entry.getAttributes().get("showinadvancedviewonly") == null
                    || entry.getAttributes().get("showinadvancedviewonly").toString().equalsIgnoreCase("false"))) {

                Container container = new Container(entry.getAttributes().get("name").toString(), entry.getAttributes().get("distinguishedname").toString(), null);
                containers.getContainers().add(container);

                getChild(containers, container);
            }
        }

        return containers;
    }

    @SneakyThrows
    private void getChild(Containers containers, Container parent) {

        List<EntryDto> list = search(parent.getDistinguishedName(), "(objectclass=*)", SearchScope.ONELEVEL);
        for (EntryDto entry : list) {

            boolean organizationalUnit = false;
            Object attr = entry.getAttributes().get("objectclass");
            if (attr instanceof List) {
                List<Object> lst = (List<Object>) attr;
                for (Object v : lst) {
                    if (v.toString().equalsIgnoreCase("organizationalunit"))
                        organizationalUnit = true;
                }
            }

            if (entry.getAttributes().get("name") != null && organizationalUnit) {
                Container container = new Container(entry.getAttributes().get("name").toString(), entry.getAttributes().get("distinguishedname").toString(), parent);
                containers.getContainers().add(container);
                getChild(containers, container);
            }
        }
    }

    public Page<AuditDto> getAudit(Pageable pageable, Map<String, String> filters) {
        try {
            PageResponse<AuditDto> response = ldapServiceClient.getAudit(
                pageable.getPageNumber(),
                pageable.getPageSize(),
                pageable.getSort().toString(),
                filters
            ).getBody();
            return new PageImpl<>(response.content(), PageRequest.of(response.page(), response.size()), response.totalElements());
        } catch (Exception e) {
            return new PageImpl<>(new ArrayList<>(), pageable, 0);
        }
    }

    public List<AuditDto> getAuditList(Map<String, String> filters) {
        try {
            return ldapServiceClient.getAuditList(filters).getBody();
        } catch (Exception e) {
            return null;
        }
    }

    public boolean deleteMember(String dn, String group) {
        try {
            return Boolean.valueOf(ldapServiceClient.deleteMember(dn, group).getBody().toString());
        } catch (Exception e) {
            return false;
        }
    }

    public boolean addMember(String dn, String group) {
        try {
            return Boolean.valueOf(ldapServiceClient.addMember(dn, group).getBody().toString());
        } catch (Exception e) {
            return false;
        }
    }

    public List<ChangeJournalDto> getChangeHistory(Map<String, String> filters) {
        try {
            List<ChangeJournalDto> result = ldapServiceClient.getChangeHistory(filters).getBody();
            return result == null ? new ArrayList<>() : result;
        } catch (Exception exception) {
            return new ArrayList<>();
        }
    }

    public DomainHealthDto getDomainHealth() {
        try {
            return ldapServiceClient.getDomainHealth().getBody();
        } catch (Exception exception) {
            return new DomainHealthDto("ERROR", java.time.LocalDateTime.now(), List.of(
                    new DomainHealthDto.DomainHealthCheckDto("LDAP", "ERROR", exception.getMessage())));
        }
    }

    public BulkOperationResult bulkChangeMembers(List<String> memberDistinguishedNames, String groupDistinguishedName, boolean remove) {
        try {
            return ldapServiceClient.bulkChangeMembers(new BulkGroupMembershipDto(
                    memberDistinguishedNames, groupDistinguishedName, remove));
        } catch (Exception exception) {
            return new BulkOperationResult(0, memberDistinguishedNames == null
                    ? new ArrayList<>() : new ArrayList<>(memberDistinguishedNames));
        }
    }

    public BulkOperationResult bulkMove(List<String> distinguishedNames, String targetContainerDistinguishedName) {
        try {
            return ldapServiceClient.bulkMove(new BulkMoveDto(distinguishedNames, targetContainerDistinguishedName));
        } catch (Exception exception) {
            return new BulkOperationResult(0, distinguishedNames == null
                    ? new ArrayList<>() : new ArrayList<>(distinguishedNames));
        }
    }

}
