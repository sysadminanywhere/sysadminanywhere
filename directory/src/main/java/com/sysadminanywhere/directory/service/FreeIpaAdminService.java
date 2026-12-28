package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.sysadminanywhere.common.directory.dto.FreeIpaPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaKerberosPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaHbacDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.Map;

@Slf4j
@Service
public class FreeIpaAdminService {
    private final FreeIpaProfile profile;
    private final LdapService ldap;
    private final ObjectMapper json;
    private final URI origin;
    private final HttpClient http;

    public FreeIpaAdminService(FreeIpaProfile profile, LdapService ldap, ObjectMapper json,
                               @Value("${directory.freeipa.api-url}") String apiUrl,
                               @Value("${ldap.host.server:localhost}") String ldapHost) {
        this.profile = profile;
        this.ldap = ldap;
        this.json = json;
        origin = profile.enabled() ? httpsOrigin(apiUrl.isBlank() ? "https://" + ldapHost : apiUrl) : null;
        http = profile.enabled() ? HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build() : null;
    }

    public FreeIpaPasswordPolicyDto.Listing passwordPolicies(Authentication actor) {
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "pwpolicy_find", List.of(), Map.of());
            if (!result.path("result").isArray()) throw new IOException("Invalid FreeIPA password policy list");
            List<FreeIpaPasswordPolicyDto> policies = new ArrayList<>();
            for (var entry : result.path("result")) policies.add(decodePasswordPolicy(entry));
            if (policies.stream().noneMatch(policy -> globalPolicy(policy.name()))) {
                policies.addFirst(decodePasswordPolicy(rpc(cookie, "pwpolicy_show", List.of(), Map.of()).path("result")));
            }
            return new FreeIpaPasswordPolicyDto.Listing(policies, result.path("truncated").asBoolean());
        });
    }

    public FreeIpaPasswordPolicyDto effectivePasswordPolicy(Authentication actor, String username) {
        return executeResult(actor, cookie -> decodePasswordPolicy(
                rpc(cookie, "pwpolicy_show", List.of(), Map.of("user", userName(username))).path("result")));
    }

    public void savePasswordPolicy(Authentication actor, String name, Map<String, Integer> settings, boolean create) {
        String group = groupName(name);
        boolean global = globalPolicy(group);
        validatePasswordPolicy(settings, global, create);
        String method = create ? "pwpolicy_add" : "pwpolicy_mod";
        List<String> args = global ? List.of() : List.of(group);
        execute(actor, cookie -> {
            try {
                decodePasswordPolicy(rpc(cookie, method, args, settings).path("result"));
            } catch (IpaError exception) {
                if (create || !exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), group);
    }

    public void deletePasswordPolicy(Authentication actor, String name) {
        String group = groupName(name);
        if (globalPolicy(group)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The global policy cannot be deleted");
        }
        mutate(actor, "pwpolicy_del", group, Map.of());
    }

    static void validatePasswordPolicy(Map<String, Integer> settings, boolean global, boolean create) {
        if (settings == null || settings.isEmpty()
                || !FreeIpaPasswordPolicyDto.FIELDS.containsAll(settings.keySet())
                || settings.values().stream().anyMatch(value -> value == null || value < 0)
                || (global && (create || settings.containsKey("cospriority")))
                || (create && !settings.containsKey("cospriority"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid password policy settings");
        }
    }

    static FreeIpaPasswordPolicyDto decodePasswordPolicy(JsonNode entry) throws IOException {
        String name = policyAttribute(entry, "cn").asText();
        if (name.isBlank()) throw new IOException("FreeIPA password policy did not include a name");
        Map<String, Integer> values = new LinkedHashMap<>();
        try {
            for (String key : FreeIpaPasswordPolicyDto.FIELDS) {
                Integer value = policyInteger(entry, key);
                if (value != null) values.put(key, value);
            }
        } catch (NumberFormatException exception) {
            throw new IOException("Invalid FreeIPA password policy option", exception);
        }
        return new FreeIpaPasswordPolicyDto(name, values);
    }

    private static JsonNode policyAttribute(JsonNode entry, String key) {
        var value = entry.path(key);
        return value.isArray() ? value.path(0) : value;
    }

    private static boolean globalPolicy(String name) {
        return FreeIpaPasswordPolicyDto.GLOBAL.equalsIgnoreCase(name);
    }

    public FreeIpaKerberosPolicyDto kerberosPolicy(Authentication actor, String username) {
        List<String> args = kerberosArgs(username);
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "krbtpolicy_show", args, Map.of()).path("result");
            if (!result.isObject()) throw new IOException("Invalid FreeIPA Kerberos policy");
            try {
                return new FreeIpaKerberosPolicyDto(policyInteger(result, "krbmaxticketlife"),
                        policyInteger(result, "krbmaxrenewableage"));
            } catch (NumberFormatException exception) {
                throw new IOException("Invalid FreeIPA Kerberos policy interval", exception);
            }
        });
    }

    public void saveKerberosPolicy(Authentication actor, String username, FreeIpaKerberosPolicyDto policy) {
        Map<String, Integer> options = new LinkedHashMap<>();
        if (policy.lifetimeSeconds() != null) options.put("krbmaxticketlife", policy.lifetimeSeconds());
        if (policy.renewableSeconds() != null) options.put("krbmaxrenewableage", policy.renewableSeconds());
        if (options.isEmpty() || options.values().stream().anyMatch(value -> value < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Kerberos ticket intervals");
        }
        changeKerberosPolicy(actor, username, "krbtpolicy_mod", options);
    }

    public void resetUserKerberosPolicy(Authentication actor, String username) {
        if (username == null || username.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username is required");
        }
        changeKerberosPolicy(actor, username, "krbtpolicy_reset", Map.of());
    }

    private void changeKerberosPolicy(Authentication actor, String username, String method, Map<String, Integer> options) {
        List<String> args = kerberosArgs(username);
        execute(actor, cookie -> {
            try {
                if (!rpc(cookie, method, args, options).path("result").isObject()) {
                    throw new IOException("Invalid FreeIPA Kerberos policy response");
                }
            } catch (IpaError exception) {
                if (!exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), args.isEmpty() ? "global policy" : args.getFirst());
    }

    private List<String> kerberosArgs(String username) {
        return username == null || username.isBlank() ? List.of() : List.of(userName(username));
    }

    private static Integer policyInteger(JsonNode entry, String key) {
        var value = policyAttribute(entry, key);
        return value.isMissingNode() || value.isNull() ? null : Integer.valueOf(value.asText());
    }

    public FreeIpaSudoDto.CatalogListing sudoCatalog(Authentication actor, FreeIpaSudoDto.Catalog catalog) {
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, catalog.operation() + "_find", List.of(), Map.of());
            if (!result.path("result").isArray()) throw new IOException("Invalid FreeIPA sudo catalog");
            List<FreeIpaSudoDto.CatalogEntry> entries = new ArrayList<>();
            for (var entry : result.path("result")) {
                String name = policyAttribute(entry, catalog.key()).asText();
                if (name.isBlank()) throw new IOException("Sudo catalog entry has no name");
                entries.add(new FreeIpaSudoDto.CatalogEntry(name, policyAttribute(entry, "description").asText()));
            }
            return new FreeIpaSudoDto.CatalogListing(entries, result.path("truncated").asBoolean());
        });
    }

    public void saveSudoCatalogEntry(Authentication actor, FreeIpaSudoDto.Catalog catalog, String name,
                                     FreeIpaSudoDto.Description settings, boolean create) {
        String entry = sudoCatalogName(catalog, name);
        String description = settings.description() == null ? "" : settings.description();
        String method = catalog.operation() + (create ? "_add" : "_mod");
        execute(actor, cookie -> {
            try {
                var response = rpc(cookie, method, List.of(entry),
                        create && description.isBlank() ? Map.of() : Map.of("description", description)).path("result");
                if (!response.isObject()) throw new IOException("Invalid FreeIPA sudo catalog mutation");
            } catch (IpaError exception) {
                if (create || !exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA {} by {}", method, actor.getName());
    }

    public void deleteSudoCatalogEntry(Authentication actor, FreeIpaSudoDto.Catalog catalog, String name) {
        String entry = sudoCatalogName(catalog, name);
        execute(actor, cookie -> {
            var result = rpc(cookie, catalog.operation() + "_del", List.of(entry), Map.of()).path("result");
            if (!result.isObject()) throw new IOException("Invalid FreeIPA sudo catalog deletion result");
            if (result.path("failed").size() > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the deletion");
            }
        });
        log.info("FreeIPA {}_del by {}", catalog.operation(), actor.getName());
    }

    public List<String> sudoCommandGroupMembers(Authentication actor, String group) {
        return executeResult(actor, cookie -> sudoCommandGroupMembers(cookie, groupName(group)));
    }

    public void changeSudoCommandGroupMember(Authentication actor, String group, String command, boolean add) {
        String name = groupName(group);
        String member = sudoCatalogName(FreeIpaSudoDto.Catalog.COMMAND, command);
        String method = add ? "sudocmdgroup_add_member" : "sudocmdgroup_remove_member";
        execute(actor, cookie -> {
            var result = rpc(cookie, method, List.of(name), Map.of("sudocmd", List.of(member)));
            if (!result.path("completed").isIntegralNumber()) throw new IOException("Invalid sudo command membership result");
            if (result.path("completed").asInt() == 1) return;
            if (sudoCommandGroupMembers(cookie, name).contains(member) != add) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the command assignment");
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), name);
    }

    private List<String> sudoCommandGroupMembers(String cookie, String group) throws IOException, InterruptedException {
        var result = rpc(cookie, "sudocmdgroup_show", List.of(group), Map.of("no_members", false)).path("result");
        if (!result.isObject()) throw new IOException("Invalid FreeIPA sudo command group");
        return textValues(result, "member_sudocmd");
    }

    private String sudoCatalogName(FreeIpaSudoDto.Catalog catalog, String name) {
        if (catalog == FreeIpaSudoDto.Catalog.GROUP) return groupName(name);
        String command = required(name);
        if (command.length() > 4096 || command.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sudo command");
        }
        return command;
    }

    public void saveSudoRule(Authentication actor, String name, FreeIpaSudoDto.Settings settings, boolean create) {
        String rule = groupName(name);
        if (settings.order() == null || settings.order() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sudo order must be a non-negative integer");
        }
        var options = new LinkedHashMap<String, Object>();
        options.put("sudoorder", settings.order());
        String description = settings.description() == null ? "" : settings.description().strip();
        if (!create || !description.isEmpty()) options.put("description", description);
        String method = create ? "sudorule_add" : "sudorule_mod";
        execute(actor, cookie -> {
            try {
                if (!rpc(cookie, method, List.of(rule), options).path("result").isObject()) {
                    throw new IOException("Invalid FreeIPA sudo mutation response");
                }
            } catch (IpaError exception) {
                if (create || !exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), rule);
    }

    public void setSudoRuleEnabled(Authentication actor, String name, boolean enabled) {
        String rule = groupName(name);
        String method = enabled ? "sudorule_enable" : "sudorule_disable";
        execute(actor, cookie -> {
            if (!rpc(cookie, method, List.of(rule), Map.of()).path("result").asBoolean()) {
                throw new IOException("FreeIPA did not confirm the sudo rule state");
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), rule);
    }

    public void deleteSudoRule(Authentication actor, String name) {
        mutate(actor, "sudorule_del", groupName(name), Map.of());
    }

    public FreeIpaSudoDto.Assignments sudoAssignments(Authentication actor, String name) {
        String rule = groupName(name);
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "sudorule_show", List.of(rule), Map.of("no_members", false)).path("result");
            return decodeSudoAssignments(result);
        });
    }

    static FreeIpaSudoDto.Assignments decodeSudoAssignments(JsonNode result) throws IOException {
        if (!result.isObject()) throw new IOException("Invalid sudo rule");
        var members = new java.util.EnumMap<FreeIpaSudoDto.Member, List<String>>(FreeIpaSudoDto.Member.class);
        var external = new java.util.EnumMap<FreeIpaSudoDto.Member, List<String>>(FreeIpaSudoDto.Member.class);
        for (var member : FreeIpaSudoDto.Member.values()) {
            members.put(member, textValues(result, member.attribute()));
            // FreeIPA stores external user and group subjects in the same attribute.
            if (member.externalAttribute() != null && member != FreeIpaSudoDto.Member.GROUP) {
                external.put(member, textValues(result, member.externalAttribute()));
            }
        }
        var categories = java.util.EnumSet.noneOf(FreeIpaSudoDto.Category.class);
        for (var category : FreeIpaSudoDto.Category.values()) {
            if ("all".equalsIgnoreCase(policyAttribute(result, category.attribute()).asText())) categories.add(category);
        }
        return new FreeIpaSudoDto.Assignments(members, categories, textValues(result, "ipasudoopt"), external);
    }

    public void changeSudoOption(Authentication actor, String name, String value, boolean add) {
        String rule = groupName(name);
        String option = required(value);
        if (option.length() > 4096 || option.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sudo option");
        }
        String method = add ? "sudorule_add_option" : "sudorule_remove_option";
        execute(actor, cookie -> {
            try {
                var response = rpc(cookie, method, List.of(rule), Map.of("ipasudoopt", List.of(option)));
                if (!response.path("result").isObject()) throw new IOException("Invalid FreeIPA sudo option response");
            } catch (IpaError exception) {
                String alreadyApplied = add ? "DuplicateEntry" : "AttrValueNotFound";
                if (!exception.name.equals(alreadyApplied)) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), rule);
    }

    public void setSudoCategory(Authentication actor, String name, FreeIpaSudoDto.Category category, boolean all) {
        setRuleCategory(actor, groupName(name), "sudorule_mod", category.attribute(), all);
    }

    public void changeSudoMember(Authentication actor, String name, FreeIpaSudoDto.Member type, String value, boolean add) {
        String rule = groupName(name);
        String member = required(value);
        int limit = type.option().equals("sudocmd") ? 4096 : 255;
        if (member.length() > limit || member.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sudo assignment");
        }
        String method = "sudorule_" + (add ? "add_" : "remove_") + type.operation();
        execute(actor, cookie -> {
            var result = rpc(cookie, method, List.of(rule), Map.of(type.option(), List.of(member)));
            if (!result.path("completed").isIntegralNumber()) throw new IOException("Invalid sudo membership result");
            if (result.path("completed").asInt() == 1) return;
            var current = rpc(cookie, "sudorule_show", List.of(rule), Map.of("no_members", false)).path("result");
            if (!current.isObject()) throw new IOException("Invalid sudo rule");
            String external = type.externalAttribute();
            boolean present = textValues(current, type.attribute()).contains(member)
                    || (external != null && textValues(current, external).contains(member));
            if (present != add) throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the sudo assignment");
        });
        log.info("FreeIPA {} by {} for {} ({})", method, actor.getName(), rule, type);
    }

    public FreeIpaSudoDto.Listing sudoRules(Authentication actor) {
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "sudorule_find", List.of(), Map.of());
            if (!result.path("result").isArray()) throw new IOException("Invalid FreeIPA sudo rules");
            List<FreeIpaSudoDto> rules = new ArrayList<>();
            for (var entry : result.path("result")) {
                String name = policyAttribute(entry, "cn").asText();
                if (name.isBlank()) throw new IOException("Sudo rule has no name");
                var enabled = policyAttribute(entry, "ipaenabledflag");
                try {
                    rules.add(new FreeIpaSudoDto(name, policyAttribute(entry, "description").asText(),
                            enabled.isMissingNode() ? null : "true".equalsIgnoreCase(enabled.asText()),
                            policyInteger(entry, "sudoorder")));
                } catch (NumberFormatException exception) {
                    throw new IOException("Invalid FreeIPA sudo rule order", exception);
                }
            }
            return new FreeIpaSudoDto.Listing(rules, result.path("truncated").asBoolean());
        });
    }

    public FreeIpaHbacDto.Listing hbacRules(Authentication actor) {
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "hbacrule_find", List.of(), Map.of());
            if (!result.path("result").isArray()) throw new IOException("Invalid FreeIPA HBAC rules");
            List<FreeIpaHbacDto.Rule> rules = new ArrayList<>();
            for (var entry : result.path("result")) {
                String name = policyAttribute(entry, "cn").asText();
                if (name.isBlank()) throw new IOException("HBAC rule has no name");
                var enabled = policyAttribute(entry, "ipaenabledflag");
                rules.add(new FreeIpaHbacDto.Rule(name, policyAttribute(entry, "description").asText(),
                        enabled.isMissingNode() ? null : "true".equalsIgnoreCase(enabled.asText())));
            }
            return new FreeIpaHbacDto.Listing(rules, result.path("truncated").asBoolean());
        });
    }

    public void saveHbacRule(Authentication actor, String name, FreeIpaHbacDto.Settings settings, boolean create) {
        String rule = groupName(name);
        String description = settings.description() == null ? "" : settings.description().strip();
        String method = create ? "hbacrule_add" : "hbacrule_mod";
        Map<String, String> options = create && description.isEmpty() ? Map.of() : Map.of("description", description);
        execute(actor, cookie -> {
            try {
                if (!rpc(cookie, method, List.of(rule), options).path("result").isObject()) {
                    throw new IOException("Invalid FreeIPA HBAC mutation response");
                }
            } catch (IpaError exception) {
                if (create || !exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), rule);
    }

    public void setHbacRuleEnabled(Authentication actor, String name, boolean enabled) {
        String rule = groupName(name);
        String method = enabled ? "hbacrule_enable" : "hbacrule_disable";
        execute(actor, cookie -> {
            if (!rpc(cookie, method, List.of(rule), Map.of()).path("result").asBoolean()) {
                throw new IOException("FreeIPA did not confirm the HBAC rule state");
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), rule);
    }

    public void deleteHbacRule(Authentication actor, String name) {
        mutate(actor, "hbacrule_del", groupName(name), Map.of());
    }

    public FreeIpaHbacDto.Assignments hbacAssignments(Authentication actor, String name) {
        String rule = groupName(name);
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "hbacrule_show", List.of(rule), Map.of("no_members", false)).path("result");
            if (!result.isObject()) throw new IOException("Invalid HBAC rule");
            var members = new java.util.EnumMap<FreeIpaHbacDto.Member, List<String>>(FreeIpaHbacDto.Member.class);
            for (var type : FreeIpaHbacDto.Member.values()) members.put(type, textValues(result, type.attribute()));
            var categories = java.util.EnumSet.noneOf(FreeIpaHbacDto.Category.class);
            for (var category : FreeIpaHbacDto.Category.values()) {
                if ("all".equalsIgnoreCase(policyAttribute(result, category.attribute()).asText())) {
                    categories.add(category);
                }
            }
            return new FreeIpaHbacDto.Assignments(members, categories);
        });
    }

    public void setHbacCategory(Authentication actor, String name, FreeIpaHbacDto.Category category, boolean all) {
        setRuleCategory(actor, groupName(name), "hbacrule_mod", category.attribute(), all);
    }

    private void setRuleCategory(Authentication actor, String rule, String method, String attribute, boolean all) {
        var options = all ? Map.of(attribute, "all") : Map.of("setattr", attribute + "=");
        execute(actor, cookie -> {
            try {
                var response = rpc(cookie, method, List.of(rule), options).path("result");
                if (!response.isObject()) throw new IOException("Invalid FreeIPA category mutation response");
            } catch (IpaError exception) {
                if (!exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA {} set {} to {} by {} for {}", method, attribute, all, actor.getName(), rule);
    }

    public void changeHbacMember(Authentication actor, String name, FreeIpaHbacDto.Member type,
                                 String value, boolean add) {
        String rule = groupName(name);
        String member = type == FreeIpaHbacDto.Member.USER ? userName(value) : groupName(value);
        String method = "hbacrule_" + (add ? "add_" : "remove_") + type.axis();
        execute(actor, cookie -> {
            var response = rpc(cookie, method, List.of(rule), Map.of(type.option(), List.of(member)));
            if (!response.path("completed").isIntegralNumber()) throw new IOException("Invalid HBAC membership result");
            if (response.path("completed").asInt() == 1) return;
            var current = rpc(cookie, "hbacrule_show", List.of(rule), Map.of("no_members", false)).path("result");
            if (!current.isObject()) throw new IOException("Invalid HBAC rule");
            boolean present = textValues(current, type.attribute()).stream().anyMatch(member::equalsIgnoreCase);
            if (present != add) throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the member change");
        });
        log.info("FreeIPA {} by {} for {} {} {}", method, actor.getName(), rule, type, member);
    }

    public FreeIpaHbacDto.Result testHbac(Authentication actor, FreeIpaHbacDto.Simulation simulation) {
        if (simulation.username() == null || simulation.targetHost() == null || simulation.service() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Username, target host and service are required");
        }
        var options = Map.of("user", userName(simulation.username()), "targethost", groupName(simulation.targetHost()),
                "service", groupName(simulation.service()));
        return executeResult(actor, cookie -> {
            var result = rpc(cookie, "hbactest", List.of(), options);
            if (!result.path("value").isBoolean()) throw new IOException("Invalid FreeIPA HBAC test result");
            List<String> warnings = textValues(result, "warning");
            for (var message : result.path("messages")) {
                if (message.path("message").isTextual()) warnings.add(message.path("message").asText());
            }
            return new FreeIpaHbacDto.Result(result.path("value").asBoolean(), textValues(result, "matched"),
                    textValues(result, "notmatched"), warnings, textValues(result, "error"));
        });
    }

    private static List<String> textValues(JsonNode entry, String key) {
        List<String> values = new ArrayList<>();
        var node = entry.path(key);
        if (node.isTextual()) values.add(node.asText());
        else if (node.isArray()) {
            for (var element : node) {
                if (element.isTextual()) values.add(element.asText());
            }
        }
        return values;
    }

    public Map<String, List<String>> userDetails(Authentication actor, String username) {
        return entryDetails(actor, "user_show", userName(username), List.of(
                "dn", "ipauniqueid",
                "uid", "givenname", "sn", "cn", "mail", "telephonenumber", "title",
                "manager", "uidnumber", "gidnumber", "homedirectory", "loginshell", "memberof_group", "memberofindirect_group"));
    }

    public Map<String, List<String>> groupDetails(Authentication actor, String name) {
        return entryDetails(actor, "group_show", groupName(name), List.of(
                "dn", "ipauniqueid",
                "cn", "description", "gidnumber", "member_user", "member_group",
                "memberindirect_user", "memberindirect_group", "membermanager_user", "membermanager_group",
                "memberof_group", "memberofindirect_group"));
    }

    private Map<String, List<String>> entryDetails(Authentication actor, String command, String name,
                                                   List<String> attributes) {
        return executeResult(actor, cookie -> decodeEntryDetails(
                rpc(cookie, command, List.of(name), Map.of("all", true, "no_members", false)).path("result"),
                attributes));
    }

    static Map<String, List<String>> decodeEntryDetails(JsonNode result, List<String> attributes) throws IOException {
        if (!result.isObject()) throw new IOException("Invalid FreeIPA entry");
        var details = new java.util.LinkedHashMap<String, List<String>>();
        for (String attribute : attributes) {
            var values = textValues(result, attribute);
            if (!values.isEmpty()) details.put(attribute, values);
        }
        return details;
    }

    public void createUser(Authentication actor, String username, String firstName, String lastName) {
        mutate(actor, "user_add", userName(username),
                Map.of("givenname", required(firstName), "sn", required(lastName)));
    }

    public void updateUserAttributes(Authentication actor, String username, Map<String, String> attributes) {
        String uid = userName(username);
        var allowed = Set.of("givenname", "sn", "cn", "homedirectory", "loginshell", "mail");
        var changes = new java.util.LinkedHashMap<String, String>();
        attributes.forEach((attribute, value) -> {
            if (!allowed.contains(attribute) || value == null || value.length() > 1024
                    || value.chars().anyMatch(Character::isISOControl)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA profile attribute");
            }
            String trimmed = value.strip();
            if (trimmed.isEmpty() && Set.of("givenname", "sn", "cn").contains(attribute)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A required FreeIPA attribute cannot be cleared");
            }
            changes.put(attribute, trimmed);
        });
        if (changes.isEmpty()) return;
        execute(actor, cookie -> {
            try {
                var result = rpc(cookie, "user_mod", List.of(uid), changes).path("result");
                if (!result.isObject()) throw new IOException("Invalid FreeIPA user update response");
            } catch (IpaError exception) {
                if (!exception.name.equals("EmptyModlist")) throw exception;
            }
        });
        log.info("FreeIPA user_mod by {} for {}", actor.getName(), uid);
    }

    public void updateEmail(Authentication actor, String username, String email) {
        mutate(actor, "user_mod", userName(username), Map.of("mail", email == null ? "" : email.strip()));
    }

    public void resetPassword(Authentication actor, String username, String password) {
        if (password == null || password.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is required");
        mutate(actor, "user_mod", userName(username), Map.of("userpassword", password));
    }

    public void deleteUser(Authentication actor, String username) {
        mutate(actor, "user_del", userName(username), Map.of());
    }

    public void preserveUser(Authentication actor, String username) {
        mutate(actor, "user_del", userName(username), Map.of("preserve", true));
    }

    public void restoreUser(Authentication actor, String username) {
        String uid = userName(username);
        execute(actor, cookie -> {
            if (!rpc(cookie, "user_undel", List.of(uid), Map.of()).path("result").asBoolean()) {
                throw new IOException("FreeIPA did not confirm user restoration");
            }
        });
        log.info("FreeIPA user_undel by {} for {}", actor.getName(), uid);
    }

    public void saveGroup(Authentication actor, String name, FreeIpaGroupSettings settings, boolean create) {
        String group = groupName(name);
        Long gid = settings.gidNumber();
        boolean nonPosix = Boolean.FALSE.equals(settings.posix());
        if ((!create && nonPosix) || (gid != null && (nonPosix || gid < 1 || gid > 4294967294L))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA POSIX group settings");
        }
        var options = new LinkedHashMap<String, Object>();
        options.put("description", settings.description() == null ? "" : settings.description().strip());
        if (create && nonPosix) options.put("nonposix", true);
        if (!create && Boolean.TRUE.equals(settings.posix())) options.put("posix", true);
        if (gid != null) options.put("gidnumber", gid);
        mutate(actor, create ? "group_add" : "group_mod", group, options);
    }

    public void deleteGroup(Authentication actor, String name) {
        mutate(actor, "group_del", groupName(name), Map.of());
    }

    private void mutate(Authentication actor, String method, String name, Map<String, ?> options) {
        execute(actor, cookie -> {
            JsonNode result = rpc(cookie, method, List.of(name), options).path("result");
            if (!result.isObject()) throw new IOException("Invalid FreeIPA mutation response");
            if (result.path("failed").size() > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the operation");
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), name);
    }

    private String required(String value) {
        String trimmed = value == null ? "" : value.strip();
        if (trimmed.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
        return trimmed;
    }

    public void setDisabled(Authentication actor, String username, boolean disabled) {
        String uid = userName(username);
        String method = disabled ? "user_disable" : "user_enable";
        execute(actor, cookie -> {
            try {
                if (!rpc(cookie, method, List.of(uid), Map.of()).path("result").asBoolean()) {
                    throw new IOException("FreeIPA did not confirm the account status change");
                }
            } catch (IpaError exception) {
                if (!exception.name.equals(disabled ? "AlreadyInactive" : "AlreadyActive")) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), uid);
    }

    public void changeUserMember(Authentication actor, String group, String login, boolean add) {
        changeMember(actor, groupName(group), userName(login), "user", add);
    }

    public void addMember(Authentication actor, String group, String member, boolean nestedGroup) {
        String type = nestedGroup ? "group" : "user";
        changeMember(actor, groupName(group), nestedGroup ? groupName(member) : userName(member), type, true);
    }

    public void removeMember(Authentication actor, String group, String memberDn) {
        String groupName = groupName(group);
        try {
            LdapName dn = new LdapName(memberDn);
            if (dn.isEmpty()) throw new InvalidNameException();
            var parent = dn.getPrefix(dn.size() - 1);
            var rdn = dn.getRdn(dn.size() - 1);
            if (rdn.size() == 1 && rdn.getValue() instanceof String member) {
                if ("uid".equalsIgnoreCase(rdn.getType()) && parent.equals(new LdapName(profile.usersDn().getName()))) {
                    changeMember(actor, groupName, userName(member), "user", false);
                    return;
                }
                if ("cn".equalsIgnoreCase(rdn.getType()) && parent.equals(new LdapName(profile.groupsDn().getName()))) {
                    changeMember(actor, groupName, groupName(member), "group", false);
                    return;
                }
            }
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA member DN", exception);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a local FreeIPA user or group");
    }

    public void changeMemberManager(Authentication actor, String group, String manager, boolean managerGroup,
                                    boolean add) {
        String type = managerGroup ? "group" : "user";
        String name = managerGroup ? groupName(manager) : userName(manager);
        changeMember(actor, groupName(group), name, type, add, true);
    }

    static boolean membershipCompleted(JsonNode result, String relation, String type, String member) throws IOException {
        var count = result.path("completed");
        if (!count.isIntegralNumber() || !count.canConvertToInt() || count.intValue() < 0 || count.intValue() > 1) {
            throw new IOException("Invalid FreeIPA membership response");
        }
        if (count.intValue() == 1) return true;

        // FreeIPA can report an ACL denial inside a successful JSON-RPC response.
        // Check it before treating an absent or hidden member as a successful removal.
        for (var failure : result.path("failed").path(relation).path(type)) {
            if (failure.isArray() && member.equalsIgnoreCase(failure.path(0).asText())
                    && failure.path(1).asText().startsWith("Insufficient access:")) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "FreeIPA denied the membership change");
            }
        }
        return false;
    }

    private void changeMember(Authentication actor, String group, String member, String type, boolean add) {
        changeMember(actor, group, member, type, add, false);
    }

    private void changeMember(Authentication actor, String group, String member, String type, boolean add,
                              boolean manager) {
        String method = (add ? "group_add_member" : "group_remove_member") + (manager ? "_manager" : "");
        String attribute = (manager ? "membermanager_" : "member_") + type;
        execute(actor, cookie -> {
            JsonNode result = rpc(cookie, method, List.of(group), Map.of(type, List.of(member)));
            if (membershipCompleted(result, manager ? "membermanager" : "member", type, member)) return;

            // A repeated request can report zero updates even though the desired state already holds.
            JsonNode current = rpc(cookie, "group_show", List.of(group), Map.of()).path("result");
            if (!current.isObject()) throw new IOException("Invalid FreeIPA group response");
            boolean present = false;
            for (JsonNode entry : current.path(attribute)) {
                if (member.equalsIgnoreCase(entry.asText())) {
                    present = true;
                    break;
                }
            }
            if (present != add) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the membership change");
            }
        });
        log.info("FreeIPA {} by {} on {} for {} {}", method, actor.getName(), group, type, member);
    }

    private void execute(Authentication actor, IpaOperation operation) {
        executeResult(actor, cookie -> {
            operation.run(cookie);
            return null;
        });
    }

    private <T> T executeResult(Authentication actor, IpaQuery<T> operation) {
        String username = actor.getName();
        String service = actor.getDetails() instanceof String details ? details : null;
        try {
            String cookie = login(username, ldap.freeIpaPassword(service, username));
            try {
                return operation.run(cookie);
            } finally {
                try {
                    rpc(cookie, "session_logout", List.of(), Map.of());
                } catch (IOException | RuntimeException exception) {
                    log.debug("Could not close FreeIPA API session", exception);
                }
            }
        } catch (IpaError exception) {
            HttpStatus status = switch (exception.name) {
                case "NotFound" -> HttpStatus.NOT_FOUND;
                case "ACIError", "AuthorizationError" -> HttpStatus.FORBIDDEN;
                case "ValidationError", "ConversionError", "RequirementError" -> HttpStatus.BAD_REQUEST;
                default -> HttpStatus.CONFLICT;
            };
            log.info("FreeIPA rejected an operation by {} ({})", username, exception.name);
            throw new ResponseStatusException(status, "FreeIPA rejected the operation");
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FreeIPA API unavailable", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FreeIPA API interrupted", exception);
        }
    }

    private String login(String username, String password) throws IOException, InterruptedException {
        String form = "user=" + URLEncoder.encode(username, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
        HttpResponse<String> response = send("login_password", "application/x-www-form-urlencoded", form, null);
        for (String header : response.headers().allValues("Set-Cookie")) {
            for (HttpCookie cookie : HttpCookie.parse(header)) {
                if ("ipa_session".equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                    return cookie.getName() + "=" + cookie.getValue();
                }
            }
        }
        throw new IOException("FreeIPA API did not establish a session");
    }

    private JsonNode rpc(String cookie, String method, List<String> args, Map<String, ?> options)
            throws IOException, InterruptedException {
        String body = json.writeValueAsString(Map.of("method", method, "params", List.of(args, options), "id", 1));
        JsonNode envelope = json.readTree(send("json", "application/json", body, cookie).body());
        if (envelope == null || !envelope.has("error") || !envelope.has("result")) {
            throw new IOException("Invalid FreeIPA API response");
        }
        if (!envelope.path("error").isNull()) {
            throw new IpaError(envelope.path("error").path("name").asText());
        }
        return envelope.path("result");
    }

    private HttpResponse<String> send(String endpoint, String contentType, String body, String cookie)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(origin.resolve("/ipa/session/" + endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("Referer", origin.resolve("/ipa").toString())
                .header("Content-Type", contentType)
                .header("Accept", cookie == null ? "text/plain" : "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) request.header("Cookie", cookie);
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "FreeIPA denied HTTPS access");
        }
        if (response.statusCode() != 200) throw new IOException("FreeIPA API returned HTTP " + response.statusCode());
        return response;
    }

    private String userName(String value) {
        try {
            return profile.username(value.strip());
        } catch (BadCredentialsException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA username", exception);
        }
    }

    private String groupName(String value) {
        String name = value.strip();
        if (name.isEmpty() || name.length() > 255 || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA group name");
        }
        return name;
    }

    private static URI httpsOrigin(String value) {
        URI uri = URI.create(value.strip());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))
                || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("FREEIPA_API_URL must be an HTTPS origin");
        }
        return uri;
    }

    @FunctionalInterface
    private interface IpaQuery<T> {
        T run(String cookie) throws IOException, InterruptedException;
    }

    @FunctionalInterface
    private interface IpaOperation {
        void run(String cookie) throws IOException, InterruptedException;
    }

    private static final class IpaError extends RuntimeException {
        private final String name;

        private IpaError(String name) {
            this.name = name;
        }
    }
}
